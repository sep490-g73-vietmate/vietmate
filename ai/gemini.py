"""Small Gemini & OpenRouter REST client (standard library only): text generation with throttling / retries and query embeddings.

Settings come from the environment or the project .env: OPEN_ROUTER_KEY (or OPENROUTER_API_KEY), GEMINI_API_KEY,
and for the service QDRANT_URL / QDRANT_API_KEY.
"""
import json
import os
import re
import time
import urllib.error
import urllib.request

from common import HERE, SYSTEM_PROMPT

BASE = "https://generativelanguage.googleapis.com/v1beta/models/"
OPENROUTER_CHAT_URL = "https://openrouter.ai/api/v1/chat/completions"
DEFAULT_OPENROUTER_MODEL = "google/gemini-2.5-flash-lite"
FALLBACK_OPENROUTER_MODEL = "google/gemini-2.5-flash-lite"
with open(os.path.join(HERE, "itinerary_schema.json"), encoding="utf-8") as _sf:
    SCHEMA = json.load(_sf)
for _k in ("$schema", "$id", "title", "description"):
    SCHEMA.pop(_k, None)


def setting(name, default=None):
    if os.environ.get(name):
        return os.environ[name].strip()
    for rel in (("..", ".env"), ("..", "..", ".env")):
        env = os.path.join(HERE, *rel)
        if os.path.exists(env):
            with open(env, encoding="utf-8") as ef:
                for line in ef:
                    if line.startswith(name + "="):
                        val = line.split("=", 1)[1].strip()
                        if val:
                            return val
    return default


def openrouter_key():
    return setting("OPENROUTER_API_KEY") or setting("OPEN_ROUTER_KEY")


def normalize_openrouter_model(model):
    m = (model or "").strip()
    if not m:
        return DEFAULT_OPENROUTER_MODEL
    if "/" in m:
        return m
    low = m.lower()
    if "lite" in low:
        return FALLBACK_OPENROUTER_MODEL
    if low.startswith("gemini-"):
        return DEFAULT_OPENROUTER_MODEL
    return f"google/{m}"


class GeminiError(RuntimeError):
    pass


def post_json(url, body, headers, timeout=65):
    req_headers = {
        "Content-Type": "application/json",
        "User-Agent": "VietMate-AI/1.0",
        "ngrok-skip-browser-warning": "true",
        **headers,
    }
    req = urllib.request.Request(url, json.dumps(body).encode("utf-8"), req_headers)
    with urllib.request.urlopen(req, timeout=timeout) as r:
        return json.load(r)


