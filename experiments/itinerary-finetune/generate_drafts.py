"""Step 2: let a Gemini model (the "teacher") write a draft itinerary for each scenario, then check it.

Usage: python3 generate_drafts.py [--split train] [--limit 10] [--model gemini-flash-latest] [--rpm 8]
Needs GEMINI_API_KEY (environment or the project .env). Writes data/drafts/<split>/<id>.json and skips the
ones already there, so a run stopped by the daily free-tier quota can be resumed the next day.

A draft that breaks a rule is sent back once with the errors (repair round). Drafts are only proposals:
members review them (review.py) before they go into train_data.jsonl.
"""
import argparse, json, os, re, time, urllib.error, urllib.request

from common import HERE, SYSTEM_PROMPT, load_places, user_prompt, validate

API = "https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent"


def api_key():
    if os.environ.get("GEMINI_API_KEY"):
        return os.environ["GEMINI_API_KEY"].strip()
    env = os.path.join(HERE, "..", "..", ".env")
    for line in open(env, encoding="utf-8"):
        if line.startswith("GEMINI_API_KEY="):
            return line.split("=", 1)[1].strip()
    raise SystemExit("GEMINI_API_KEY is not set")


class Gemini:
    def __init__(self, model, rpm):
        self.url, self.key, self.gap, self.last = API.format(model=model), api_key(), 60.0 / rpm, 0.0

    def chat(self, messages, temperature=0.7, tries=6):
        body = {"systemInstruction": {"parts": [{"text": SYSTEM_PROMPT}]},
                "contents": [{"role": r, "parts": [{"text": t}]} for r, t in messages],
                "generationConfig": {"temperature": temperature, "responseMimeType": "application/json"}}
        data = json.dumps(body).encode()
        for attempt in range(tries):
            time.sleep(max(0.0, self.last + self.gap - time.time()))   # stay under the requests-per-minute quota
            self.last = time.time()
            req = urllib.request.Request(self.url, data, {"Content-Type": "application/json", "x-goog-api-key": self.key})
            try:
                with urllib.request.urlopen(req, timeout=180) as r:
                    res = json.load(r)
                parts = res["candidates"][0]["content"]["parts"]
                return "".join(p.get("text", "") for p in parts if not p.get("thought"))
            except urllib.error.HTTPError as e:
                text = e.read().decode(errors="replace")
                if e.code == 429 and "PerDay" in text:
                    raise SystemExit("daily quota used up, run again tomorrow (finished drafts are kept)")
                if e.code not in (429, 500, 503, 504):
                    raise SystemExit(f"Gemini {e.code}: {text[:300]}")
                m = re.search(r'"retryDelay":\s*"(\d+)', text)
                wait = int(m.group(1)) + 1 if m else 10 * 2 ** attempt
                print(f"  Gemini {e.code}, retry in {wait}s", flush=True)
                time.sleep(wait)
            except (OSError, KeyError) as e:   # URLError, socket timeout, empty answer
                print(f"  {e!r}, retry", flush=True)
                time.sleep(10 * 2 ** attempt)
        raise SystemExit("Gemini kept failing, try again later")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--split", default="train", choices=["train", "test"])
    ap.add_argument("--limit", type=int, default=0, help="stop after this many new drafts (0 = all)")
    ap.add_argument("--model", default="gemini-flash-latest")
    ap.add_argument("--rpm", type=float, default=8)
    args = ap.parse_args()

    by_id = {p["google_place_id"]: p for p in load_places()}
    out = os.path.join(HERE, "data", "drafts", args.split)
    os.makedirs(out, exist_ok=True)
    gemini = Gemini(args.model, args.rpm)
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
