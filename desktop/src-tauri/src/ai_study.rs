//! Direct study generation through the reader's own AI provider key, ported from
//! Android's `GeminiStudyService`. Rust owns the request so keys never reach the
//! WebView, and every request is bounded: prompt size, response size, timeouts,
//! no redirects and limited retries on rate limits or server errors.
use crate::storage::{error, hex_digest, Result};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use sha2::{Digest, Sha256};
use std::{io::Read, time::Duration};

pub const MAX_PROMPT_CHARS: usize = 60_000;
const MAX_RESPONSE_BYTES: u64 = 4 * 1024 * 1024;
const MAX_ATTEMPTS: u32 = 3;

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize, Default)]
#[serde(rename_all = "lowercase")]
pub enum AiProvider {
    #[default]
    Gemini,
    Openai,
    Anthropic,
    Groq,
    Openrouter,
    Custom,
}

impl AiProvider {
    pub fn as_str(&self) -> &'static str {
        match self {
            Self::Gemini => "gemini",
            Self::Openai => "openai",
            Self::Anthropic => "anthropic",
            Self::Groq => "groq",
            Self::Openrouter => "openrouter",
            Self::Custom => "custom",
        }
    }
    pub fn label(&self) -> &'static str {
        match self {
            Self::Gemini => "Google Gemini",
            Self::Openai => "OpenAI",
            Self::Anthropic => "Anthropic Claude",
            Self::Groq => "Groq",
            Self::Openrouter => "OpenRouter",
            Self::Custom => "The custom provider",
        }
    }
    /// Same defaults as Android's `AiProvider`.
    pub fn default_model(&self) -> &'static str {
        match self {
            Self::Gemini => "gemini-4-hydrogen",
            Self::Openai => "gpt-6-luna",
            Self::Anthropic => "claude-haiku-5-5",
            Self::Groq => "openai/gpt-oss-120b",
            Self::Openrouter => "openai/gpt-6-luna",
            Self::Custom => "",
        }
    }
    pub fn default_endpoint(&self) -> &'static str {
        match self {
            Self::Gemini => "https://generativelanguage.googleapis.com/v1beta/models",
            Self::Openai => "https://api.openai.com/v1/chat/completions",
            Self::Anthropic => "https://api.anthropic.com/v1/messages",
            Self::Groq => "https://api.groq.com/openai/v1/chat/completions",
            Self::Openrouter => "https://openrouter.ai/api/v1/chat/completions",
            Self::Custom => "",
        }
    }
}

#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct AiStudyConfig {
    pub provider: AiProvider,
    /// Blank uses the provider default.
    pub model: String,
    /// Used only by the custom OpenAI-compatible provider.
    pub endpoint: String,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AiStudyStatus {
    pub config: AiStudyConfig,
    pub has_key: bool,
}

fn local_http(endpoint: &str) -> bool {
    let rest = endpoint.strip_prefix("http://").unwrap_or("");
    let host = rest.split(['/', '?', '#']).next().unwrap_or("");
    let host = host.rsplit_once(':').map_or(host, |(h, _)| h);
    ["localhost", "127.0.0.1", "[::1]"].contains(&host)
}

impl AiStudyConfig {
    pub fn checked(&self) -> Result<()> {
        let model = self.model.trim();
        if model.len() > 200 || model.chars().any(|c| c.is_control() || c.is_whitespace()) {
            return Err(
                "The AI model name must be a single identifier of up to 200 characters.".into(),
            );
        }
        if self.provider == AiProvider::Custom {
            let endpoint = self.endpoint.trim();
            if endpoint.is_empty()
                || endpoint.len() > 2048
                || endpoint.chars().any(char::is_whitespace)
            {
                return Err("Enter the custom provider's chat-completions URL.".into());
            }
            if !endpoint.starts_with("https://") && !local_http(endpoint) {
                return Err("Custom AI endpoints must use HTTPS (plain HTTP is allowed only for localhost).".into());
            }
            if model.is_empty() {
                return Err("Enter the model name for the custom provider.".into());
            }
        }
        Ok(())
    }
    pub fn model(&self) -> &str {
        match self.model.trim() {
            "" => self.provider.default_model(),
            model => model,
        }
    }
    pub fn endpoint(&self) -> &str {
        match self.provider {
            AiProvider::Custom => self.endpoint.trim(),
            provider => provider.default_endpoint(),
        }
    }
    /// Keys are bound to their provider (and, for custom servers, their endpoint) so a key
    /// saved for one service is never sent to another.
    pub fn credential_name(&self) -> String {
        match self.provider {
            AiProvider::Custom => format!(
                "ai_custom_{}",
                hex_digest(Sha256::digest(self.endpoint.trim().as_bytes()))
            ),
            provider => format!("ai_{}", provider.as_str()),
        }
    }
}

