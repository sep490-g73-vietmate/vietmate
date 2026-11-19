"""AI itinerary service: the Spring Boot backend calls it over HTTP (standard library only).

Run:   python3 service.py [--port 8090] [--engine gemini|ollama]
Env:   GEMINI_API_KEY, QDRANT_URL, QDRANT_API_KEY (from .env), optional AI_SERVICE_KEY (then every request must
       send the header X-Service-Key), GEMINI_MODEL, OLLAMA_URL / OLLAMA_MODEL for the fine-tuned model.

  GET  /health
  POST /places/search  {"province": "Đà Nẵng", "query": "biển, chụp ảnh", "limit": 20}
  POST /itineraries    {"request": "...", "province": "Đà Nẵng", "days": 3, "budget_vnd": 5000000, "pace": "NORMAL",
                       "adults": 2, "children": 0}

/itineraries answers 200 with the itinerary when it passes every check, 422 with the itinerary and the
remaining errors when it does not (the backend decides: show with warnings or ask again), 400 for a bad request,
502 when the model is unavailable. The engine is chosen by the baseline vs fine-tune comparison (README).
"""
import argparse, json, os, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

from common import candidate_view, user_prompt, validate, SYSTEM_PROMPT
from gemini import Gemini, GeminiError, SCHEMA, post_json, setting
from rag.retrieval import Retriever

PACES = ("RELAXED", "NORMAL", "PACKED")


class Ollama:
    """The fine-tuned model exported to GGUF (last cell of the notebook) and served by Ollama."""

    def __init__(self, url, model):
        self.url, self.model = url.rstrip("/"), model

    def chat(self, messages, temperature=0.2):
        msgs = [{"role": "system", "content": SYSTEM_PROMPT}] + \
               [{"role": "assistant" if r == "model" else r, "content": t} for r, t in messages]
        try:
            res = post_json(f"{self.url}/api/chat", {"model": self.model, "messages": msgs, "stream": False,
                                                     "format": SCHEMA, "options": {"temperature": temperature}}, {})
        except OSError as e:   # URLError and HTTPError are OSErrors
            raise GeminiError(f"ollama: {e}")
        return res["message"]["content"]


class Engine:
    def __init__(self, name, model=None):
        self.name = name
        if name == "ollama":
            self.model = model or setting("OLLAMA_MODEL", "vietmate-itinerary")
            self.llm = Ollama(setting("OLLAMA_URL", "http://localhost:11434"), self.model)
        else:
            self.model = model or setting("GEMINI_MODEL", "gemini-3.8-flash")
            self.llm = Gemini(self.model, rpm=60, tries=2, timeout=60)
        self.retriever = Retriever()

    def itinerary(self, req):
        sc = {"request": req["request"], "province": req["province"], "days": req["days"],
              "budget_vnd": req["budget_vnd"], "pace": req.get("pace", "NORMAL"),
              "adults": req.get("adults", 1), "children": req.get("children", 0)}
        t = time.time()
        cands, method = self.retriever.candidates(sc["province"], req.get("interests") or req["request"], seed=0)
        if not cands:
            return 400, {"error": f"no places for province '{sc['province']}'"}
        t_rag = time.time() - t
        prompt = user_prompt(sc, cands)
        first = self.llm.chat([("user", prompt)])
        it, errors = validate(first, sc, cands)
        repaired = False
        if errors:   # one repair round with the validator's messages
            fix = "Lịch trình trên có lỗi sau, hãy sửa và trả lại toàn bộ JSON:\n- " + "\n- ".join(errors[:15])
            second = self.llm.chat([("user", prompt), ("model", first), ("user", fix)])
            it2, errors2 = validate(second, sc, cands)
            if it2 is not None and len(errors2) <= len(errors):
                it, errors, repaired = it2, errors2, True
        by_id = {p["google_place_id"]: p for p in cands}
        for day in (it or {}).get("days", []):   # add what the map and the activity rows need
            for a in day.get("activities", []):
                p = by_id.get(a.get("place_id"))
                if p:
                    a["address"] = p.get("address")
                    a["place_type"] = p["place_type"]
        body = {"itinerary": it, "errors": errors, "repaired": repaired, "engine": self.name, "model": self.model,
                "retrieval": method, "candidates": [candidate_view(p) for p in cands],
                "timing": {"retrieval_s": round(t_rag, 2), "total_s": round(time.time() - t, 2)}}
        return (200 if it is not None and not errors else 422), body


