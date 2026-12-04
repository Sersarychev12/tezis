import io
import json
import os
import threading
import wave
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

import numpy as np
import torch

MODEL_PATH = os.environ.get("SILERO_MODEL", "/opt/silero-tts/v5_ru.pt")
TOKEN = os.environ.get("SILERO_TOKEN", "")
SAMPLE_RATE = 48000
SPEAKERS = {"baya", "kseniya", "aidar", "xenia", "eugene"}
LOCK = threading.Lock()

torch.set_num_threads(2)
print("loading silero model", flush=True)
model = torch.package.PackageImporter(MODEL_PATH).load_pickle("tts_models", "model")
model.to(torch.device("cpu"))
print("model loaded", flush=True)


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def _send_json(self, code: int, payload: dict) -> None:
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self) -> None:
        if self.path == "/health":
            self._send_json(200, {"ok": True})
        else:
            self._send_json(404, {"error": "not found"})

    def do_POST(self) -> None:
        if self.path != "/tts":
            self._send_json(404, {"error": "not found"})
            return
        if TOKEN and self.headers.get("X-TTS-Token") != TOKEN:
            self._send_json(401, {"error": "bad token"})
            return
        try:
            length = int(self.headers.get("Content-Length", "0"))
            request = json.loads(self.rfile.read(length) or b"{}")
            text = str(request.get("text", "")).strip()[:600]
            speaker = str(request.get("speaker", "baya"))
            if speaker not in SPEAKERS:
                speaker = "baya"
            if not text:
                self._send_json(400, {"error": "empty text"})
                return
            with LOCK:
                audio = model.apply_tts(text=text, speaker=speaker, sample_rate=SAMPLE_RATE)
            samples = (
                audio.detach().cpu().numpy() * 32767
            ).clip(-32768, 32767).astype(np.int16)
            buffer = io.BytesIO()
            with wave.open(buffer, "wb") as wav:
                wav.setnchannels(1)
                wav.setsampwidth(2)
                wav.setframerate(SAMPLE_RATE)
                wav.writeframes(samples.tobytes())
            data = buffer.getvalue()
            self.send_response(200)
            self.send_header("Content-Type", "audio/wav")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)
        except Exception as exc:  # noqa: BLE001
            self._send_json(500, {"error": str(exc)})

    def log_message(self, fmt: str, *args) -> None:
        pass


if __name__ == "__main__":
    server = ThreadingHTTPServer(("127.0.0.1", 3002), Handler)
    print("listening on 127.0.0.1:3002", flush=True)
    server.serve_forever()
