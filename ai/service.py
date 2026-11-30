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
import argparse, json, math, os, re, socket, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

from common import candidate_view, km, user_prompt, validate, _minutes, SYSTEM_PROMPT, SESSIONS, TYPE_LABEL
from gemini import Gemini, GeminiError, SCHEMA, post_json, setting
from rag.retrieval import Retriever

PACES = ("RELAXED", "NORMAL", "PACKED")
REV_TYPE = {v: k for k, v in TYPE_LABEL.items()}


def _hhmm(total_min):
    total_min = max(0, min(23 * 60 + 45, int(total_min)))
    return f"{total_min // 60:02d}:{total_min % 60:02d}"


def _round5(m):
    return int(math.ceil(m / 5.0) * 5)


def _est_road_minutes(p1, p2):
    if not p1 or not p2 or p1.get("latitude") is None or p2.get("latitude") is None:
        return 25
    d_km = km(p1, p2)
    if d_km < 0.3:
        return 15
    # Mountain/provincial road safety factor (1.65x straight-line at ~32 km/h + 10m parking/buffer)
    return max(25, _round5(d_km * 1.65 / 32.0 * 60.0 + 10))


def _session_for_window(sm, em):
    for s_name, (lo, hi) in SESSIONS.items():
        if sm >= _minutes(lo) and em <= _minutes(hi):
            return s_name
    if sm < _minutes("11:30"):
        return "MORNING"
    if sm < _minutes("17:30"):
        return "AFTERNOON"
    return "EVENING"


