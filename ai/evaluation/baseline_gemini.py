"""Baseline: Gemini + the same prompt + the JSON schema (structured output) on the 40 test scenarios.

Usage: python3 baseline_gemini.py [--model gemini-3.8-flash] [--no-schema] [--rpm 8]
Writes data/predictions_gemini.jsonl (resumable), the same format as the notebook's predictions, then:
  python3 evaluate.py data/predictions_gemini.jsonl data/predictions_finetuned.jsonl
One call per scenario and no repair round, so the numbers compare fairly with the fine-tuned model.
"""
import argparse, json, os, sys, time
_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
if _ROOT not in sys.path:
    sys.path.insert(0, _ROOT)

from common import HERE, load_places, user_prompt
from gemini import Gemini, GeminiError


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--model", default="gemini-3.8-flash")
    ap.add_argument("--no-schema", action="store_true", help="JSON mode only, the shape is described in the prompt")
    ap.add_argument("--rpm", type=float, default=8)
    args = ap.parse_args()

    by_id = {p["google_place_id"]: p for p in load_places()}
    out_path = os.path.join(HERE, "data", f"predictions_gemini{'_noschema' if args.no_schema else ''}.jsonl")
    done = set()
    if os.path.exists(out_path):
        done = {json.loads(l)["scenario_id"] for l in open(out_path, encoding="utf-8")}
    gemini = Gemini(args.model, args.rpm, use_schema=not args.no_schema)
    with open(out_path, "a", encoding="utf-8") as out:
        for line in open(os.path.join(HERE, "data", "scenarios_test.jsonl"), encoding="utf-8"):
            sc = json.loads(line)
            if sc["id"] in done:
                continue
            cands = [by_id[i] for i in sc["candidate_ids"]]
            t = time.time()
            try:
                text = gemini.chat([("user", user_prompt(sc, cands))], temperature=0.2)
            except GeminiError as e:
                raise SystemExit(f"{e} – finished predictions are kept in {out_path}")
            out.write(json.dumps({"scenario_id": sc["id"], "output": text, "seconds": round(time.time() - t, 1),
                                  "model": args.model}, ensure_ascii=False) + "\n")
            out.flush()
            print(f"#{sc['id']} {sc['province']} {sc['days']}d {time.time() - t:.1f}s", flush=True)
    print("->", out_path)


if __name__ == "__main__":
    main()
