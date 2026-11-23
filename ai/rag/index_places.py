"""Fill the Qdrant collection vietmate_places from the local MySQL places table, slowly enough for the Gemini
free tier (100 embeddings per minute). Same text, vector settings, point ids (places.id) and payload as the app's
PlaceEmbeddingService.indexAllPlaces, plus google_place_id so search hits map back to the source data.

Usage: python3 index_places.py [--per-minute 90] [--sights-only]
Resumable: points already in Qdrant are skipped. Sights go first, restaurants after, so a run stopped by the
daily quota already gives a useful collection. Afterwards places.vector_id is not updated – run the app's
reindex later if that column is needed.
"""
import argparse, json, os, subprocess, sys, time, urllib.error, urllib.request
_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
if _ROOT not in sys.path:
    sys.path.insert(0, _ROOT)

from gemini import BASE, post_json, setting

COLLECTION = "vietmate_places"
SQL = ("SELECT JSON_OBJECT('id', id, 'google_place_id', google_place_id, 'name', name, 'address', address, "
       "'province', province, 'place_type', place_type, 'description', description, 'ticket_price', ticket_price, "
       "'rating', rating, 'latitude', latitude, 'longitude', longitude) FROM places WHERE source = 'PLACE_DB' "
       "ORDER BY place_type = 'RESTAURANT', id")


def rows_from_mysql():
    env = dict(os.environ, MYSQL_PWD=setting("DB_PASSWORD", ""))   # not on the command line
    out = subprocess.run(["mysql", "-h", setting("DB_HOST", "localhost"), "-P", setting("DB_PORT", "3306"),
                          "-u", setting("DB_USERNAME", "root"), setting("DB_NAME", "vietmate"), "-N", "-B", "--raw",
                          "-e", SQL], env=env, capture_output=True, text=True, check=True).stdout
    return [json.loads(line) for line in out.splitlines() if line.strip()]


def text_of(r):
    """PlaceEmbeddingService.toEmbeddingText"""
    s = str(r["name"])
    for label, key in (("Loại", "place_type"), ("Tỉnh/thành", "province"), ("Địa chỉ", "address"), ("Mô tả", "description")):
        if r.get(key) not in (None, ""):
            s += f". {label}: {r[key]}"
    return s


def payload_of(r):
    p = {k: str(r[k]) for k in ("name", "address", "province", "place_type", "description", "google_place_id") if r.get(k)}
    p.update({k: float(r[k]) for k in ("ticket_price", "rating", "latitude", "longitude") if r.get(k) is not None})
    return p


class Qdrant:
    def __init__(self):
        self.url, self.key = setting("QDRANT_URL").rstrip("/"), setting("QDRANT_API_KEY")

    def call(self, method, path, body=None):
        req = urllib.request.Request(self.url + path, json.dumps(body).encode() if body is not None else None,
                                     {"Content-Type": "application/json", "api-key": self.key}, method=method)
        with urllib.request.urlopen(req, timeout=60) as r:
            return json.load(r)["result"]

    def existing_ids(self):
        ids, offset = set(), None
        while True:
            res = self.call("POST", f"/collections/{COLLECTION}/points/scroll",
                            {"limit": 1000, "offset": offset, "with_payload": False, "with_vector": False})
            ids.update(p["id"] for p in res["points"])
            offset = res.get("next_page_offset")
            if offset is None:
                return ids


def embed_documents(texts, tries=6):
    body = {"requests": [{"model": "models/gemini-embedding-001", "content": {"parts": [{"text": t}]},
                          "taskType": "RETRIEVAL_DOCUMENT", "outputDimensionality": 768} for t in texts]}
    for attempt in range(tries):
        try:
            res = post_json(f"{BASE}gemini-embedding-001:batchEmbedContents", body,
                            {"x-goog-api-key": setting("GEMINI_API_KEY")}, timeout=120)
            return [e["values"] for e in res["embeddings"]]
        except urllib.error.HTTPError as e:
            text = e.read().decode(errors="replace")
            if e.code == 429 and "PerDay" in text:
                raise SystemExit("daily embedding quota used up – run again tomorrow, finished points are kept")
            if e.code not in (429, 500, 503):
                raise SystemExit(f"Gemini {e.code}: {text[:300]}")
            print(f"  Gemini {e.code}, waiting 65s", flush=True)
            time.sleep(65)
    raise SystemExit("Gemini kept failing")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--per-minute", type=int, default=90)
    ap.add_argument("--sights-only", action="store_true")
    args = ap.parse_args()

    q = Qdrant()
    for field in ("province", "place_type", "google_place_id"):
        q.call("PUT", f"/collections/{COLLECTION}/index?wait=true", {"field_name": field, "field_schema": "keyword"})
    done = q.existing_ids()
    rows = [r for r in rows_from_mysql() if r["id"] not in done
            and not (args.sights_only and r["place_type"] == "RESTAURANT")]
    print(f"{len(done)} points already in Qdrant, {len(rows)} to index", flush=True)

    batch = min(args.per_minute, 100)
    for i in range(0, len(rows), batch):
        t = time.time()
        part = rows[i:i + batch]
        vectors = embed_documents([text_of(r) for r in part])
        q.call("PUT", f"/collections/{COLLECTION}/points?wait=true",
               {"points": [{"id": r["id"], "vector": v, "payload": payload_of(r)} for r, v in zip(part, vectors)]})
        print(f"  {i + len(part)}/{len(rows)}", flush=True)
        if i + batch < len(rows):
            time.sleep(max(0.0, 60 * len(part) / args.per_minute - (time.time() - t)))
    print("done")


if __name__ == "__main__":
    main()