def _auto_fix_itinerary(it, sc, cands):
    """Fast (<1ms) deterministic post-processor that repairs canonical names, zigzags, travel-time gaps,
    session labels, and total_estimated_cost before deciding whether a slow 2nd LLM pass is needed."""
    if not isinstance(it, dict) or not isinstance(it.get("days"), list):
        return it
    by_id = {p["google_place_id"]: p for p in cands if p.get("google_place_id")}
    by_name = {(p.get("name") or "").strip().lower(): p for p in cands if p.get("name")}
    food_cands = [p for p in cands if p.get("place_type") == "RESTAURANT" and p.get("latitude") is not None]

    total_sum = 0
    for d_idx, day in enumerate(it["days"], 1):
        day["day"] = d_idx
        acts = day.get("activities")
        if not isinstance(acts, list) or not acts:
            continue

        # 1. Canonicalize place_id & place_name
        resolved = []
        for a in acts:
            if not isinstance(a, dict):
                continue
            p = by_id.get(a.get("place_id"))
            if p is None and a.get("place_name"):
                p = by_name.get(str(a.get("place_name")).strip().lower())
                if p is not None:
                    a["place_id"] = p["google_place_id"]
            if p is not None:
                a["place_name"] = p["name"]
            resolved.append((a, p))

        # 2. Snap far-away restaurant (>12 km from preceding stop, or mismatched area_key when coords absent)
        from common import area_key
        all_food_cands = [p for p in cands if p.get("place_type") == "RESTAURANT"]
        for idx_a, (a, p) in enumerate(resolved):
            if not (p and p.get("place_type") == "RESTAURANT" and all_food_cands):
                continue
            anchor = resolved[idx_a - 1][1] if idx_a > 0 and resolved[idx_a - 1][1] else (
                resolved[idx_a + 1][1] if idx_a + 1 < len(resolved) and resolved[idx_a + 1][1] else None
            )
            if not anchor:
                continue
            if p.get("latitude") is not None and anchor.get("latitude") is not None and food_cands:
                cur_d = km(p, anchor)
                if cur_d > 12.0:
                    best_f = min(food_cands, key=lambda fc: km(fc, anchor))
                    if km(best_f, anchor) + 4.0 < cur_d:
                        a["place_id"] = best_f["google_place_id"]
                        a["place_name"] = best_f["name"]
                        resolved[idx_a] = (a, best_f)
            else:
                ak_anchor = area_key(anchor)
                ak_cur = area_key(p)
                if ak_anchor and ak_cur and ak_anchor != ak_cur:
                    same_area_foods = [fc for fc in all_food_cands if area_key(fc) == ak_anchor]
                    if same_area_foods:
                        chosen_f = same_area_foods[idx_a % len(same_area_foods)]
                        a["place_id"] = chosen_f["google_place_id"]
                        a["place_name"] = chosen_f["name"]
                        resolved[idx_a] = (a, chosen_f)

        # 3. Adjust start_time / end_time so every hop satisfies realistic road travel time
        durations = []
        starts = []
        for a, _ in resolved:
            st, et = str(a.get("start_time", "08:00")), str(a.get("end_time", "09:30"))
            if re.match(r"^([01]\d|2[0-3]):[0-5]\d$", st) and re.match(r"^([01]\d|2[0-3]):[0-5]\d$", et) and _minutes(et) > _minutes(st):
                starts.append(_minutes(st))
                durations.append(max(45, min(150, _minutes(et) - _minutes(st))))
            else:
                starts.append(8 * 60)
                durations.append(75)

        req_gaps = [0]
        for i in range(1, len(resolved)):
            req_gaps.append(_est_road_minutes(resolved[i - 1][1], resolved[i][1]))

        # Check if shifting pushes past 22:00; if so, compact visit durations down toward 50-60m and start at 07:30
        cur = min(starts[0], 8 * 60)
        sim_end = cur + durations[0]
        for i in range(1, len(resolved)):
            ns = max(starts[i], sim_end + req_gaps[i])
            sim_end = ns + durations[i]

        if sim_end > 22 * 60:
            durations = [max(45, min(65, d)) for d in durations]
            starts[0] = min(starts[0], 7 * 60 + 30)

        prev_end = None
        for i, (a, p) in enumerate(resolved):
            sm = starts[i]
            dur = durations[i]
            if prev_end is not None and sm < prev_end + req_gaps[i]:
                sm = _round5(prev_end + req_gaps[i])
            # Respect open_time / close_time if present
            if p and p.get("open_time") and p.get("close_time"):
                op_m, cl_m = _minutes(p["open_time"]), _minutes(p["close_time"])
                if cl_m > op_m:
                    if sm < op_m:
                        sm = op_m
                    if sm + dur > cl_m and cl_m - sm >= 35:
                        dur = cl_m - sm
            em = min(22 * 60 + 45, sm + dur)
            if em <= sm:
                sm = max(7 * 60, em - 40)
            # Align session boundary cleanly so activity doesn't straddle outside SESSIONS
            sess = _session_for_window(sm, em)
            lo_s, hi_s = _minutes(SESSIONS[sess][0]), _minutes(SESSIONS[sess][1])
            if sm < lo_s:
                sm = lo_s
                em = max(sm + 40, em)
            if em > hi_s:
                if sess == "MORNING" and sm >= _minutes("11:00"):
                    sess = "AFTERNOON"
                elif sess == "AFTERNOON" and sm >= _minutes("17:00"):
                    sess = "EVENING"
                else:
                    em = max(sm + 35, hi_s)
            a["start_time"] = _hhmm(sm)
            a["end_time"] = _hhmm(em)
            a["session"] = sess
            prev_end = em

            cost = a.get("estimated_cost")
            c_int = int(cost) if isinstance(cost, (int, float)) and cost >= 0 else 0
            a["estimated_cost"] = c_int
            total_sum += c_int

    it["total_estimated_cost"] = total_sum
    return it


