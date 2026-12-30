use crate::{
    storage::{error, Result},
    voices::{descriptor, load_engine, Voices},
};
use serde::Serialize;
use sherpa_onnx::{GenerationConfig, OfflineTts};
use std::sync::{
    atomic::{AtomicU64, Ordering},
    Arc, Mutex,
};
use unicode_normalization::UnicodeNormalization;

/// Numbers in words are much longer than the sentence they stand in.
pub const TEXT_LIMIT: usize = 16_384;
const CLOSERS: [char; 8] = ['"', '\'', '”', '’', '»', '›', ')', ']'];
const PAUSES: [char; 9] = ['.', ',', ';', ':', '!', '?', '…', '—', '–'];

/// Long text in parts of at most `limit` characters that end where a reader would breathe: after a comma or a
/// dash when one is near, otherwise at a space. The voices swallow the end of anything much longer.
fn parts(text: &str, limit: usize) -> Vec<String> {
    let signs: Vec<char> = text.chars().collect();
    let mut found = Vec::new();
    let mut start = 0;
    while start < signs.len() {
        let mut end = (start + limit).min(signs.len());
        if end < signs.len() {
            let clause = (start + limit / 3..end).rev().find(|&at| {
                [',', ';', ':', '—', '–'].contains(&signs[at]) && signs[at + 1].is_whitespace()
            });
            let space = (start + limit / 2..end)
                .rev()
                .find(|&at| signs[at].is_whitespace());
            end = clause.or(space).map_or(end, |at| at + 1);
        }
        let part: String = signs[start..end].iter().collect();
        if part.chars().any(char::is_alphanumeric) {
            found.push(part.trim().to_string());
        }
        start = end;
    }
    found
}
/// `text` ending in a pause mark, `mark` when it has none, with closing signs before it: after a bare word or
/// "word.)" Kitten adds a burst of noise, and Piper cuts the last word short.
fn closed(text: &str, mark: char) -> String {
    let core = text.trim_end().trim_end_matches(CLOSERS);
    let closers = &text.trim_end()[core.len()..];
    let core = core.trim_end();
    match core.chars().last() {
        Some(last) if PAUSES.contains(&last) => {
            format!("{}{closers}{last}", &core[..core.len() - last.len_utf8()])
        }
        _ => format!("{core}{closers}{mark}"),
    }
}
/// The quiet after a part, in seconds: a breath after a sentence, less after a clause. Each engine leaves a
/// different quiet of its own, so what is added makes their pauses about the same.
fn pause(text: &str, engine: &str, rate: f32) -> f32 {
    let base = match text.trim_end().trim_end_matches(CLOSERS).chars().last() {
        Some('.' | '!' | '?' | '…') => match engine {
            "Piper" => 0.6,
            _ => 0.34,
        },
        Some(',' | ';' | ':' | '—' | '–') => 0.15,
        _ => 0.0,
    };
    base / rate
}
/// What Vern does with a sentence of a Windows voice: the quiet around it becomes the same short breath the other
/// voices take, and `shaping` lifts the two ranges that make words clear, as on Android's own voices.
fn windows_phrase(audio: &mut Audio, text: &str, rate: f32, shaping: bool) -> Result<()> {
    let samples = &mut audio.samples;
    let margin = audio.sample_rate.max(0) as usize / 50;
    let loud = |sample: &f32| sample.abs() > 0.003;
    let (Some(first), Some(last)) = (
        samples.iter().position(loud),
        samples.iter().rposition(loud),
    ) else {
        return Ok(());
    };
    samples.truncate((last + margin).min(samples.len()));
    samples.drain(..first.saturating_sub(margin));
    if shaping && audio.sample_rate >= 12000 {
        BiquadSection::peak(audio.sample_rate, 250.0, 0.8, 2.5)?.process(samples)?;
        BiquadSection::peak(audio.sample_rate, 2700.0, 0.8, 3.0)?.process(samples)?;
        let most = samples.iter().fold(0.0_f32, |most, one| most.max(one.abs()));
        if most > 0.98 {
            samples.iter_mut().for_each(|one| *one *= 0.98 / most);
        }
    }
    fade_tail(samples, audio.sample_rate);
    let quiet = (pause(text, "Windows", rate) * audio.sample_rate as f32) as usize;
    samples.resize(samples.len() + quiet, 0.0);
    Ok(())
}
/// Lets the last 15 ms fade, so the end of a sentence does not click.
fn fade_tail(samples: &mut [f32], sample_rate: i32) {
    let length = (sample_rate.max(0) as usize * 15 / 1000).min(samples.len() / 2);
    if length < 2 {
        return;
    }
    let start = samples.len() - length;
    for (at, sample) in samples[start..].iter_mut().enumerate() {
        let left = (length - 1 - at) as f32 / (length - 1) as f32;
        *sample *= left * left;
    }
}

