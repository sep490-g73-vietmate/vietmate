"""Step 2: let a Gemini model (the "teacher") write a draft itinerary for each scenario, then check it.

Usage: python3 generate_drafts.py [--split train] [--limit 10] [--model gemini-3.8-flash] [--rpm 8]
Needs GEMINI_API_KEY (environment or the project .env). Writes data/drafts/<split>/<id>.json and skips the
ones already there, so a run stopped by the daily free-tier quota can be resumed the next day.

A draft that breaks a rule is sent back once with the errors (repair round). Drafts are only proposals:
members review them (review.py) before they go into train_data.jsonl.
"""
import argparse, json, os, time

from common import HERE, load_places, user_prompt, validate
from gemini import Gemini, GeminiError


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--split", default="train", choices=["train", "test"])
    ap.add_argument("--limit", type=int, default=0, help="stop after this many new drafts (0 = all)")
    ap.add_argument("--model", default="gemini-3.8-flash")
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
    for line in open(os.path.join(HERE, "data", f"scenarios_{args.split}.jsonl"), encoding="utf-8"):
        sc = json.loads(line)
        path = os.path.join(out, f"{sc['id']}.json")
        if os.path.exists(path):
            continue
        cands = [by_id[i] for i in sc["candidate_ids"]]
        prompt = user_prompt(sc, cands)
        t = time.time()
        first = gemini.chat([("user", prompt)])
        itinerary, errors = validate(first, sc, cands)
        rounds = [{"output": first, "errors": errors}]
        if errors:
            fix = ("Lịch trình trên có lỗi sau, hãy sửa và trả lại toàn bộ JSON:\n- " + "\n- ".join(errors[:15]))
            second = gemini.chat([("user", prompt), ("model", first), ("user", fix)], temperature=0.3)
            itinerary, errors = validate(second, sc, cands)
            rounds.append({"output": second, "errors": errors})
        draft = {"scenario_id": sc["id"], "model": args.model, "seconds": round(time.time() - t, 1),
                 "itinerary": itinerary, "errors": errors, "rounds": len(rounds),
                 "review": {"status": "PENDING", "reviewer": None, "comment": None}}
        json.dump(draft, open(path, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
        done += 1
        print(f"#{sc['id']} {sc['province']} {sc['days']}d: {'OK' if not errors else f'{len(errors)} errors'}"
              f" after {len(rounds)} round(s), {draft['seconds']}s", flush=True)
        if args.limit and done >= args.limit:
            break
    print(f"{done} new drafts in {out}")


if __name__ == "__main__":
    main()
