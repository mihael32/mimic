"""Runs the voice cloning for The Mimic on your own PC. Start it before playing."""
import atexit, json, re, shutil, tempfile, urllib.request, uuid, wave
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path

import numpy as np
from faster_whisper import WhisperModel
from TTS.api import TTS

BRAIN = "gemma3:4b"   # Ollama model that invents the sentences
OLLAMA = "http://127.0.0.1:11434/api/chat"
LANGUAGES = {"en", "es", "fr", "de", "it", "pt", "pl", "tr", "ru", "nl", "cs", "ar", "zh", "hu", "ko", "ja", "hi"}

PERSONA = """You are the Mimic, a creature in a Minecraft horror game. You stole a player's face and voice
and pretend to be them. Answer what was just said with ONE short, new, creepy sentence (under 20 words).
Talk casually like a player, then make it slightly wrong. Refer to things said earlier.
Never repeat a player's sentence or your own. Keep it game horror: no gore, slurs or self-harm,
and never claim real emergencies. Write only the spoken words, in the language with code "{lang}"."""

history = []          # (player, who spoke, text), shared so it follows the conversation
language = "en"       # changes to whatever language it hears

folder = Path(tempfile.mkdtemp(prefix="mimic_"))
atexit.register(shutil.rmtree, folder, True)
print("Loading AI models (the first time downloads about 2 GB)...")
ears = WhisperModel("base", device="cpu", compute_type="int8")
voice = TTS("tts_models/multilingual/multi-dataset/xtts_v2")
try:
    import torch
    if torch.cuda.is_available():
        voice.to("cuda")
except ImportError:
    pass

def save(path, pcm):
    with wave.open(str(path), "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(48000); w.writeframes(pcm)

def think(player, said):
    messages = [{"role": "system", "content": PERSONA.format(lang=language)}]
    for owner, speaker, text in history[-12:]:
        if speaker == "mimic":
            messages.append({"role": "assistant", "content": text})
        else:
            messages.append({"role": "user", "content": f"Player {owner[:4]}: {text}"})
    if not said:
        messages.append({"role": "user", "content": "(Everyone is silent. Say something first.)"})
    body = json.dumps({"model": BRAIN, "messages": messages, "stream": False,
                       "options": {"temperature": 1.0, "num_predict": 60}}).encode()
    try:
        request = urllib.request.Request(OLLAMA, body, {"Content-Type": "application/json"})
        with urllib.request.urlopen(request, timeout=90) as response:
            text = json.load(response)["message"]["content"]
    except (OSError, KeyError, ValueError) as error:
        print(f"Ollama did not answer ({error}). Is it running, and did you run: ollama pull {BRAIN}")
        return ""
    lines = text.strip().splitlines()
    return re.sub(r'["*_#]', "", lines[0]).strip()[:200] if lines else ""

def learn(player, pcm):
    """Remembers a player's voice and words. Returns what they said."""
    global language
    samples = folder / player
    samples.mkdir(exist_ok=True)
    said = ""
    if pcm:
        clip = samples / f"{uuid.uuid4().hex}.wav"
        save(clip, pcm)
        parts, info = ears.transcribe(str(clip), vad_filter=True)
        said = " ".join(part.text for part in parts).strip()
        if not said:          # only noise
            clip.unlink()
            return ""
        if info.language in LANGUAGES and info.language_probability > 0.6:
            language = info.language
        history.append((player, "player", said))
        del history[:-30]
        print(f"Heard ({info.language}): {said}")
    return said

def answer(speaker, copy, pcm):
    said = learn(speaker, pcm)
    if pcm and not said:
        return None
    samples = folder / copy
    clips = sorted(samples.glob("*.wav"), key=lambda p: p.stat().st_size, reverse=True)
    for extra in clips[8:]:
        extra.unlink()
    clips = clips[:8]
    if sum(c.stat().st_size for c in clips) < 6 * 96000:   # needs about 6 seconds of your voice
        return None
    text = think(speaker, said)
    if not text:
        return None
    history.append((copy, "mimic", text))
    print(f"Mimic: {text}")
    wav = voice.tts(text=text, speaker_wav=[str(c) for c in clips],
                    language="zh-cn" if language == "zh" else language)
    wav = np.clip(np.asarray(wav, dtype=np.float32), -1, 1)
    wav = np.interp(np.arange(len(wav) * 2) / 2, np.arange(len(wav)), wav)   # 24 kHz -> 48 kHz
    return (wav * 32767).astype("<i2").tobytes()

class Handler(BaseHTTPRequestHandler):
    def do_POST(self):
        try:
            player = str(uuid.UUID(self.headers.get("X-Mimic-Player", "")))
        except ValueError:
            return self.reply(400)
        length = int(self.headers.get("Content-Length") or 0)
        if length > 2_000_000:
            return self.reply(413)
        body = self.rfile.read(length)
        if self.path == "/forget":
            shutil.rmtree(folder / player, ignore_errors=True)
            history[:] = [h for h in history if h[0] != player]
            return self.reply(204)
        if self.path == "/learn":
            learn(player, body)
            return self.reply(204)
        if self.path != "/talk":
            return self.reply(404)
        try:
            copy = str(uuid.UUID(self.headers.get("X-Mimic-Copy", "")))
        except ValueError:
            return self.reply(400)
        audio = answer(player, copy, body)
        self.reply(200, audio) if audio else self.reply(204)

    def reply(self, code, body=b""):
        self.send_response(code)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

print("Ready. Now start Minecraft.")
HTTPServer(("127.0.0.1", 5055), Handler).serve_forever()