pub struct Speech {
    pub generation: Arc<AtomicU64>,
    engine: Mutex<Option<(String, OfflineTts)>>,
}
#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Audio {
    pub samples: Vec<f32>,
    pub sample_rate: i32,
}
impl Default for Speech {
    fn default() -> Self {
        Self {
            generation: Arc::new(AtomicU64::new(0)),
            engine: Mutex::new(None),
        }
    }
}
impl Speech {
    pub fn cancel(&self, generation: u64) {
        self.generation.fetch_max(generation, Ordering::SeqCst);
    }
    /// Closes the loaded voice, so its files can be deleted.
    pub fn close_engine(&self) -> Result<()> {
        *self.engine.lock().map_err(|e| e.to_string())? = None;
        Ok(())
    }
    pub fn synthesize(
        &self,
        voices: &Voices,
        voice_id: &str,
        text: &str,
        rate: f32,
        generation: u64,
    ) -> Result<Audio> {
        self.synthesize_with_options(voices, voice_id, text, rate, 1.0, true, generation)
    }
    #[allow(clippy::too_many_arguments)]
    pub fn synthesize_with_options(
        &self,
        voices: &Voices,
        voice_id: &str,
        text: &str,
        rate: f32,
        pitch: f32,
        kokoro_shaping: bool,
        generation: u64,
    ) -> Result<Audio> {
        if text.len() > TEXT_LIMIT
            || text.trim().is_empty()
            || !(0.5..=2.0).contains(&rate)
            || !(0.7..=1.4).contains(&pitch)
        {
            return Err("Invalid speech chunk, rate, or pitch.".into());
        }
        let is_current = || self.generation.load(Ordering::SeqCst) == generation;
        if !is_current() {
            return Err("Speech request cancelled.".into());
        }
        if crate::windows_speech::valid_id(voice_id) {
            let mut cache = self.engine.lock().map_err(error)?;
            *cache = None;
            if !is_current() {
                return Err("Speech request cancelled.".into());
            }
            let mut audio = crate::windows_speech::synthesize(voice_id, text, rate, is_current)?;
            windows_phrase(&mut audio, text, rate, kokoro_shaping)?;
            return process_audio(
                &audio.samples,
                audio.sample_rate,
                pitch,
                false,
                false,
                is_current,
            );
        }
        let d = descriptor(voice_id)?;
        if !voices.installed(d) {
            return Err("Download this voice in Voice Studio before listening.".into());
        }
        let mut cache = self.engine.lock().map_err(error)?;
        if !is_current() {
            return Err("Speech request cancelled.".into());
        }
        let engine_key = format!("{}:{}", d.id, d.sid >= 20);
        if cache.as_ref().is_none_or(|(id, _)| id != &engine_key) {
            // Drop previous graph first to bound memory use when switching families.
            *cache = None;
            let engine = voices
                .verify(d)
                .and_then(|()| load_engine(&voices.root.join(d.id), d))
                .inspect_err(|message| voices.invalidate(d, message.clone()))?;
            *cache = Some((engine_key, engine));
        }
        let clean: String = text
            .nfc()
            .filter(|c| {
                !c.is_control() && !['\u{00ad}', '\u{200b}', '\u{2060}', '\u{feff}'].contains(c)
            })
            .collect();
        let clean = clean.split_whitespace().collect::<Vec<_>>().join(" ");
        let epoch = self.generation.clone();
        let config = GenerationConfig {
            sid: d.sid,
            speed: rate,
            ..Default::default()
        };
        let engine = &cache.as_ref().unwrap().1;
        let spoken = parts(&clean, if d.engine == "Kitten" { 220 } else { 320 });
        if spoken.is_empty() {
            return Err("There is nothing to say in this passage.".into());
        }
        let mut samples = Vec::new();
        let mut sample_rate = 0;
        for (at, part) in spoken.iter().enumerate() {
            let last = at + 1 == spoken.len();
            let epoch = epoch.clone();
            let text = closed(part, if last { '.' } else { ',' });
            let audio = engine
                .generate_with_config(
                    &text,
                    &config,
                    Some(move |_: &[f32], _: f32| epoch.load(Ordering::SeqCst) == generation),
                )
                .ok_or("Voice could not synthesize this passage.")?;
            if !is_current() {
                return Err("Speech request cancelled.".into());
            }
            if audio.samples().is_empty() {
                return Err("Voice returned no audio.".into());
            }
            sample_rate = audio.sample_rate();
            samples.extend_from_slice(audio.samples());
            fade_tail(&mut samples, sample_rate);
            let quiet = (pause(&text, d.engine, rate) * sample_rate as f32) as usize;
            samples.resize(samples.len() + quiet, 0.0);
        }
        process_audio(
            &samples,
            sample_rate,
            pitch,
            d.engine == "Kokoro",
            kokoro_shaping,
            is_current,
        )
    }
}

