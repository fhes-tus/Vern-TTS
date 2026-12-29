//! Native offline OCR using Windows.Media.Ocr on Windows.
use crate::storage::Result;

/// Windows.Media.Ocr rejects images above `OcrEngine::MaxImageDimension` (2600 px).
pub const MAX_DIMENSION: u32 = 2600;
pub const MAX_PIXELS: usize = 4_000_000;

/// Validates an 8-bit grayscale (Gray8) buffer of `width * height` bytes.
pub fn validate_gray(width: u32, height: u32, gray: &[u8]) -> Result<()> {
    if width == 0 || height == 0 || width > MAX_DIMENSION || height > MAX_DIMENSION {
        return Err("OCR image dimensions are out of bounds.".into());
    }
    let pixels = (width as usize)
        .checked_mul(height as usize)
        .ok_or("OCR image dimensions overflow.")?;
    if pixels > MAX_PIXELS {
        return Err("OCR image exceeds the 4-megapixel limit.".into());
    }
    if gray.len() != pixels {
        return Err("OCR image buffer size does not match its dimensions.".into());
    }
    Ok(())
}

#[cfg(not(target_os = "windows"))]
pub fn recognize_gray(width: u32, height: u32, gray: Vec<u8>) -> Result<String> {
    validate_gray(width, height, &gray)?;
    Err("Offline OCR on desktop currently uses Windows OCR and is unavailable on this OS.".into())
}

#[cfg(target_os = "windows")]
pub fn recognize_gray(width: u32, height: u32, gray: Vec<u8>) -> Result<String> {
    validate_gray(width, height, &gray)?;
    platform::recognize(width, height, gray)
}

#[cfg(target_os = "windows")]
mod platform {
    use super::*;
    use crate::storage::error;
    use std::{
        sync::{mpsc, OnceLock},
        time::{Duration, Instant},
    };
    use windows::{
        Graphics::Imaging::{BitmapPixelFormat, SoftwareBitmap},
        Media::Ocr::OcrEngine,
        Storage::Streams::DataWriter,
        Win32::System::WinRT::{RoInitialize, RoUninitialize, RO_INIT_MULTITHREADED},
    };

    struct Apartment;
    impl Apartment {
        fn new() -> Result<Self> {
            unsafe { RoInitialize(RO_INIT_MULTITHREADED) }.map_err(error)?;
            Ok(Self)
        }
    }
    impl Drop for Apartment {
        fn drop(&mut self) {
            unsafe { RoUninitialize() };
        }
    }

    struct OcrRequest {
        width: u32,
        height: u32,
        gray: Vec<u8>,
        reply: mpsc::Sender<Result<String>>,
    }

    fn service() -> Result<mpsc::SyncSender<OcrRequest>> {
        static SERVICE: OnceLock<Result<mpsc::SyncSender<OcrRequest>>> = OnceLock::new();
        SERVICE
            .get_or_init(|| {
                let (sender, receiver) = mpsc::sync_channel::<OcrRequest>(4);
                std::thread::Builder::new()
                    .name("vern-windows-ocr".into())
                    .spawn(move || {
                        let apartment = Apartment::new();
                        for request in receiver {
                            let result = apartment.as_ref().map_err(Clone::clone).and_then(|_| {
                                recognize_inner(request.width, request.height, &request.gray)
                            });
                            let _ = request.reply.send(result);
                        }
                    })
                    .map_err(error)?;
                Ok(sender)
            })
            .clone()
    }

    pub fn recognize(width: u32, height: u32, gray: Vec<u8>) -> Result<String> {
        let (reply, receiver) = mpsc::channel();
        service()?
            .try_send(OcrRequest {
                width,
                height,
                gray,
                reply,
            })
            .map_err(|_| "Windows OCR is busy. Try again.".to_string())?;
        receiver
            .recv_timeout(Duration::from_secs(25))
            .map_err(|_| "Windows OCR timed out.".to_string())?
    }

    fn recognize_inner(width: u32, height: u32, gray: &[u8]) -> Result<String> {
        let writer = DataWriter::new().map_err(error)?;
        writer.WriteBytes(gray).map_err(error)?;
        let buffer = writer.DetachBuffer().map_err(error)?;
        let bitmap = SoftwareBitmap::CreateCopyFromBuffer(
            &buffer,
            BitmapPixelFormat::Gray8,
            width as i32,
            height as i32,
        )
        .map_err(error)?;
        let engine = OcrEngine::TryCreateFromUserProfileLanguages().map_err(|_| {
            "Windows OCR could not initialize for the current user profile language. Add an OCR-capable language in Windows Settings.".to_string()
        })?;
        let limit = OcrEngine::MaxImageDimension().map_err(error)?;
        if width > limit || height > limit {
            return Err("OCR image exceeds the Windows OCR size limit.".into());
        }
        let operation = engine.RecognizeAsync(&bitmap).map_err(error)?;
        let deadline = Instant::now() + Duration::from_secs(20);
        while operation.Status().map_err(error)?.0 == 0 {
            if Instant::now() >= deadline {
                let _ = operation.Cancel();
                return Err("Windows OCR timed out.".into());
            }
            std::thread::sleep(Duration::from_millis(10));
        }
        let ocr_result = operation.GetResults().map_err(error)?;
        let lines = ocr_result.Lines().map_err(error)?;
        let mut out = Vec::new();
        for i in 0..lines.Size().map_err(error)? {
            let line = lines.GetAt(i).map_err(error)?;
            let text = line.Text().map_err(error)?.to_string();
            if !text.trim().is_empty() {
                out.push(text);
            }
        }
        if out.is_empty() {
            Ok(ocr_result.Text().map_err(error)?.to_string())
        } else {
            Ok(out.join("\n"))
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn rejects_invalid_or_oversized_gray_buffers() {
        assert!(validate_gray(0, 10, &[]).is_err());
        assert!(validate_gray(10, 10, &[0; 99]).is_err());
        assert!(validate_gray(3000, 1000, &[0; 3_000_000]).is_err());
        assert!(validate_gray(2600, 1600, &[0; 4_160_000]).is_err());
        assert!(validate_gray(2, 2, &[255; 16]).is_err());
        assert!(validate_gray(2, 2, &[255; 4]).is_ok());
    }
}