class Gemini:
    def __init__(self, model, rpm=8, use_schema=False, tries=4, timeout=55):
        """tries / timeout: batch scripts wait out overloads; the HTTP service gives up sooner.
        Prefers OpenRouter when OPEN_ROUTER_KEY / OPENROUTER_API_KEY is set, and falls back to Gemini Direct."""
        self.model, self.gap, self.last, self.use_schema = model, 60.0 / rpm, 0.0, use_schema
        self.tries, self.timeout = tries, timeout
        self.or_key = openrouter_key()
        self.key = setting("GEMINI_API_KEY")
        if not self.or_key and not self.key:
            raise GeminiError("Neither OPEN_ROUTER_KEY (OPENROUTER_API_KEY) nor GEMINI_API_KEY is set")
        if self.or_key:
            self.or_model = normalize_openrouter_model(setting("AI_OPENROUTER_MODEL") or model)

    def chat(self, messages, temperature=0.7):
        """messages: [(role, text)] with role user / model. Returns the answer text."""
        if self.or_key:
            try:
                return self._chat_openrouter(messages, temperature)
            except GeminiError as e:
                if self.key:
                    print(f"  OpenRouter failed ({e}), falling back to Gemini direct API...", flush=True)
                    return self._chat_gemini(messages, temperature)
                raise
        return self._chat_gemini(messages, temperature)

    def _chat_openrouter(self, messages, temperature=0.7):
        oa_msgs = [{"role": "system", "content": SYSTEM_PROMPT}] + [
            {"role": "assistant" if r == "model" else r, "content": t} for r, t in messages
        ]
        for attempt in range(self.tries):
            time.sleep(max(0.0, self.last + self.gap - time.time()))
            self.last = time.time()
            resp_fmt = ({"type": "json_schema",
                         "json_schema": {"name": "itinerary", "strict": True, "schema": SCHEMA}}
                        if self.use_schema else {"type": "json_object"})
            body = {"model": self.or_model, "messages": oa_msgs, "temperature": temperature,
                    "max_tokens": 2000, "response_format": resp_fmt}
            try:
                res = post_json(OPENROUTER_CHAT_URL, body,
                                {"Authorization": f"Bearer {self.or_key}"}, self.timeout)
                content = res["choices"][0]["message"]["content"]
                if not content or not content.strip():
                    raise KeyError("empty choices[0].message.content")
                return content
            except urllib.error.HTTPError as e:
                text = e.read().decode(errors="replace")
                if e.code == 400 and self.use_schema:
                    self.use_schema = False
                    continue
                if e.code == 402 and "in_flight" in text and attempt < self.tries - 1:
                    print("  OpenRouter in-flight credit settling, waiting 8s...", flush=True)
                    time.sleep(8)
                    continue
                if e.code not in (429, 500, 502, 503, 504):
                    raise GeminiError(f"OpenRouter {e.code}: {text[:300] or 'empty body'}")
                wait = min(10 * 2 ** attempt, self.timeout)
                print(f"  OpenRouter {e.code}, retry in {wait}s", flush=True)
                time.sleep(wait)
            except (OSError, KeyError, IndexError) as e:
                if self.use_schema:
                    print(f"  Thử lại OpenRouter với json_object do lỗi/timeout ({e!r})...", flush=True)
                    self.use_schema = False
                    continue
                print(f"  OpenRouter {e!r}, retry", flush=True)
                time.sleep(min(15, 5 * 2 ** attempt))
        raise GeminiError("OpenRouter kept failing, try again later")

    def _chat_gemini(self, messages, temperature=0.7):
        if not self.key:
            raise GeminiError("GEMINI_API_KEY is not set")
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


def _l2_normalize(vec, dims=768):
    sliced = vec[:dims] if dims and len(vec) > dims else vec
    norm = sum(float(v) ** 2 for v in sliced) ** 0.5
    return [float(v) / norm if norm > 0 else 0.0 for v in sliced]


def embed_texts(texts, model="gemini-embedding-001", dims=768, task_type="RETRIEVAL_DOCUMENT"):
    """Batch-embed texts into 768-dim L2-normalized vectors. Prefers paid OPEN_ROUTER_KEY over free GEMINI_API_KEY."""
    or_key = openrouter_key()
    if or_key:
        or_model = model if "/" in model else f"google/{model}"
        body = {"model": or_model, "input": list(texts), "encoding_format": "float", "dimensions": dims}
        try:
            res = post_json("https://openrouter.ai/api/v1/embeddings", body,
                            {"Authorization": f"Bearer {or_key}"}, timeout=60)
        except urllib.error.HTTPError as e:
            if e.code == 400:
                body.pop("dimensions", None)
                res = post_json("https://openrouter.ai/api/v1/embeddings", body,
                                {"Authorization": f"Bearer {or_key}"}, timeout=60)
            else:
                raise
        items = sorted(res["data"], key=lambda d: d.get("index", 0))
        return [_l2_normalize(d["embedding"], dims) for d in items]

    reqs = [{"model": f"models/{model}", "content": {"parts": [{"text": t}]},
             "taskType": task_type, "outputDimensionality": dims} for t in texts]
    res = post_json(f"{BASE}{model}:batchEmbedContents", {"requests": reqs},
                    {"x-goog-api-key": setting("GEMINI_API_KEY")}, timeout=120)
    return [_l2_normalize(e["values"], dims) for e in res["embeddings"]]


def embed_query(text, model="gemini-embedding-001", dims=768):
    """Same settings as the app's EmbeddingService.embedQuery, so the vectors match the Qdrant collection."""
    return embed_texts([text], model=model, dims=dims, task_type="RETRIEVAL_QUERY")[0]