struct BiquadSection {
    b0: f64,
    b1: f64,
    b2: f64,
    a1: f64,
    a2: f64,
    z1: f64,
    z2: f64,
}

impl BiquadSection {
    fn new(b0: f64, b1: f64, b2: f64, a1: f64, a2: f64) -> Result<Self> {
        if ![b0, b1, b2, a1, a2].iter().all(|v| v.is_finite())
            || a2.abs() >= 1.0
            || 1.0 + a1 + a2 <= 0.0
            || 1.0 - a1 + a2 <= 0.0
        {
            return Err("Unstable speech DSP filter.".into());
        }
        Ok(Self {
            b0,
            b1,
            b2,
            a1,
            a2,
            z1: 0.0,
            z2: 0.0,
        })
    }

    fn frequency(rate: i32, hz: f64) -> Result<f64> {
        if !(8000..=192_000).contains(&rate)
            || !hz.is_finite()
            || hz <= 0.0
            || hz >= f64::from(rate) / 2.0
        {
            return Err("Invalid DSP frequency.".into());
        }
        Ok(2.0 * std::f64::consts::PI * hz / f64::from(rate))
    }

    fn notch(rate: i32, hz: f64, q: f64) -> Result<Self> {
        let w = Self::frequency(rate, hz)?;
        let alpha = w.sin() / (2.0 * q);
        let a0 = 1.0 + alpha;
        Self::new(
            1.0 / a0,
            -2.0 * w.cos() / a0,
            1.0 / a0,
            -2.0 * w.cos() / a0,
            (1.0 - alpha) / a0,
        )
    }

    fn peak(rate: i32, hz: f64, q: f64, gain_db: f64) -> Result<Self> {
        let w = Self::frequency(rate, hz)?;
        let a = 10.0_f64.powf(gain_db / 40.0);
        let alpha = w.sin() / (2.0 * q);
        let a0 = 1.0 + alpha / a;
        Self::new(
            (1.0 + alpha * a) / a0,
            -2.0 * w.cos() / a0,
            (1.0 - alpha * a) / a0,
            -2.0 * w.cos() / a0,
            (1.0 - alpha / a) / a0,
        )
    }

    fn shelf(rate: i32, hz: f64, gain_db: f64) -> Result<Self> {
        let w = Self::frequency(rate, hz)?;
        let a = 10.0_f64.powf(gain_db / 40.0);
        let c = w.cos();
        let alpha = (w.sin() / 2.0) * ((a + 1.0 / a) * (1.0 / 0.7 - 1.0) + 2.0).sqrt();
        let t = 2.0 * a.sqrt() * alpha;
        let a0 = a + 1.0 - (a - 1.0) * c + t;
        Self::new(
            a * (a + 1.0 + (a - 1.0) * c + t) / a0,
            -2.0 * a * (a - 1.0 + (a + 1.0) * c) / a0,
            a * (a + 1.0 + (a - 1.0) * c - t) / a0,
            2.0 * (a - 1.0 - (a + 1.0) * c) / a0,
            (a + 1.0 - (a - 1.0) * c - t) / a0,
        )
    }

