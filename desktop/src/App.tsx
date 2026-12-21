import { useEffect, useRef, useState, type FormEvent, type KeyboardEvent } from "react";
import { invoke } from "@tauri-apps/api/core";
import { open } from "@tauri-apps/plugin-dialog";
import "./App.css";

type Role = "user" | "assistant";
type ChatMessage = { role: Role; content: string };

function App() {
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [draft, setDraft] = useState("");
  const [modelPath, setModelPath] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [notice, setNotice] = useState("");
  const [modelStatus, setModelStatus] = useState<"empty" | "loading" | "ready">("empty");
  const scrollRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    invoke<ChatMessage[]>("load_history")
      .then(setMessages)
      .catch(() => setNotice("Secure conversation storage is unavailable on this device."));

    invoke<string | null>("ci_model_path").then((path) => {
      if (!path) return;
      setModelPath(path);
      setModelStatus("loading");
      return invoke<number>("start_model", { modelPath: path })
        .then(() => {
          setModelStatus("ready");
          setNotice("Model loaded locally. Prompts and replies stay on this computer.");
        })
        .catch((error) => {
          setModelStatus("empty");
          setNotice(String(error));
        });
    }).catch(() => undefined);
  }, []);

  useEffect(() => {
    scrollRef.current?.scrollTo({ top: scrollRef.current.scrollHeight, behavior: "smooth" });
  }, [messages, busy]);

  async function chooseModel() {
    setNotice("");
    try {
      const selected = await open({
        title: "Choose a local GGUF model",
        multiple: false,
        filters: [{ name: "GGUF model", extensions: ["gguf"] }],
      });
      if (typeof selected !== "string") return;
      setModelPath(selected);
      setModelStatus("loading");
      await invoke<number>("start_model", { modelPath: selected });
      setModelStatus("ready");
      setNotice("Model loaded locally. Prompts and replies stay on this computer.");
    } catch (error) {
      setModelStatus("empty");
      setNotice(String(error));
    }
  }

  async function stopModel() {
    try {
      await invoke("stop_model");
    } finally {
      setModelStatus("empty");
      setModelPath(null);
    }
  }

  async function submit(event?: FormEvent) {
    event?.preventDefault();
    const text = draft.trim();
    if (!text || busy || modelStatus !== "ready") return;
    const nextMessages: ChatMessage[] = [...messages, { role: "user", content: text }];
    setDraft("");
    setMessages(nextMessages);
    setBusy(true);
    setNotice("");
    try {
      const reply = await invoke<string>("chat_completion", { messages: nextMessages });
      const savedMessages: ChatMessage[] = [...nextMessages, { role: "assistant", content: reply }];
      setMessages(savedMessages);
      await invoke("save_history", { messages: savedMessages });
    } catch (error) {
      setNotice(`Could not complete the reply: ${String(error)}`);
    } finally {
      setBusy(false);
    }
  }

  function handleKeyDown(event: KeyboardEvent<HTMLTextAreaElement>) {
    if (event.key === "Enter" && !event.shiftKey) {
      event.preventDefault();
      void submit();
    }
  }

  return (
    <div className="desktop-shell">
      <aside className="sidebar">
        <div className="brand-row">
          <div className="brand-mark" aria-hidden="true">H</div>
          <div><div className="brand-name">HYDRA</div><div className="brand-subtitle">DESKTOP</div></div>
        </div>

        <div className="sidebar-section-label">WORKSPACE</div>
        <button className="nav-item nav-item-active" type="button">
          <span className="nav-icon">◫</span><span>Chat</span><span className="nav-dot" />
        </button>
        <div className="sidebar-section-label model-label">LOCAL MODEL</div>
        <button className="model-picker" type="button" onClick={() => void chooseModel()} aria-label="Choose local model">
          <span className="model-glyph">◇</span>
          <span className="model-picker-copy"><strong>{modelPath ? fileName(modelPath) : "Choose a model"}</strong><small>{modelPath ? "GGUF · on this device" : "Open a local GGUF file"}</small></span>
          <span className="plus">+</span>
        </button>

        <div className="sidebar-spacer" />
        <div className="privacy-card">
          <span className="privacy-icon">◈</span>
          <div><strong>Private by design</strong><p>Inference runs on this computer. No prompt leaves the device.</p></div>
        </div>
        <div className="sidebar-foot"><span className="status-led" />Local-only workspace</div>
      </aside>

      <main className="main-panel">
        <header className="topbar">
          <div className="breadcrumbs"><span>Workspace</span><span className="crumb-divider">/</span><strong>Chat</strong></div>
          <div className="topbar-right">
            <span className={`connection-pill ${modelStatus === "ready" ? "is-ready" : ""}`}><i />{modelStatus === "ready" ? "Model ready" : modelStatus === "loading" ? "Loading model" : "No model loaded"}</span>
            {modelStatus === "ready" && <button className="stop-button" type="button" onClick={() => void stopModel()}>Unload</button>}
          </div>
        </header>

        <section className="chat-area" ref={scrollRef} aria-live="polite">
          {messages.length === 0 ? (
            <div className="welcome-state">
              <div className="welcome-symbol"><span>H</span><i /></div>
              <div className="eyebrow">YOUR PRIVATE AI WORKSPACE</div>
              <h1>Think locally.<br /><em>Keep everything yours.</em></h1>
              <p>Choose a GGUF model on your computer to start a private, offline conversation.</p>
              <button className="primary-button" type="button" onClick={() => void chooseModel()} aria-label="Choose local model"><span>＋</span> Choose local model</button>
              <div className="welcome-footnote"><span>01</span> Select a .gguf file <b /> <span>02</span> Chat stays on this device</div>
            </div>
          ) : (
            <div className="message-list">
              {messages.map((message, index) => (
                <article className={`message message-${message.role}`} key={`${message.role}-${index}`}>
                  <div className="message-avatar">{message.role === "assistant" ? "H" : "YOU"}</div>
                  <div className="message-content"><div className="message-author">{message.role === "assistant" ? "HYDRA" : "YOU"}</div><p>{message.content}</p></div>
                </article>
              ))}
              {busy && <article className="message message-assistant"><div className="message-avatar">H</div><div className="message-content"><div className="message-author">HYDRA</div><div className="typing-dots"><i /><i /><i /></div></div></article>}
            </div>
          )}
        </section>

        <div className="composer-wrap">
          {notice && <div className={`notice ${notice.startsWith("Could not") || notice.includes("unavailable") ? "notice-error" : ""}`}>{notice}</div>}
          <form className="composer" onSubmit={(event) => void submit(event)}>
            <textarea data-testid="chat-input" value={draft} onChange={(event) => setDraft(event.currentTarget.value)} onKeyDown={handleKeyDown} placeholder={modelStatus === "ready" ? "Message Hydra…" : "Load a local model to begin"} disabled={modelStatus !== "ready" || busy} rows={1} />
            <div className="composer-footer"><span>Enter to send <b>·</b> Shift + Enter for a new line</span><button className="send-button" type="submit" disabled={!draft.trim() || busy || modelStatus !== "ready"} aria-label="Send message"><svg viewBox="0 0 20 20" aria-hidden="true"><path d="M3.5 10 16 4.5l-3.1 11-2.7-4.2L3.5 10Z" /><path d="m10.2 11.3 5.8-6.8" /></svg></button></div>
          </form>
          <div className="composer-caption">Hydra runs locally. Responses may be inaccurate; review important information.</div>
        </div>
      </main>
    </div>
  );
}

function fileName(path: string) {
  return path.split(/[\\/]/).pop() || path;
}

export default App;
