"""Fill the Qdrant collection vietmate_places from the local MySQL places table, slowly enough for the Gemini
free tier (100 embeddings per minute). Same structured document metadata as PlaceEmbeddingService.indexAllPlaces:
- Keeps missing fields absent (never fabricates coordinates, hours, prices, or explicit suitability flags).
- Infers suitability attributes from place_type/name/description and marks them explicitly with
  attribute_source = 'INFERRED' under inferred_attributes (Requirement 2.1).

Usage: python3 index_places.py [--per-minute 90] [--sights-only]
"""
import argparse, json, os, re, subprocess, sys, time, urllib.error, urllib.request
_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
if _ROOT not in sys.path:
    sys.path.insert(0, _ROOT)

from gemini import BASE, post_json, setting

COLLECTION = "vietmate_places"
SQL = ("SELECT JSON_OBJECT('id', id, 'google_place_id', google_place_id, 'name', name, 'address', address, "
       "'province', province, 'place_type', place_type, 'description', description, 'opening_hours', opening_hours, "
       "'ticket_price', ticket_price, 'rating', rating, 'latitude', latitude, 'longitude', longitude) "
       "FROM places WHERE source = 'PLACE_DB' ORDER BY place_type = 'RESTAURANT', id")

DURATION_BY_TYPE = {
    "RESTAURANT": 60, "FOOD": 60, "CAFE": 50, "MUSEUM": 90, "HISTORIC_SITE": 90,
    "BEACH": 120, "NATURE": 120, "TOURIST_AREA": 120, "RELIGIOUS_SITE": 60,
    "MARKET": 60, "PARK": 75, "CULTURE": 75, "ATTRACTION": 75, "HOTEL": 60
}


def rows_from_mysql():
    env = dict(os.environ, MYSQL_PWD=setting("DB_PASSWORD", ""))
    out = subprocess.run(["mysql", "-h", setting("DB_HOST", "localhost"), "-P", setting("DB_PORT", "3306"),
                          "-u", setting("DB_USERNAME", "root"), setting("DB_NAME", "vietmate"), "-N", "-B", "--raw",
                          "-e", SQL], env=env, capture_output=True, text=True, check=True).stdout
    return [json.loads(line) for line in out.splitlines() if line.strip()]


def extract_city_district(address, province):
    if not address or "," not in address:
        return None
    parts = [s.strip() for s in address.split(",") if s.strip()]
    prov_low = (province or "").strip().lower()
    for seg in reversed(parts):
        low = seg.lower()
        if low in ("việt nam", "viet nam", "vietnam") or re.fullmatch(r"\d{5,6}", low):
            continue
        if prov_low and (low == prov_low or low.endswith(" " + prov_low)):
            continue
        return seg
    return None


def infer_price_tier(ticket_price, place_type):
    if ticket_price is None:
        return None
    vnd = float(ticket_price)
    if vnd <= 0:
        return None if (place_type or "").upper() in ("RESTAURANT", "HOTEL") else "FREE"
    if vnd <= 100_000:
        return "SAVING"
    if vnd <= 450_000:
        return "MEDIUM"
    return "LUXURY"


def infer_attributes(r):
    pt = (r.get("place_type") or "").upper()
    name_low = (r.get("name") or "").lower()
    full_low = f"{name_low} {(r.get('description') or '').lower()}"
    attrs = []

    steep = bool(re.search(r"\b(đỉnh|núi|đèo|hang|động|thác|leo núi|bậc thang|ngũ hành sơn|hang múa|fansipan|langbiang|mã pì lèng)\b", name_low))
    cable = bool(re.search(r"\b(cáp treo|bà nà|ba na|sun world|fansipan|hòn thơm|vinwonders|yên tử)\b", full_low))
    extreme = bool(re.search(r"\b(hang|động|đèo|thác|leo núi|ngũ hành sơn|hang múa|mã pì lèng)\b", name_low)) and not cable

    if steep:
        attrs.append("steep_or_stairs")
    if extreme:
        attrs.append("extreme_climb")
    if cable:
        attrs.append("cable_car")
    if (not steep or cable) and pt in ("MUSEUM", "PARK", "CAFE", "CULTURE", "RESTAURANT", "HOTEL"):
        attrs.append("wheelchair_accessible")
    if not extreme and pt in ("MUSEUM", "RELIGIOUS_SITE", "HISTORIC_SITE", "CULTURE", "PARK", "CAFE", "RESTAURANT"):
        attrs.append("suitable_elderly")
    if not extreme and (pt in ("PARK", "BEACH", "MUSEUM", "TOURIST_AREA") or "công viên" in full_low or "vui chơi" in full_low):
        attrs.append("suitable_kids")
    if "chay" in full_low or pt == "RELIGIOUS_SITE":
        attrs.append("vegetarian_friendly")
    if "halal" in full_low or "ấn độ" in full_low:
        attrs.append("halal_friendly")
    if re.search(r"\b(hải sản|quán ốc|ghẹ|tôm hùm)\b", name_low):
        attrs.append("seafood_heavy")
    if pt in ("MUSEUM", "CAFE", "RESTAURANT", "HOTEL") or re.search(r"\b(bảo tàng|dinh|nhà hát|chợ|trung tâm thương mại)\b", name_low):
        attrs.append("indoor")
    return attrs


def text_of(r):
    """PlaceEmbeddingService.toEmbeddingText"""
    s = str(r["name"])
    for label, key in (("Loại", "place_type"), ("Tỉnh/thành", "province"), ("Địa chỉ", "address"), ("Mô tả", "description")):
        if r.get(key) not in (None, ""):
            s += f". {label}: {r[key]}"
    return s


def payload_of(r):
    p = {k: str(r[k]) for k in ("name", "address", "province", "place_type", "description", "google_place_id", "opening_hours") if r.get(k)}
    if "opening_hours" in p:
        p["open_hours"] = p.pop("opening_hours")
    city_dist = extract_city_district(r.get("address"), r.get("province"))
    if city_dist:
        p["city_district"] = city_dist
    p.update({k: float(r[k]) for k in ("ticket_price", "rating", "latitude", "longitude") if r.get(k) is not None})
    tier = infer_price_tier(r.get("ticket_price"), r.get("place_type"))
    if tier:
        p["price_tier"] = tier
    dur = DURATION_BY_TYPE.get((r.get("place_type") or "").upper())
    if dur:
        p["inferred_duration_minutes"] = dur
    inferred = infer_attributes(r)
    if inferred:
        p["inferred_attributes"] = inferred
        p["attribute_source"] = "INFERRED"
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
    for field in ("province", "city_district", "place_type", "google_place_id", "price_tier", "inferred_attributes"):
        q.call("PUT", f"/collections/{COLLECTION}/index?wait=true", {"field_name": field, "field_schema": "keyword"})
    for float_field in ("latitude", "longitude", "ticket_price"):
        q.call("PUT", f"/collections/{COLLECTION}/index?wait=true", {"field_name": float_field, "field_schema": "float"})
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