    fn process(&mut self, samples: &mut [f32]) -> Result<()> {
        for sample in samples.iter_mut() {
            let x = f64::from(*sample);
            let y = self.b0 * x + self.z1;
            self.z1 = self.b1 * x - self.a1 * y + self.z2;
            self.z2 = self.b2 * x - self.a2 * y;
            *sample = y as f32;
        }
        if !self.z1.is_finite() || !self.z2.is_finite() || samples.iter().any(|s| !s.is_finite()) {
            return Err("Non-finite speech filter output.".into());
        }
        Ok(())
    }
}

fn bessel_i0(x: f64) -> f64 {
    let mut sum = 1.0;
    let mut term = 1.0;
    for k in 1..=40 {
        term *= x * x / (4.0 * f64::from(k) * f64::from(k));
        sum += term;
        if term < sum * 1e-16 {
            break;
        }
    }
    sum
}

/// Windowed-sinc resampler matching Android `BandLimitedResampler`.
fn band_limited_resample(
    input: &[f32],
    step: f64,
    is_current: &impl Fn() -> bool,
) -> Result<Vec<f32>> {
    if !step.is_finite() || !(1.0 / 24.0..=24.0).contains(&step) {
        return Err("Invalid pitch conversion ratio.".into());
    }
    if input.is_empty() || (step - 1.0).abs() < 1e-12 {
        return Ok(input.to_vec());
    }
    let count = ((input.len() as f64) / step).round().max(1.0) as usize;
    const PHASES: usize = 256;
    let bandwidth = (1.0 / step).min(1.0);
    let radius = (48.0 / bandwidth).ceil() as usize;
    let taps = radius * 2;
    let cutoff = 0.94 * bandwidth;
    let i0_beta = bessel_i0(8.6);
    let mut table = Vec::with_capacity(PHASES + 1);
    for phase in 0..=PHASES {
        let fraction = phase as f64 / PHASES as f64;
        let mut weights = Vec::with_capacity(taps);
        let mut sum = 0.0;
        for i in 0..taps {
            let distance = (i as isize - radius as isize + 1) as f64 - fraction;
            let x = distance / radius as f64;
            let window = if x.abs() >= 1.0 {
                0.0
            } else {
                bessel_i0(8.6 * (1.0 - x * x).sqrt()) / i0_beta
            };
            let angle = std::f64::consts::PI * cutoff * distance;
            let sinc = if angle.abs() < 1e-12 {
                1.0
            } else {
                angle.sin() / angle
            };
            let w = cutoff * sinc * window;
            sum += w;
            weights.push(w);
        }
        table.push(
            weights
                .into_iter()
                .map(|w| (w / sum) as f32)
                .collect::<Vec<_>>(),
        );
    }

    let last = (input.len() - 1) as isize;
    let mut output = Vec::with_capacity(count);
    for i in 0..count {
        if i % 1024 == 0 && !is_current() {
            return Err("Speech request cancelled.".into());
        }
        let position = i as f64 * step;
        let base = position.floor() as isize;
        let phase = ((position - base as f64) * PHASES as f64).clamp(0.0, PHASES as f64);
        let lo = (phase as usize).min(PHASES - 1);
        let frac = phase - lo as f64;
        let a = &table[lo];
        let b = &table[lo + 1];
        let mut value = 0.0;
        for tap in 0..taps {
            let idx = (base + tap as isize - radius as isize + 1).clamp(0, last) as usize;
            let w = f64::from(a[tap]) + f64::from(b[tap] - a[tap]) * frac;
            value += f64::from(input[idx]) * w;
        }
        output.push(value as f32);
    }
    Ok(output)
}

