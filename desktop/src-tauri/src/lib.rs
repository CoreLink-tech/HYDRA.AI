use aes_gcm::{
    Aes256Gcm, Nonce,
    aead::{Aead, KeyInit, OsRng, rand_core::RngCore},
};
use keyring::Entry;
use reqwest::Client;
use serde::{Deserialize, Serialize};
use std::{
    fs,
    net::{Ipv4Addr, TcpListener},
    path::PathBuf,
    sync::Mutex,
    time::Duration,
};
use tauri::{Manager, RunEvent};
use tauri_plugin_shell::{ShellExt, process::CommandChild};

const KEYRING_SERVICE: &str = "com.zenlink.hydra.desktop.history";
const KEYRING_USER: &str = "conversation-encryption-key";
const HEALTH_TIMEOUT: Duration = Duration::from_secs(90);

#[derive(Clone, Debug, Serialize, Deserialize, PartialEq, Eq)]
pub struct ChatMessage {
    pub role: String,
    pub content: String,
}

#[derive(Default)]
struct ModelState {
    child: Mutex<Option<CommandChild>>,
    port: Mutex<Option<u16>>,
}

fn stop_model_inner(state: &ModelState) -> Result<(), String> {
    let mut child = state
        .child
        .lock()
        .map_err(|_| "Model process lock is unavailable".to_string())?;
    if let Some(process) = child.take() {
        process
            .kill()
            .map_err(|e| format!("Failed to stop model process: {e}"))?;
    }
    *state
        .port
        .lock()
        .map_err(|_| "Model port lock is unavailable".to_string())? = None;
    Ok(())
}

#[tauri::command]
async fn start_model(
    app: tauri::AppHandle,
    state: tauri::State<'_, ModelState>,
    model_path: String,
) -> Result<u16, String> {
    if model_path.trim().is_empty() {
        return Err("Model path must not be empty".into());
    }
    stop_model_inner(&state)?;

    let listener = TcpListener::bind((Ipv4Addr::LOCALHOST, 0))
        .map_err(|e| format!("Could not reserve a local port: {e}"))?;
    let port = listener.local_addr().map_err(|e| e.to_string())?.port();
    drop(listener);

    let (mut events, child) = app
        .shell()
        .sidecar("llama-server")
        .map_err(|e| format!("Could not configure llama-server sidecar: {e}"))?
        .args([
            "--model",
            model_path.as_str(),
            "--host",
            "127.0.0.1",
            "--port",
            &port.to_string(),
            "--ctx-size",
            "4096",
        ])
        .spawn()
        .map_err(|e| format!("Could not start llama-server sidecar: {e}"))?;
    *state
        .child
        .lock()
        .map_err(|_| "Model process lock is unavailable".to_string())? = Some(child);
    *state
        .port
        .lock()
        .map_err(|_| "Model port lock is unavailable".to_string())? = Some(port);

    let client = Client::builder()
        .timeout(Duration::from_secs(3))
        .build()
        .map_err(|e| e.to_string())?;
    let health_url = format!("http://127.0.0.1:{port}/health");
    let deadline = tokio::time::Instant::now() + HEALTH_TIMEOUT;
    loop {
        if tokio::time::Instant::now() >= deadline {
            let _ = stop_model_inner(&state);
            return Err("llama-server did not become healthy before timeout".into());
        }
        if let Ok(Some(event)) =
            tokio::time::timeout(Duration::from_millis(10), events.recv()).await
        {
            if let tauri_plugin_shell::process::CommandEvent::Terminated(payload) = event {
                let _ = stop_model_inner(&state);
                return Err(format!(
                    "llama-server exited during startup (code: {:?})",
                    payload.code
                ));
            }
        }
        if client
            .get(&health_url)
            .send()
            .await
            .map(|r| r.status().is_success())
            .unwrap_or(false)
        {
            return Ok(port);
        }
        tokio::time::sleep(Duration::from_millis(400)).await;
    }
}

/// CI-only hook. Normal users continue to choose a local GGUF through the file picker.
#[tauri::command]
fn ci_model_path() -> Option<String> {
    std::env::var("HYDRA_CI_MODEL_PATH")
        .ok()
        .filter(|path| !path.trim().is_empty())
}

#[tauri::command]
fn stop_model(state: tauri::State<'_, ModelState>) -> Result<(), String> {
    stop_model_inner(&state)
}

#[derive(Serialize)]
struct CompletionRequest<'a> {
    messages: &'a [ChatMessage],
}
#[derive(Deserialize)]
struct CompletionResponse {
    choices: Vec<CompletionChoice>,
}
#[derive(Deserialize)]
struct CompletionChoice {
    message: CompletionMessage,
}
#[derive(Deserialize)]
struct CompletionMessage {
    content: String,
}

#[tauri::command]
async fn chat_completion(
    state: tauri::State<'_, ModelState>,
    messages: Vec<ChatMessage>,
) -> Result<String, String> {
    let port = state
        .port
        .lock()
        .map_err(|_| "Model port lock is unavailable".to_string())?
        .ok_or("No model is running")?;
    let client = Client::builder()
        .timeout(Duration::from_secs(300))
        .build()
        .map_err(|e| e.to_string())?;
    let response = client
        .post(format!("http://127.0.0.1:{port}/v1/chat/completions"))
        .json(&CompletionRequest {
            messages: &messages,
        })
        .send()
        .await
        .map_err(|e| format!("Request to local model failed: {e}"))?;
    if !response.status().is_success() {
        return Err(format!("Local model returned HTTP {}", response.status()));
    }
    let body: CompletionResponse = response
        .json()
        .await
        .map_err(|e| format!("Invalid completion response: {e}"))?;
    body.choices
        .into_iter()
        .next()
        .map(|choice| choice.message.content)
        .ok_or_else(|| "Local model returned no completion choices".into())
}

