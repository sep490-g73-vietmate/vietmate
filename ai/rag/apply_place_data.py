"""Merge the Google Places results (enrich_places.py) and the ticket prices the team checked (ticket_prices.csv)
into database/places/places_import.json, and write the SQL that updates the places table.

Usage:
  python3 apply_place_data.py --template      # (once) ticket_prices.csv with every sight, prices empty
  python3 apply_place_data.py                 # merge -> places_import.json + data/place_updates.sql

ticket_prices.csv: fill ticket_price_vnd (adult, per person; 0 = free) only from an official source (the site's
own page, the provincial tourism department...) and write source_url and checked_on. Leave unknown prices empty:
the AI then marks the cost as an estimate instead of inventing a price.
Only Google matches with score >= --min-score are used; check data/places_enrichment.json for doubtful ones.
"""
import argparse, csv, json, os, sys
_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
if _ROOT not in sys.path:
    sys.path.insert(0, _ROOT)

from common import HERE, PLACES_JSON

RAG_DIR = os.path.dirname(os.path.abspath(__file__))
CACHE = os.path.join(HERE, "data", "places_enrichment.json")
TICKETS = os.path.join(RAG_DIR, "ticket_prices.csv")
SQL_OUT = os.path.join(HERE, "data", "place_updates.sql")
COLUMNS = ["google_place_id", "name", "province", "place_type", "ticket_price_vnd", "source_url", "checked_on", "note"]


def simple_hours(oh):
    """Opening window for a normal day from Places periods: earliest open – latest close ("HH:MM")."""
    periods = (oh or {}).get("periods") or []
    if not periods:
        return None
    if len(periods) == 1 and "close" not in periods[0]:
        return "00:00", "23:59"   # open 24 hours
    opens, closes = [], []
    for p in periods:
        o, c = p.get("open", {}), p.get("close")
        if not c:
            continue
        opens.append(o.get("hour", 0) * 60 + o.get("minute", 0))
        end = c.get("hour", 0) * 60 + c.get("minute", 0)
        closes.append(end if c.get("day") == o.get("day") and end > opens[-1] else 23 * 60 + 59)
    if not opens:
        return None
    hm = lambda m: f"{m // 60:02d}:{m % 60:02d}"
    return hm(min(opens)), hm(max(closes))


def sql(v):
    if v is None:
        return "NULL"
    if isinstance(v, (int, float)):
        return str(v)
    return "'" + str(v).replace("\\", "\\\\").replace("'", "''") + "'"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--template", action="store_true")
    ap.add_argument("--min-score", type=float, default=0.75)
    args = ap.parse_args()
    places = json.load(open(PLACES_JSON, encoding="utf-8"))

    if args.template:
        if os.path.exists(TICKETS):
            raise SystemExit(f"{TICKETS} exists – not overwritten")
        with open(TICKETS, "w", encoding="utf-8", newline="") as f:
            w = csv.writer(f)
            w.writerow(COLUMNS)
            for p in sorted(places, key=lambda p: (p["province"] or "", p["name"])):
                if p["place_type"] != "RESTAURANT":
                    w.writerow([p["google_place_id"], p["name"], p["province"], p["place_type"], "", "", "", ""])
        print(f"-> {TICKETS}")
        return

    cache = json.load(open(CACHE, encoding="utf-8")) if os.path.exists(CACHE) else {}
    tickets = {}
    if os.path.exists(TICKETS):
        for row in csv.DictReader(open(TICKETS, encoding="utf-8")):
            if row["ticket_price_vnd"].strip():
                if not row["source_url"].strip():
                    raise SystemExit(f"{row['google_place_id']}: a ticket price needs source_url")
                tickets[row["google_place_id"]] = row
    n_maps = n_ticket = 0
    updates = []
    for p in places:
        g = cache.get(p["google_place_id"])
        sets = {}
        if g and g.get("matched") and g["score"] >= args.min_score:
            n_maps += 1
            p.update({"latitude": g["latitude"], "longitude": g["longitude"], "rating": g["rating"],
                      "business_status": g["business_status"], "price_level": g["price_level"],
                      "price_range": g["price_range"], "maps_place_id": g["maps_place_id"]})
            hours = simple_hours(g["opening_hours"])
            if hours and not p.get("open_time"):
                p["open_time"], p["close_time"] = hours
            lat, lng = (round(g[k], 7) if g[k] is not None else None for k in ("latitude", "longitude"))   # DECIMAL(10,7)
            sets.update({"latitude": lat, "longitude": lng, "rating": g["rating"],
                         "business_status": g["business_status"],
                         "opening_hours": json.dumps(g["opening_hours"], ensure_ascii=False) if g["opening_hours"] else None})
        t = tickets.get(p["google_place_id"])
        if t:
            n_ticket += 1
            p["ticket_price"] = int(t["ticket_price_vnd"])
            p["ticket_source"] = {"url": t["source_url"], "checked_on": t["checked_on"]}
            sets["ticket_price"] = p["ticket_price"]
        sets = {k: v for k, v in sets.items() if v is not None}
        if sets:
            updates.append(f"UPDATE places SET {', '.join(f'{k} = {sql(v)}' for k, v in sets.items())}"
                           f" WHERE google_place_id = {sql(p['google_place_id'])};")
    json.dump(places, open(PLACES_JSON, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    with open(SQL_OUT, "w", encoding="utf-8") as f:
        f.write("-- Generated by experiments/itinerary-finetune/apply_place_data.py (Google Places + ticket_prices.csv)\n")
        f.write("START TRANSACTION;\n" + "\n".join(updates) + "\nCOMMIT;\n")
    print(f"{n_maps} places with Google data, {n_ticket} with a checked ticket price")
    print(f"-> {PLACES_JSON}\n-> {SQL_OUT} (run it on the database, or append it to database/seed.sql for the team)")


if __name__ == "__main__":
    main()