/// Duration-preserving pitch adjustment matching Android `PcmPitchShift`.
pub fn pitch_shift(
    input: &[f32],
    sample_rate: i32,
    pitch: f32,
    is_current: impl Fn() -> bool,
) -> Result<Vec<f32>> {
    if sample_rate <= 0 || !pitch.is_finite() || !(0.6..=1.5).contains(&pitch) {
        return Err("Invalid pitch setting.".into());
    }
    if input.iter().any(|s| !s.is_finite()) {
        return Err("Non-finite pitch input.".into());
    }
    let factor = f64::from(pitch);
    if input.is_empty() || (factor - 1.0).abs() < 0.0001 {
        return Ok(input.to_vec());
    }
    let window = ((f64::from(sample_rate) * 0.025).round() as usize).max(32);
    let hop = window / 2;
    let search = ((f64::from(sample_rate) * 0.005).round() as usize).max(1);
    let resampled = band_limited_resample(input, factor, &is_current)?;
    let resampled_size = resampled.len();
    let mut samples = Vec::with_capacity(resampled_size + window);
    samples.extend_from_slice(&resampled);
    samples.resize(resampled_size + window, 0.0);

    let mut output = vec![0.0_f32; input.len() + window];
    let mut weights = vec![0.0_f32; input.len() + window];
    let envelope: Vec<f32> = (0..window)
        .map(|i| {
            (0.5 - 0.5 * (2.0 * std::f64::consts::PI * (i as f64 + 0.5) / window as f64).cos())
                as f32
        })
        .collect();

    let mut destination = 0;
    while destination < input.len() {
        if !is_current() {
            return Err("Speech request cancelled.".into());
        }
        let expected = ((destination as f64 / factor).round() as isize)
            .clamp(0, resampled_size as isize) as usize;
        let mut source = expected;
        if destination > 0 {
            let mut best = f64::NEG_INFINITY;
            let lo = expected.saturating_sub(search);
            let hi = (expected + search).min(resampled_size);
            let mut candidate = lo;
            while candidate <= hi {
                let mut cross = 0.0;
                let mut a2 = 0.0;
                let mut b2 = 0.0;
                let mut i = 0;
                while i < hop {
                    let at = destination + i;
                    let a = if weights[at] > 0.0001 {
                        f64::from(output[at] / weights[at])
                    } else {
                        0.0
                    };
                    let b = f64::from(samples[candidate + i]);
                    cross += a * b;
                    a2 += a * a;
                    b2 += b * b;
                    i += 4;
                }
                let score = cross / (a2 * b2).max(1e-20).sqrt();
                if score > best {
                    best = score;
                    source = candidate;
                }
                candidate += 2;
            }
        }
        for i in 0..window {
            output[destination + i] += samples[source + i] * envelope[i];
            weights[destination + i] += envelope[i];
        }
        destination += hop;
    }

    Ok((0..input.len())
        .map(|i| output[i] / weights[i].max(0.0001))
        .collect())
}

/// Applies Android-parity Kokoro DSP shaping and duration-preserving pitch shifting.
pub fn process_audio(
    raw: &[f32],
    sample_rate: i32,
    pitch: f32,
    is_kokoro: bool,
    kokoro_shaping: bool,
    is_current: impl Fn() -> bool,
) -> Result<Audio> {
    if raw.iter().any(|s| !s.is_finite()) {
        return Err("Non-finite model output.".into());
    }
    let mut working = raw.to_vec();
    if is_kokoro && kokoro_shaping && sample_rate >= 12000 {
        BiquadSection::notch(sample_rate, f64::from(sample_rate) / 5.0, 60.0)?
            .process(&mut working)?;
        BiquadSection::notch(sample_rate, 2.0 * f64::from(sample_rate) / 5.0, 60.0)?
            .process(&mut working)?;
        BiquadSection::shelf(sample_rate, 5000.0, 2.5)?.process(&mut working)?;
    }
    let mut shifted = pitch_shift(&working, sample_rate, pitch, is_current)?;
    if is_kokoro && kokoro_shaping {
        for sample in &mut shifted {
            *sample *= 1.7;
        }
    }
    Ok(Audio {
        samples: shifted.into_iter().map(|s| s.clamp(-1.0, 1.0)).collect(),
        sample_rate,
    })
}

