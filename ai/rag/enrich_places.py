"""Look up every place of places_import.json on Google Places API (New): coordinates, opening hours, rating,
business status, and price level / price range (restaurants). Google has no admission-ticket price – those come
from ticket_prices.csv (apply_place_data.py).

Usage: python3 enrich_places.py [--limit 200] [--sights-only] [--province "Huế"]
Needs GOOGLE_MAPS_API_KEY (environment or the project .env) with "Places API (New)" enabled and billing on.
Cost: one Text Search (Enterprise fields) per place – check https://developers.google.com/maps/billing-and-pricing
before running everything; --sights-only (~1,100 calls) first is the cheap start.

Results are cached in data/places_enrichment.json (resumable, nothing is written to the database here).
"""
import argparse, difflib, json, os, re, sys, time, unicodedata, urllib.error
_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
if _ROOT not in sys.path:
    sys.path.insert(0, _ROOT)

from common import HERE, load_places
from gemini import post_json, setting

URL = "https://places.googleapis.com/v1/places:searchText"
FIELDS = ",".join("places." + f for f in (
    "id", "displayName", "formattedAddress", "location", "regularOpeningHours", "businessStatus",
    "rating", "userRatingCount", "priceLevel", "priceRange", "types"))
CACHE = os.path.join(HERE, "data", "places_enrichment.json")
GENERIC = re.compile(r"\b(khu du lich|diem du lich|nha hang|quan an|quan|chua|den|bao tang|cong vien|di tich)\b")


def norm(text):
    text = unicodedata.normalize("NFD", (text or "").lower().replace("đ", "d"))
    text = "".join(c for c in text if unicodedata.category(c) != "Mn")
    return re.sub(r"\s+", " ", re.sub(r"[^a-z0-9 ]", " ", text)).strip()


def name_score(ours, theirs):
    """1.0 = same name; containment counts as a match ("Chùa Thiên Mụ" vs "Chùa Thiên Mụ Huế")."""
    a, b = norm(ours), norm(theirs)
    if not a or not b:
        return 0.0
    if a in b or b in a:
        return 0.95
    core_a, core_b = GENERIC.sub("", a).strip(), GENERIC.sub("", b).strip()
    return max(difflib.SequenceMatcher(None, a, b).ratio(), difflib.SequenceMatcher(None, core_a, core_b).ratio())


def lookup(p, key):
    body = {"textQuery": f"{p['name']}, {p.get('address') or ''}, {p['province']}", "languageCode": "vi",
            "regionCode": "VN", "pageSize": 3}
    for attempt in range(5):
        try:
            return post_json(URL, body, {"X-Goog-Api-Key": key, "X-Goog-FieldMask": FIELDS}, timeout=30).get("places", [])
        except urllib.error.HTTPError as e:
            text = e.read().decode(errors="replace")
            if e.code in (429, 500, 503):
                time.sleep(5 * 2 ** attempt)
                continue
            raise SystemExit(f"Places API {e.code}: {text[:300]}")
        except OSError:
            time.sleep(5 * 2 ** attempt)
    raise SystemExit("Places API kept failing")


def summarise(p, hits):
    best, score = None, 0.0
    for h in hits:
        s = name_score(p["name"], h.get("displayName", {}).get("text"))
        if s > score:
            best, score = h, s
    if best is None:
        return {"matched": False, "score": 0.0}
    rng = best.get("priceRange") or {}
    price = lambda k: int((rng.get(k) or {}).get("units", 0)) or None
    return {
        "matched": score >= 0.75, "score": round(score, 2),
        "maps_place_id": best["id"], "maps_name": best.get("displayName", {}).get("text"),
        "maps_address": best.get("formattedAddress"),
        "latitude": best.get("location", {}).get("latitude"), "longitude": best.get("location", {}).get("longitude"),
        "opening_hours": best.get("regularOpeningHours"), "business_status": best.get("businessStatus"),
        "rating": best.get("rating"), "rating_count": best.get("userRatingCount"),
        "price_level": best.get("priceLevel"), "price_range": [price("startPrice"), price("endPrice")] if rng else None,
        "types": best.get("types"),
    }


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--limit", type=int, default=0, help="stop after this many API calls (0 = all)")
    ap.add_argument("--sights-only", action="store_true")
    ap.add_argument("--province")
    ap.add_argument("--per-second", type=float, default=5)
    args = ap.parse_args()

    key = setting("GOOGLE_MAPS_API_KEY")
    if not key:
        raise SystemExit("GOOGLE_MAPS_API_KEY is not set (add it to the project .env)")
    cache = json.load(open(CACHE, encoding="utf-8")) if os.path.exists(CACHE) else {}
    todo = [p for p in load_places() if p["google_place_id"] not in cache
            and not (args.sights_only and p["place_type"] == "RESTAURANT")
            and not (args.province and p["province"] != args.province)]
    todo.sort(key=lambda p: p["place_type"] == "RESTAURANT")   # sights first
    if args.limit:
        todo = todo[:args.limit]
    print(f"{len(cache)} cached, {len(todo)} to look up", flush=True)
    matched = 0
    for i, p in enumerate(todo, 1):
        cache[p["google_place_id"]] = r = summarise(p, lookup(p, key))
        matched += r["matched"]
        if i % 25 == 0 or i == len(todo):
            json.dump(cache, open(CACHE, "w", encoding="utf-8"), ensure_ascii=False, indent=0)
            print(f"  {i}/{len(todo)} looked up, {matched} matched", flush=True)
        time.sleep(1 / args.per_second)
    print(f"-> {CACHE}. Check the rows with a low score, then run apply_place_data.py")


if __name__ == "__main__":
    main()