const JSON_ONLY: &str = "\n\nRespond ONLY with the raw JSON array requested above. Do not use markdown fences or add any explanation outside the JSON.";

#[derive(Debug)]
pub struct AiRequest {
    pub url: String,
    pub headers: Vec<(&'static str, String)>,
    pub body: Value,
}

pub fn build_request(
    config: &AiStudyConfig,
    key: &str,
    prompt: &str,
    json_output: bool,
) -> AiRequest {
    let model = config.model();
    match config.provider {
        AiProvider::Gemini => {
            let mut body = json!({ "contents": [{ "parts": [{ "text": prompt }] }] });
            if json_output {
                body["generationConfig"] = json!({ "responseMimeType": "application/json" });
            }
            AiRequest {
                url: format!("{}/{}:generateContent", config.endpoint(), model),
                headers: vec![("x-goog-api-key", key.to_string())],
                body,
            }
        }
        AiProvider::Anthropic => AiRequest {
            url: config.endpoint().to_string(),
            headers: vec![
                ("x-api-key", key.to_string()),
                ("anthropic-version", "2023-06-01".to_string()),
            ],
            body: json!({
                "model": model,
                "max_tokens": 4096,
                "messages": [{ "role": "user", "content": format!("{prompt}{}", if json_output { JSON_ONLY } else { "" }) }],
            }),
        },
        _ => {
            let mut body = json!({
                "model": model,
                "messages": [{ "role": "user", "content": format!("{prompt}{}", if json_output { JSON_ONLY } else { "" }) }],
            });
            if config.provider == AiProvider::Custom {
                body["temperature"] = json!(0.3);
            }
            AiRequest {
                url: config.endpoint().to_string(),
                headers: if key.is_empty() {
                    vec![]
                } else {
                    vec![("Authorization", format!("Bearer {key}"))]
                },
                body,
            }
        }
    }
}

fn strip_fences(text: &str) -> &str {
    let trimmed = text.trim();
    let Some(inner) = trimmed.strip_prefix("```") else {
        return trimmed;
    };
    let inner = inner.split_once('\n').map_or("", |(_, rest)| rest);
    inner.strip_suffix("```").unwrap_or(inner).trim()
}

pub fn parse_response(provider: AiProvider, body: &Value, json_output: bool) -> Result<String> {
    let text = match provider {
        AiProvider::Gemini => body["candidates"][0]["content"]["parts"]
            .as_array()
            .map(|parts| {
                parts
                    .iter()
                    .filter(|p| p["thought"].as_bool() != Some(true))
                    .filter_map(|p| p["text"].as_str())
                    .collect::<String>()
            })
            .unwrap_or_default(),
        AiProvider::Anthropic => body["content"]
            .as_array()
            .map(|blocks| {
                blocks
                    .iter()
                    .filter(|b| b["type"].as_str() == Some("text"))
                    .filter_map(|b| b["text"].as_str())
                    .collect::<String>()
            })
            .unwrap_or_default(),
        _ => body["choices"][0]["message"]["content"]
            .as_str()
            .unwrap_or_default()
            .to_string(),
    };
    let text = if json_output {
        strip_fences(&text)
    } else {
        text.trim()
    };
    if text.is_empty() {
        return Err(format!("{} returned an empty answer.", provider.label()));
    }
    Ok(text.to_string())
}

/// A short, key-free message from a provider error body.
fn error_message(provider: AiProvider, status: u16, body: &str) -> String {
    let detail = serde_json::from_str::<Value>(body)
        .ok()
        .and_then(|v| {
            v["error"]["message"]
                .as_str()
                .or_else(|| v["error"].as_str())
                .or_else(|| v["message"].as_str())
                .map(str::to_string)
        })
        .unwrap_or_default();
    let detail: String = detail.chars().take(300).collect();
    match status {
        401 | 403 => format!(
            "{} rejected the API key (HTTP {status}). Check it in AI & study mode settings.",
            provider.label()
        ),
        429 => format!(
            "{} is rate limiting requests (HTTP 429). Try again shortly.",
            provider.label()
        ),
        _ if detail.is_empty() => format!(
            "{} could not complete the request (HTTP {status}).",
            provider.label()
        ),
        _ => format!(
            "{} could not complete the request (HTTP {status}): {detail}",
            provider.label()
        ),
    }
}

pub struct AiStudyClient {
    client: reqwest::blocking::Client,
}

impl Default for AiStudyClient {
    fn default() -> Self {
        let _ = rustls::crypto::ring::default_provider().install_default();
        let client = reqwest::blocking::Client::builder()
            .connect_timeout(Duration::from_secs(20))
            .timeout(Duration::from_secs(120))
            .redirect(reqwest::redirect::Policy::none())
            .build()
            .unwrap_or_else(|_| reqwest::blocking::Client::new());
        Self { client }
    }
}

impl AiStudyClient {
    pub fn generate(
        &self,
        config: &AiStudyConfig,
        key: &str,
        prompt: &str,
        json_output: bool,
    ) -> Result<String> {
        config.checked()?;
        if key.trim().is_empty() && config.provider != AiProvider::Custom {
            return Err("Add your API key in AI & study mode settings first.".into());
        }
        if prompt.trim().is_empty() || prompt.chars().count() > MAX_PROMPT_CHARS {
            return Err("The AI prompt must be between 1 and 60,000 characters.".into());
        }
        let request = build_request(config, key.trim(), prompt, json_output);
        let body = serde_json::to_string(&request.body).map_err(error)?;
        let mut delay = Duration::from_secs(1);
        for attempt in 1..=MAX_ATTEMPTS {
            let mut builder = self
                .client
                .post(&request.url)
                .header("Content-Type", "application/json; charset=utf-8")
                .body(body.clone());
            for (name, value) in &request.headers {
                builder = builder.header(*name, value);
            }
            let retry = match builder.send() {
                Ok(response) => {
                    let status = response.status().as_u16();
                    let retry_after = response
                        .headers()
                        .get("retry-after")
                        .and_then(|v| v.to_str().ok())
                        .and_then(|v| v.parse::<u64>().ok());
                    let mut bytes = Vec::new();
                    response
                        .take(MAX_RESPONSE_BYTES + 1)
                        .read_to_end(&mut bytes)
                        .map_err(error)?;
                    if bytes.len() as u64 > MAX_RESPONSE_BYTES {
                        return Err("The AI response was too large.".into());
                    }
                    let text = String::from_utf8_lossy(&bytes);
                    if (200..300).contains(&status) {
                        let value: Value = serde_json::from_str(&text).map_err(|_| {
                            format!(
                                "{} returned a response Vern could not read.",
                                config.provider.label()
                            )
                        })?;
                        return parse_response(config.provider, &value, json_output);
                    }
                    let message = error_message(config.provider, status, &text);
                    if status == 429 || (500..600).contains(&status) {
                        Some((message, retry_after.map(|s| Duration::from_secs(s.min(8)))))
                    } else {
                        return Err(message);
                    }
                }
                Err(e) if e.is_timeout() || e.is_connect() => Some((
                    format!(
                        "Could not reach {}. Check your connection.",
                        config.provider.label()
                    ),
                    None,
                )),
                Err(e) if e.is_redirect() => {
                    return Err(
                        "The AI endpoint tried to redirect; Vern does not follow AI redirects."
                            .into(),
                    )
                }
                Err(_) => {
                    return Err(format!("Could not reach {}.", config.provider.label()));
                }
            };
            if let Some((message, wait)) = retry {
                if attempt == MAX_ATTEMPTS {
                    return Err(message);
                }
                std::thread::sleep(wait.unwrap_or(delay));
                delay = (delay * 2).min(Duration::from_secs(8));
            }
        }
        Err("The AI request failed.".into())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn config(provider: AiProvider) -> AiStudyConfig {
        AiStudyConfig {
            provider,
            ..Default::default()
        }
    }

    #[test]
    fn validates_models_and_custom_endpoints() {
        assert!(config(AiProvider::Gemini).checked().is_ok());
        let mut bad = config(AiProvider::Openai);
        bad.model = "gpt 6".into();
        assert!(bad.checked().is_err());
        let mut custom = config(AiProvider::Custom);
        custom.model = "llama".into();
        assert!(custom.checked().is_err());
        custom.endpoint = "http://example.com/v1/chat/completions".into();
        assert!(custom.checked().is_err());
        custom.endpoint = "http://localhost:11434/v1/chat/completions".into();
        assert!(custom.checked().is_ok());
        custom.endpoint = "http://localhost.example.com/v1".into();
        assert!(custom.checked().is_err());
        custom.endpoint = "https://llm.example.com/v1/chat/completions".into();
        assert!(custom.checked().is_ok());
    }

    #[test]
    fn keys_are_bound_to_provider_and_custom_endpoint() {
        assert_eq!(config(AiProvider::Groq).credential_name(), "ai_groq");
        let mut a = config(AiProvider::Custom);
        a.endpoint = "https://a.example/v1".into();
        let mut b = a.clone();
        b.endpoint = "https://b.example/v1".into();
        assert_ne!(a.credential_name(), b.credential_name());
        // Never collides with cloud voice credential names.
        assert!(a.credential_name().starts_with("ai_"));
    }

    #[test]
    fn builds_provider_specific_requests() {
        let gemini = build_request(&config(AiProvider::Gemini), "k", "Hi", true);
        assert!(gemini.url.ends_with("/gemini-4-hydrogen:generateContent"));
        assert_eq!(gemini.headers, vec![("x-goog-api-key", "k".to_string())]);
        assert_eq!(
            gemini.body["generationConfig"]["responseMimeType"],
            "application/json"
        );

        let claude = build_request(&config(AiProvider::Anthropic), "k", "Hi", false);
        assert_eq!(claude.body["model"], "claude-haiku-5-5");
        assert_eq!(claude.body["messages"][0]["content"], "Hi");
        assert!(claude
            .headers
            .iter()
            .any(|(h, _)| *h == "anthropic-version"));

        let mut openai_config = config(AiProvider::Openai);
        openai_config.model = "gpt-6.1-terra".into();
        let openai = build_request(&openai_config, "k", "Hi", true);
        assert_eq!(openai.url, "https://api.openai.com/v1/chat/completions");
        assert_eq!(openai.body["model"], "gpt-6.1-terra");
        assert!(openai.body["messages"][0]["content"]
            .as_str()
            .unwrap()
            .contains("raw JSON"));
        assert_eq!(openai.headers[0].1, "Bearer k");

        let mut local = config(AiProvider::Custom);
        local.endpoint = "http://127.0.0.1:8080/v1/chat/completions".into();
        local.model = "local".into();
        assert!(build_request(&local, "", "Hi", false).headers.is_empty());
    }

    #[test]
    fn parses_answers_and_strips_json_fences() {
        let gemini = json!({ "candidates": [{ "content": { "parts": [
            { "text": "thinking", "thought": true }, { "text": "[1," }, { "text": "2]" }
        ] } }] });
        assert_eq!(
            parse_response(AiProvider::Gemini, &gemini, true).unwrap(),
            "[1,2]"
        );
        let claude =
            json!({ "content": [{ "type": "text", "text": "```json\n[{\"a\":1}]\n```" }] });
        assert_eq!(
            parse_response(AiProvider::Anthropic, &claude, true).unwrap(),
            "[{\"a\":1}]"
        );
        let openai = json!({ "choices": [{ "message": { "content": "  An answer. " } }] });
        assert_eq!(
            parse_response(AiProvider::Openai, &openai, false).unwrap(),
            "An answer."
        );
        assert!(parse_response(AiProvider::Groq, &json!({}), false).is_err());
    }

    #[test]
    fn error_messages_never_echo_request_details() {
        let message = error_message(
            AiProvider::Gemini,
            400,
            r#"{"error":{"message":"Bad model"}}"#,
        );
        assert!(message.contains("Bad model") && message.contains("400"));
        assert!(error_message(AiProvider::Openai, 401, "secret-ish body").contains("API key"));
        assert!(!error_message(AiProvider::Openai, 500, "<html>").contains("<html>"));
    }

    #[test]
    fn rejects_missing_keys_and_oversized_prompts_before_any_request() {
        let client = AiStudyClient::default();
        assert!(client
            .generate(&config(AiProvider::Gemini), "", "Hi", false)
            .unwrap_err()
            .contains("API key"));
        let long = "x".repeat(MAX_PROMPT_CHARS + 1);
        assert!(client
            .generate(&config(AiProvider::Gemini), "k", &long, false)
            .is_err());
    }
}