pub fn decode_pcm(bytes: &[u8]) -> Result<Audio> {
    if bytes.len() < 12
        || bytes.len() > 16_000_000
        || &bytes[..4] != b"RIFF"
        || &bytes[8..12] != b"WAVE"
    {
        return Err("Audio stream is not a valid RIFF WAVE container.".into());
    }
    let mut format = None;
    let mut data = None;
    let mut at = 12;
    while at + 8 <= bytes.len() {
        let length = u32::from_le_bytes(bytes[at + 4..at + 8].try_into().unwrap()) as usize;
        let start = at + 8;
        let end = start
            .checked_add(length)
            .filter(|end| *end <= bytes.len())
            .ok_or("Truncated speech audio.")?;
        if &bytes[at..at + 4] == b"fmt " && length >= 16 {
            let read16 =
                |n| u16::from_le_bytes(bytes[start + n..start + n + 2].try_into().unwrap());
            format = Some((
                read16(0),
                read16(2),
                u32::from_le_bytes(bytes[start + 4..start + 8].try_into().unwrap()),
                read16(12),
                read16(14),
            ));
        } else if &bytes[at..at + 4] == b"data" {
            data = Some(&bytes[start..end]);
        }
        at = end + (length & 1);
    }
    let (encoding, channels, sample_rate, align, bits) =
        format.ok_or("Speech audio has no format chunk.")?;
    let data = data.ok_or("Speech audio has no data chunk.")?;
    if encoding != 1
        || !(1..=2).contains(&channels)
        || bits != 16
        || align != channels * 2
        || !(8000..=48000).contains(&sample_rate)
        || data.is_empty()
        || !data.len().is_multiple_of(usize::from(align))
        || data.len() / usize::from(align) > sample_rate as usize * 120
    {
        return Err("Speech audio must be bounded 16-bit PCM.".into());
    }
    let samples = data
        .chunks_exact(usize::from(align))
        .map(|frame| {
            let ch_samples = frame
                .as_chunks::<2>()
                .0
                .iter()
                .map(|s| f32::from(i16::from_le_bytes([s[0], s[1]])) / 32768.0)
                .sum::<f32>();
            (ch_samples / f32::from(channels)).clamp(-1.0, 1.0)
        })
        .collect();
    Ok(Audio {
        samples,
        sample_rate: sample_rate as i32,
    })
}

pub fn decode_mp3(bytes: &[u8]) -> Result<Audio> {
    use minimp3::{Decoder, Error, Frame};
    use std::io::Cursor;

    let mut decoder = Decoder::new(Cursor::new(bytes));
    let mut all_samples = Vec::new();
    let mut sample_rate = 0;

    loop {
        match decoder.next_frame() {
            Ok(Frame {
                data,
                sample_rate: sr,
                channels: ch,
                ..
            }) => {
                if sample_rate == 0 {
                    sample_rate = sr;
                }
                if ch == 1 {
                    all_samples.extend(
                        data.into_iter()
                            .map(|s| (s as f32 / 32768.0).clamp(-1.0, 1.0)),
                    );
                } else if ch >= 2 {
                    for pair in data.chunks_exact(ch) {
                        let avg = (pair[0] as f32 + pair[1] as f32) / (2.0 * 32768.0);
                        all_samples.push(avg.clamp(-1.0, 1.0));
                    }
                }
            }
            Err(Error::Eof) => break,
            Err(e) => return Err(format!("MP3 decoding failed: {e}")),
        }
    }

    if all_samples.is_empty() || sample_rate == 0 {
        return Err("Decoded MP3 contained no audio samples.".into());
    }

    Ok(Audio {
        samples: all_samples,
        sample_rate,
    })
}

pub fn decode_audio(bytes: &[u8]) -> Result<Audio> {
    if bytes.len() >= 12 && &bytes[0..4] == b"RIFF" && &bytes[8..12] == b"WAVE" {
        decode_pcm(bytes)
    } else {
        decode_mp3(bytes)
    }
}