fn history_path(app: &tauri::AppHandle) -> Result<PathBuf, String> {
    let dir = app
        .path()
        .app_data_dir()
        .map_err(|e| format!("Could not locate app data directory: {e}"))?;
    fs::create_dir_all(&dir).map_err(|e| format!("Could not create app data directory: {e}"))?;
    Ok(dir.join("conversation-history.enc"))
}

fn encryption_key() -> Result<[u8; 32], String> {
    let entry = Entry::new(KEYRING_SERVICE, KEYRING_USER)
        .map_err(|e| format!("Secure key store unavailable: {e}"))?;
    match entry.get_password() {
        Ok(value) => {
            let bytes =
                hex::decode(value).map_err(|_| "Stored history key is invalid".to_string())?;
            bytes
                .try_into()
                .map_err(|_| "Stored history key has invalid length".to_string())
        }
        Err(keyring::Error::NoEntry) => {
            let mut key = [0u8; 32];
            OsRng
                .try_fill_bytes(&mut key)
                .map_err(|e| format!("Could not generate history key: {e}"))?;
            entry
                .set_password(&hex::encode(key))
                .map_err(|e| format!("Could not store history key securely: {e}"))?;
            Ok(key)
        }
        Err(e) => Err(format!("Could not access history key securely: {e}")),
    }
}

fn encrypt_history(messages: &[ChatMessage], key: &[u8; 32]) -> Result<Vec<u8>, String> {
    let plaintext =
        serde_json::to_vec(messages).map_err(|e| format!("Could not serialize history: {e}"))?;
    let cipher = Aes256Gcm::new_from_slice(key)
        .map_err(|e| format!("Could not initialize encryption: {e}"))?;
    let mut nonce_bytes = [0u8; 12];
    OsRng
        .try_fill_bytes(&mut nonce_bytes)
        .map_err(|e| format!("Could not generate encryption nonce: {e}"))?;
    let ciphertext = cipher
        .encrypt(Nonce::from_slice(&nonce_bytes), plaintext.as_ref())
        .map_err(|_| "Could not encrypt history".to_string())?;
    let mut output = nonce_bytes.to_vec();
    output.extend(ciphertext);
    Ok(output)
}

fn decrypt_history(data: &[u8], key: &[u8; 32]) -> Result<Vec<ChatMessage>, String> {
    if data.len() < 12 {
        return Err("Encrypted history file is truncated".into());
    }
    let cipher = Aes256Gcm::new_from_slice(key)
        .map_err(|e| format!("Could not initialize encryption: {e}"))?;
    let plaintext = cipher
        .decrypt(Nonce::from_slice(&data[..12]), &data[12..])
        .map_err(|_| "History authentication failed".to_string())?;
    serde_json::from_slice(&plaintext)
        .map_err(|e| format!("Could not parse decrypted history: {e}"))
}

#[tauri::command]
fn load_history(app: tauri::AppHandle) -> Result<Vec<ChatMessage>, String> {
    let path = history_path(&app)?;
    if !path.exists() {
        return Ok(Vec::new());
    }
    let encrypted = fs::read(path).map_err(|e| format!("Could not read encrypted history: {e}"))?;
    decrypt_history(&encrypted, &encryption_key()?)
}

#[tauri::command]
fn save_history(app: tauri::AppHandle, messages: Vec<ChatMessage>) -> Result<(), String> {
    let encrypted = encrypt_history(&messages, &encryption_key()?)?;
    let path = history_path(&app)?;
    let temporary = path.with_extension("enc.tmp");
    fs::write(&temporary, encrypted)
        .map_err(|e| format!("Could not write encrypted history: {e}"))?;
    fs::rename(&temporary, &path).map_err(|e| format!("Could not finalize encrypted history: {e}"))
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    let app = tauri::Builder::default()
        .manage(ModelState::default())
        .plugin(tauri_plugin_dialog::init())
        .plugin(tauri_plugin_shell::init())
        .invoke_handler(tauri::generate_handler![
            ci_model_path,
            start_model,
            stop_model,
            chat_completion,
            load_history,
            save_history
        ])
        .build(tauri::generate_context!())
        .expect("error while building Tauri application");
    app.run(|handle, event| {
        if matches!(event, RunEvent::Exit) {
            if let Some(state) = handle.try_state::<ModelState>() {
                let _ = stop_model_inner(&state);
            }
        }
    });
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn encrypted_history_round_trips_and_authenticates() {
        let key = [7u8; 32];
        let messages = vec![ChatMessage {
            role: "user".into(),
            content: "private text".into(),
        }];
        let encrypted = encrypt_history(&messages, &key).unwrap();
        assert!(
            !encrypted
                .windows(12)
                .any(|window| window == b"private text")
        );
        assert_eq!(decrypt_history(&encrypted, &key).unwrap(), messages);
        let mut tampered = encrypted;
        let last = tampered.len() - 1;
        tampered[last] ^= 1;
        assert!(decrypt_history(&tampered, &key).is_err());
    }

    #[test]
    fn encrypted_history_rejects_truncated_input() {
        assert!(decrypt_history(&[0; 11], &[0; 32]).is_err());
    }
}