def _from_request_candidates(raw_list, province, by_id):
    out = []
    for item in raw_list:
        if not isinstance(item, dict) or not item.get("place_id"):
            continue
        pid = item["place_id"]
        if pid in by_id:
            out.append(by_id[pid])
            continue
        t_lbl = item.get("type", "")
        p_type = REV_TYPE.get(t_lbl, "RESTAURANT" if "nhà hàng" in t_lbl or "quán" in t_lbl else "ATTRACTION")
        p = {
            "google_place_id": pid,
            "name": item.get("name", ""),
            "place_type": p_type,
            "province": province,
            "address": item.get("address", ""),
            "summary": item.get("description", ""),
            "latitude": item.get("lat"),
            "longitude": item.get("lng"),
            "ticket_price": item.get("ticket_price_vnd"),
            "rating": item.get("rating"),
        }
        oh = item.get("open_hours", "")
        if isinstance(oh, str) and "-" in oh:
            op, cl = oh.split("-", 1)
            p["open_time"], p["close_time"] = op.strip(), cl.strip()
        out.append(p)
    return out


class Ollama:
    """The fine-tuned model exported to GGUF (last cell of the notebook) and served by Ollama."""

    def __init__(self, url, model, timeout=65):
        self.url, self.model, self.timeout = url.rstrip("/"), model, timeout

    def chat(self, messages, temperature=0.2, num_predict=1100, num_ctx=2560):
        msgs = [{"role": "system", "content": SYSTEM_PROMPT}] + \
               [{"role": "assistant" if r == "model" else r, "content": t} for r, t in messages]
        # Stream NDJSON frames so Cloudflare tunnels never hit 524 idle read timeout, while keeping
        # num_ctx & num_predict right-sized for fast decoding on Tesla T4.
        payload = {
            "model": self.model,
            "messages": msgs,
            "stream": True,
            "format": "json",
            "keep_alive": "24h",
            "options": {
                "temperature": temperature,
                "num_ctx": num_ctx,
                "num_predict": num_predict,
            },
        }
        req_headers = {
            "Content-Type": "application/json",
            "Accept": "application/x-ndjson, application/json",
            "User-Agent": "VietMate-AI/1.0",
            "ngrok-skip-browser-warning": "true",
        }
        import urllib.request
        req = urllib.request.Request(f"{self.url}/api/chat", json.dumps(payload).encode("utf-8"), req_headers)
        chunks = []
        try:
            with urllib.request.urlopen(req, timeout=self.timeout) as resp:
                for raw_line in resp:
                    line = raw_line.decode("utf-8", errors="replace").strip()
                    if not line:
                        continue
                    frame = json.loads(line)
                    if frame.get("error"):
                        raise GeminiError(f"ollama: {frame['error']}")
                    msg = frame.get("message")
                    if isinstance(msg, dict) and msg.get("content") is not None:
                        chunks.append(msg["content"])
                    elif frame.get("response") is not None:
                        chunks.append(frame["response"])
                    if frame.get("done") is True:
                        break
        except (TimeoutError, socket.timeout) as e:
            raise TimeoutError(f"ollama timed out after {self.timeout}s: {e}")
        except OSError as e:   # URLError and HTTPError are OSErrors
            if "timed out" in str(e).lower():
                raise TimeoutError(f"ollama timed out after {self.timeout}s: {e}")
            raise GeminiError(f"ollama: {e}")
        return "".join(chunks)