pub fn resample(samples: &[f32], source_rate: i32, target_rate: i32) -> Vec<f32> {
    if source_rate == target_rate || samples.is_empty() || source_rate <= 0 || target_rate <= 0 {
        return samples.to_vec();
    }
    let ratio = source_rate as f64 / target_rate as f64;
    let target_len = (samples.len() as f64 / ratio).round() as usize;
    let mut out = Vec::with_capacity(target_len);
    for i in 0..target_len {
        let src_idx = i as f64 * ratio;
        let idx0 = src_idx.floor() as usize;
        let frac = (src_idx - idx0 as f64) as f32;
        let s0 = samples.get(idx0).copied().unwrap_or(0.0);
        let s1 = samples.get(idx0 + 1).copied().unwrap_or(s0);
        out.push(s0 + frac * (s1 - s0));
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn long_text_is_cut_where_a_reader_breathes_and_loses_nothing() {
        assert_eq!(parts("Is it? Yes.", 220), ["Is it? Yes."]);
        assert!(parts("* * *", 220).is_empty());
        let text =
            "The path crossed the river, past the school and through the village. ".repeat(20);
        let found = parts(&text, 220);
        assert_eq!(found.join(" "), text.trim());
        assert!(found.len() > 5 && found.iter().all(|part| part.chars().count() <= 220));
        assert!(found[..found.len() - 1]
            .iter()
            .all(|part| part.ends_with(',')));
        let unbroken = "é".repeat(700);
        assert_eq!(parts(&unbroken, 320).concat(), unbroken);
    }
    #[test]
    fn a_windows_sentence_ends_in_a_short_breath() {
        let tone = |n: usize| (n as f32 * 0.2).sin() * 0.9;
        let mut samples = vec![0.0; 1600];
        samples.extend((0..16000).map(tone));
        samples.extend(vec![0.0; 9600]); // What Windows adds after it.
        let mut audio = Audio {
            samples,
            sample_rate: 16000,
        };
        windows_phrase(&mut audio, "That was all.", 1.0, true).unwrap();
        let length = audio.samples.len() as f32 / 16000.0;
        assert!((1.33..1.40).contains(&length), "{length}");
        assert!(audio.samples.iter().all(|one| one.abs() <= 0.99));
        let mut silent = Audio {
            samples: vec![0.0; 100],
            sample_rate: 16000,
        };
        windows_phrase(&mut silent, "...", 1.0, true).unwrap();
        assert_eq!(silent.samples.len(), 100);
    }
    #[test]
    fn every_text_given_to_a_voice_ends_in_a_pause_mark() {
        for (text, expected) in [
            ("house", "house."),
            ("He left.)", "He left)."),
            ("(He left)", "(He left)."),
            ("First,", "First,"),
            ("Wait…", "Wait…"),
            ("Chapter One ", "Chapter One."),
        ] {
            assert_eq!(closed(text, '.'), expected);
            assert_eq!(closed(expected, '.'), expected);
        }
        assert_eq!(closed("the old", ','), "the old,");
        assert_eq!(pause("That was all.", "Piper", 1.0), 0.6);
        assert_eq!(pause("to the city,", "Piper", 2.0), 0.075);
    }
    #[test]
    fn the_last_samples_fade_to_silence() {
        let mut samples = vec![0.5; 2400];
        fade_tail(&mut samples, 24000);
        assert_eq!((samples[2039], samples[2399]), (0.5, 0.0));
        assert!(samples[2220] < 0.25);
    }
    #[test]
    fn resample_preserves_length_when_rates_match() {
        let input = vec![0.1, 0.2, 0.3, 0.4];
        let out = resample(&input, 24000, 24000);
        assert_eq!(out, input);
    }

    #[test]
    fn resample_interpolates_smoothly() {
        let input = vec![0.0, 1.0];
        let out = resample(&input, 1000, 2000);
        assert_eq!(out.len(), 4);
        assert!((out[0] - 0.0).abs() < 1e-4);
        assert!((out[1] - 0.5).abs() < 1e-4);
    }

    #[test]
    fn pitch_shift_and_kokoro_dsp_preserve_length_and_clamp() {
        let rate = 24000;
        let tone: Vec<f32> = (0..rate / 2)
            .map(|i| (2.0 * std::f32::consts::PI * 220.0 * i as f32 / rate as f32).sin() * 0.4)
            .collect();
        let raised = process_audio(&tone, rate, 1.25, true, true, || true).unwrap();
        assert_eq!(raised.sample_rate, rate);
        assert_eq!(raised.samples.len(), tone.len());
        assert!(raised
            .samples
            .iter()
            .all(|s| s.is_finite() && (-1.0..=1.0).contains(s)));
        assert!(raised.samples.iter().any(|s| s.abs() > 0.1));

        let lowered = process_audio(&tone, rate, 0.8, false, false, || true).unwrap();
        assert_eq!(lowered.samples.len(), tone.len());
        assert!(process_audio(&tone, rate, 0.4, false, false, || true).is_err());
    }
}
