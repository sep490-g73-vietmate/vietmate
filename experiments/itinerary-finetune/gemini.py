"""Small Gemini REST client (standard library only): text generation with throttling / retries and query embeddings.

Settings come from the environment or the project .env: GEMINI_API_KEY, and for the service QDRANT_URL / QDRANT_API_KEY.
"""
import json, os, re, time, urllib.error, urllib.request

from common import HERE, SYSTEM_PROMPT

BASE = "https://generativelanguage.googleapis.com/v1beta/models/"
SCHEMA = json.load(open(os.path.join(HERE, "itinerary_schema.json"), encoding="utf-8"))
for _k in ("$schema", "$id", "title", "description"):
    SCHEMA.pop(_k, None)


def setting(name, default=None):
    if os.environ.get(name):
        return os.environ[name].strip()
    env = os.path.join(HERE, "..", "..", ".env")
    if os.path.exists(env):
        for line in open(env, encoding="utf-8"):
            if line.startswith(name + "="):
                return line.split("=", 1)[1].strip()
    return default


class GeminiError(RuntimeError):
    pass


def post_json(url, body, headers, timeout=180):
    req = urllib.request.Request(url, json.dumps(body).encode(), {"Content-Type": "application/json", **headers})
    with urllib.request.urlopen(req, timeout=timeout) as r:
        return json.load(r)


class Gemini:
    def __init__(self, model, rpm=8, use_schema=True, tries=6, timeout=60):
        """tries / timeout: batch scripts wait out overloads; the HTTP service gives up sooner."""
        self.model, self.gap, self.last, self.use_schema = model, 60.0 / rpm, 0.0, use_schema
        self.tries, self.timeout = tries, timeout
        self.key = setting("GEMINI_API_KEY")
        if not self.key:
            raise GeminiError("GEMINI_API_KEY is not set")

    def chat(self, messages, temperature=0.7):
        """messages: [(role, text)] with role user / model. Returns the answer text."""
        config = {"temperature": temperature, "responseMimeType": "application/json"}
        if self.use_schema:
            config["responseJsonSchema"] = SCHEMA   # structured output: the answer must follow the schema
        body = {"systemInstruction": {"parts": [{"text": SYSTEM_PROMPT}]},
                "contents": [{"role": r, "parts": [{"text": t}]} for r, t in messages],
                "generationConfig": config}
        for attempt in range(self.tries):
            time.sleep(max(0.0, self.last + self.gap - time.time()))   # stay under the requests-per-minute quota
            self.last = time.time()
            try:
                res = post_json(f"{BASE}{self.model}:generateContent", body, {"x-goog-api-key": self.key}, self.timeout)
                parts = res["candidates"][0]["content"]["parts"]
                return "".join(p.get("text", "") for p in parts if not p.get("thought"))
            except urllib.error.HTTPError as e:
                text = e.read().decode(errors="replace")
                if e.code == 429 and "PerDay" in text:
                    raise GeminiError("daily quota used up")
                if e.code == 400 and self.use_schema and "responseJsonSchema" in text:
                    self.use_schema = False   # older models: plain JSON mode, the prompt describes the shape
                    config.pop("responseJsonSchema")
                    continue
                if e.code not in (429, 500, 503, 504):
                    raise GeminiError(f"Gemini {e.code}: {text[:300] or 'empty body'}")
                m = re.search(r'"retryDelay":\s*"(\d+)', text)
                wait = min(int(m.group(1)) + 1 if m else 10 * 2 ** attempt, self.timeout)
                print(f"  Gemini {e.code}, retry in {wait}s", flush=True)
                time.sleep(wait)
            except (OSError, KeyError) as e:   # URLError, socket timeout, empty answer
                if self.use_schema:
                    print(f"  Thử lại không dùng responseJsonSchema do timeout ({e!r})...", flush=True)
                    self.use_schema = False
                    config.pop("responseJsonSchema", None)
                    continue
                print(f"  {e!r}, retry", flush=True)
                time.sleep(min(15, 5 * 2 ** attempt))
        raise GeminiError("Gemini kept failing, try again later")


def embed_query(text, model="gemini-embedding-001", dims=768):
    """Same settings as the app's EmbeddingService.embedQuery, so the vectors match the Qdrant collection."""
    res = post_json(f"{BASE}{model}:embedContent",
                    {"content": {"parts": [{"text": text}]}, "taskType": "RETRIEVAL_QUERY", "outputDimensionality": dims},
                    {"x-goog-api-key": setting("GEMINI_API_KEY")}, timeout=30)
    return res["embedding"]["values"]