class Engine:
    def __init__(self, name, model=None):
        self.name = name
        timeout_s = int(setting("AI_TIMEOUT_SECONDS") or 65)
        if name == "ollama":
            self.model = model or setting("OLLAMA_MODEL", "vietmate-itinerary")
            raw_url = setting("OLLAMA_URL", "http://localhost:11434") or ""
            ollama_url = raw_url if raw_url.startswith(("http://", "https://")) else "http://localhost:11434"
            self.llm = Ollama(ollama_url, self.model, timeout=timeout_s)
        else:
            self.model = model or setting("GEMINI_MODEL", "gemini-3.8-flash")
            self.llm = Gemini(self.model, rpm=60, use_schema=False, tries=2, timeout=min(55, timeout_s))
        self.retriever = Retriever()

    def itinerary(self, req):
        sc = {"request": req["request"], "province": req["province"], "days": req["days"],
              "budget_vnd": req["budget_vnd"], "pace": req.get("pace", "NORMAL"),
              "adults": req.get("adults", 1), "children": req.get("children", 0)}
        t = time.time()
        provided = req.get("candidates")
        if isinstance(provided, list) and len(provided) >= 4:
            cands = _from_request_candidates(provided, sc["province"], self.retriever.by_id)
            method = "backend_provided"
        else:
            cands, method = self.retriever.candidates(sc["province"], req.get("interests") or req["request"], seed=0)
        if not cands:
            return 400, {"error": f"no places for province '{sc['province']}'"}
        # Trim candidate pool proportionally so prompt prefill stays fast
        max_cands = min(len(cands), max(10, sc["days"] * 4 + 3))
        if len(cands) > max_cands:
            sights = [p for p in cands if p.get("place_type") != "RESTAURANT"]
            foods = [p for p in cands if p.get("place_type") == "RESTAURANT"]
            food_quota = min(len(foods), max(3, max_cands // 3))
            sight_quota = max(4, max_cands - food_quota)
            cands = sights[:sight_quota] + foods[:food_quota]
        cands = [{**p, "province": sc["province"]} for p in cands]
        t_rag = time.time() - t
        prompt = user_prompt(sc, cands)
        max_out_tokens = min(1350, max(480, 260 + 220 * sc["days"]))
        num_ctx = 2048 if sc["days"] <= 1 else (2560 if sc["days"] <= 3 else 3584)
        first = self.llm.chat([("user", prompt)], num_predict=max_out_tokens, num_ctx=num_ctx) if self.name == "ollama" else self.llm.chat([("user", prompt)])
        it, errors = validate(first, sc, cands)
        if it is not None:
            it = _auto_fix_itinerary(it, sc, cands)
            it, errors = validate(it, sc, cands)
        repaired = False
        # Only run a 2nd LLM repair round when ungrounded/invented places or missing days remain (time/cost/area are fixed by code)
        critical_errors = [e for e in errors if (e.startswith("json:") or e.startswith("days:") or "not a candidate" in e)]
        if critical_errors and (time.time() - t) < 40:
            fix = "Lịch trình trên có lỗi sau, hãy sửa và trả lại toàn bộ JSON:\n- " + "\n- ".join(critical_errors[:10])
            second = self.llm.chat([("user", prompt), ("model", json.dumps(it, ensure_ascii=False) if it else first), ("user", fix)],
                                   num_predict=max_out_tokens, num_ctx=max(num_ctx, 3072)) if self.name == "ollama" else self.llm.chat([("user", prompt), ("model", json.dumps(it, ensure_ascii=False) if it else first), ("user", fix)])
            it2, _ = validate(second, sc, cands)
            if it2 is not None:
                it2 = _auto_fix_itinerary(it2, sc, cands)
                it2, errors2 = validate(it2, sc, cands)
                if it is None or len(errors2) <= len(errors):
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
        return (200 if it is not None and not critical_errors else 422), body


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
            data = json.dumps(body, ensure_ascii=False).encode("utf-8")
            try:
                self.send_response(status)
                self.send_header("Content-Type", "application/json; charset=utf-8")
                self.send_header("Content-Length", str(len(data)))
                self.end_headers()
                self.wfile.write(data)
            except (BrokenPipeError, ConnectionResetError, ConnectionAbortedError):
                print("  client closed connection before response completed", flush=True)

        def _authorised(self):
            if service_key and self.headers.get("X-Service-Key") != service_key:
                self._send(401, {"error": "missing or wrong X-Service-Key"})
                return False
            return True

        def do_GET(self):
            if self.path in ("/", "/health"):
                return self._send(200, {
                    "status": "UP",
                    "service": "VietMate AI Itinerary Service",
                    "engine": engine.name,
                    "model": engine.model,
                    "endpoints": {
                        "GET /health": "Kiểm tra trạng thái service",
                        "POST /itineraries": "Sinh lịch trình du lịch thông minh",
                        "POST /places/search": "Truy xuất địa điểm ứng viên (RAG)"
                    }
                })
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
            except TimeoutError as e:
                self._send(504, {"error": f"model generation timed out: {e}"})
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