def check_itinerary_request(b):
    for key, kind in (("request", str), ("province", str), ("days", int), ("budget_vnd", int)):
        if not isinstance(b.get(key), kind) or (kind is str and not b[key].strip()):
            return f"'{key}' is required ({kind.__name__})"
    if not 1 <= b["days"] <= 10:
        return "'days' must be 1-10"
    if b["budget_vnd"] <= 0:
        return "'budget_vnd' must be positive"
    if not isinstance(b.get("adults", 1), int) or not 1 <= b.get("adults", 1) <= 50:
        return "'adults' must be 1-50"
    if not isinstance(b.get("children", 0), int) or not 0 <= b.get("children", 0) <= 50:
        return "'children' must be 0-50"
    if b.get("pace", "NORMAL") not in PACES:
        return f"'pace' must be one of {PACES}"
    return None


def make_handler(engine, service_key):
    class Handler(BaseHTTPRequestHandler):
        def _send(self, status, body):
            data = json.dumps(body, ensure_ascii=False).encode()
            self.send_response(status)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)

        def _authorised(self):
            if service_key and self.headers.get("X-Service-Key") != service_key:
                self._send(401, {"error": "missing or wrong X-Service-Key"})
                return False
            return True

        def do_GET(self):
            if self.path == "/health":
                return self._send(200, {"status": "UP", "engine": engine.name, "model": engine.model})
            self._send(404, {"error": "not found"})

        def do_POST(self):
            if not self._authorised():
                return
            try:
                if self.headers.get("Transfer-Encoding", "").lower() == "chunked":
                    chunks = []
                    while True:
                        line = self.rfile.readline().strip()
                        if not line:
                            break
                        chunk_size = int(line, 16)
                        if chunk_size == 0:
                            self.rfile.readline()
                            break
                        chunks.append(self.rfile.read(chunk_size))
                        self.rfile.readline()
                    raw_data = b"".join(chunks)
                else:
                    length = int(self.headers.get("Content-Length", 0))
                    raw_data = self.rfile.read(length) if length > 0 else b""
                body = json.loads(raw_data.decode("utf-8") if raw_data else "{}")
            except Exception as e:
                return self._send(400, {"error": f"body must be JSON: {e}"})
            try:
                if self.path == "/places/search":
                    if not body.get("province") or not body.get("query"):
                        return self._send(400, {"error": "'province' and 'query' are required"})
                    places, method = engine.retriever.candidates(body["province"], body["query"],
                                                                 k=min(int(body.get("limit", 20)), 50))
                    return self._send(200, {"retrieval": method, "places": [candidate_view(p) for p in places]})
                if self.path == "/itineraries":
                    problem = check_itinerary_request(body)
                    if problem:
                        return self._send(400, {"error": problem})
                    return self._send(*engine.itinerary(body))
                self._send(404, {"error": "not found"})
            except GeminiError as e:
                self._send(502, {"error": f"model unavailable: {e}"})

        def log_message(self, fmt, *args):
            print(f"{self.address_string()} {fmt % args}", flush=True)

    return Handler


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--host", default="127.0.0.1")
    ap.add_argument("--port", type=int, default=int(os.environ.get("AI_SERVICE_PORT", 8090)))
    ap.add_argument("--engine", choices=["gemini", "ollama"], default=setting("AI_ENGINE", "gemini"))
    ap.add_argument("--model", default=None, help="Tùy chọn ghi đè tên model (mặc định vietmate-itinerary cho ollama)")
    args = ap.parse_args()
    engine = Engine(args.engine, model=args.model)
    server = ThreadingHTTPServer((args.host, args.port), make_handler(engine, setting("AI_SERVICE_KEY")))
    print(f"AI service on http://{args.host}:{args.port} (engine {engine.name}, model {engine.model})", flush=True)
    server.serve_forever()


if __name__ == "__main__":
    main()
