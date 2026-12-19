"""Step 2: let a Gemini model (the "teacher") write a draft itinerary for each scenario, then check it.

Usage: python3 generate_drafts.py [--split train] [--limit 10] [--model gemini-2.5-flash] [--rpm 8]
Needs GEMINI_API_KEY (environment or the project .env). Writes data/drafts/<split>/<id>.json and skips the
ones already there, so a run stopped by the daily free-tier quota can be resumed the next day.

A draft that breaks a rule is sent back once with the errors (repair round). Drafts are only proposals:
members review them (review.py) before they go into train_data.jsonl.
"""
import argparse
import json
import os
import sys
import time

_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
if _ROOT not in sys.path:
    sys.path.insert(0, _ROOT)

from common import HERE, load_places, user_prompt, validate
from gemini import Gemini, GeminiError


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--split", default="train", choices=["train", "test"])
    ap.add_argument("--limit", type=int, default=0, help="stop after this many new drafts (0 = all)")
    ap.add_argument("--min-id", type=int, default=0, help="skip scenarios with id < min-id")
    ap.add_argument("--ids", default="", help="comma-separated scenario IDs to generate (optional)")
    ap.add_argument("--provinces", default="", help="comma-separated province names to include (optional)")
    ap.add_argument("--model", default="google/gemini-2.5-flash-lite")
    ap.add_argument("--no-schema", action="store_true", help="plain JSON mode (faster, avoids schema timeout)")
    ap.add_argument("--rpm", type=float, default=8)
    ap.add_argument("--timeout", type=int, default=60, help="timeout per request in seconds")
    args = ap.parse_args()

    by_id = {p["google_place_id"]: p for p in load_places()}
    out = os.path.join(HERE, "data", "drafts", args.split)
    os.makedirs(out, exist_ok=True)
    gemini = Gemini(args.model, args.rpm, use_schema=not args.no_schema, timeout=args.timeout)
    try:
        run(args, gemini, by_id, out)
    except GeminiError as e:
        raise SystemExit(f"{e} (finished drafts are kept, run again later)")


def run(args, gemini, by_id, out):
    done = 0
    with open(os.path.join(HERE, "data", f"scenarios_{args.split}.jsonl"), encoding="utf-8") as sf:
        lines = list(sf)
    total_target = args.limit if args.limit else len(lines)
    provider = f"OpenRouter ({gemini.or_model})" if getattr(gemini, "or_key", None) else f"Gemini ({args.model})"
    print(f"Starting draft generation via {provider}, target={total_target} new drafts...", flush=True)
    want_ids = {int(x.strip()) for x in args.ids.split(",") if x.strip()} if args.ids else None
    want_provs = {x.strip().lower() for x in args.provinces.split(",") if x.strip()} if args.provinces else None
    for line in lines:
        sc = json.loads(line)
        if args.min_id and sc["id"] < args.min_id:
            continue
        if want_ids is not None and sc["id"] not in want_ids:
            continue
        if want_provs is not None and (sc.get("province") or "").lower() not in want_provs:
            continue
        path = os.path.join(out, f"{sc['id']}.json")
        if os.path.exists(path):
            continue
        cands = [
            by_id[i]
            for i in sc["candidate_ids"]
            if i in by_id
            and by_id[i].get("place_type") not in ("RESTAURANT", "FOOD", "HOTEL", "LODGING", "CAFE")
        ]
        prompt = user_prompt(sc, cands)
        t = time.time()
        print(f"[{done + 1}/{total_target}] Generating #{sc['id']} ({sc['province']}, {sc['days']}d)...", end=" ", flush=True)
        first = gemini.chat([("user", prompt)])
        itinerary, errors = validate(first, sc, cands)
        rounds = [{"output": first, "errors": errors}]
        if errors:
            print(f"repairing ({len(errors)} err)...", end=" ", flush=True)
            fix = ("Lịch trình trên có lỗi sau, hãy sửa và trả lại toàn bộ JSON:\n- " + "\n- ".join(errors[:15]))
            second = gemini.chat([("user", prompt), ("model", first), ("user", fix)], temperature=0.3)
            itinerary, errors = validate(second, sc, cands)
            rounds.append({"output": second, "errors": errors})
        status = "APPROVED" if not errors else "PENDING"
        draft = {"scenario_id": sc["id"], "model": getattr(gemini, "or_model", None) or args.model, "seconds": round(time.time() - t, 1),
                 "itinerary": itinerary, "errors": errors, "rounds": len(rounds),
                 "review": {"status": status, "reviewer": "auto" if not errors else None, "comment": None}}
        with open(path, "w", encoding="utf-8") as out_f:
            json.dump(draft, out_f, ensure_ascii=False, indent=1)
        done += 1
        print(f"{'OK' if not errors else f'{len(errors)} errors'}"
              f" after {len(rounds)} round(s), {draft['seconds']}s", flush=True)
        if args.limit and done >= args.limit:
            break
    print(f"{done} new drafts in {out}")


if __name__ == "__main__":
    main()
