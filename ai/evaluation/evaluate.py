"""Step 6: score the model's answers on the test scenarios against the checklist of section 4 of the plan.

Usage: python3 evaluate.py data/predictions_finetuned.jsonl [data/predictions_base.jsonl ...]
A predictions file has one line per test scenario: {"scenario_id", "output", "seconds"} (the notebook writes it).
Compare the base model, the fine-tuned model and Gemini (teacher) on the same scenarios.
"""
import json, os, statistics, sys
from collections import Counter

_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
if _ROOT not in sys.path:
    sys.path.insert(0, _ROOT)

from common import HERE, load_places, validate


def score(path, scenarios, by_id):
    rows = [json.loads(l) for l in open(path, encoding="utf-8")]
    kinds, n_json, n_clean, n_invented, n_budget, secs = Counter(), 0, 0, 0, 0, []
    held_out = Counter()
    for r in rows:
        sc = scenarios[r["scenario_id"]]
        cands = [by_id[i] for i in sc["candidate_ids"]]
        it, errors = validate(r["output"], sc, cands)
        n_json += it is not None
        n_clean += not errors
        n_invented += any("invented" in e for e in errors)
        n_budget += any("over budget" in e for e in errors)
        secs.append(r.get("seconds", 0))
        for e in errors:
            kinds[e.split(": ", 1)[-1].split(" ")[0] if ": " in e else e.split(" ")[0]] += 1
        held_out[(sc["province"] in ("Hồ Chí Minh", "Gia Lai"), not errors)] += 1
    n = len(rows)
    return {"file": os.path.basename(path), "n": n,
            "valid_json": n_json / n, "no_error": n_clean / n, "invented_place": n_invented / n,
            "over_budget": n_budget / n, "median_s": statistics.median(secs) if secs else None,
            "p90_s": sorted(secs)[int(0.9 * (n - 1))] if secs else None,
            "top_errors": kinds.most_common(6)}


def main():
    by_id = {p["google_place_id"]: p for p in load_places()}
    scenarios = {s["id"]: s for s in map(json.loads, open(os.path.join(HERE, "data", "scenarios_test.jsonl"), encoding="utf-8"))}
    results = [score(p, scenarios, by_id) for p in sys.argv[1:]]
    print(f"{'file':34} {'n':>3} {'JSON':>6} {'0 lỗi':>6} {'bịa':>6} {'vượt NS':>7} {'median s':>8} {'p90 s':>6}")
    for r in results:
        print(f"{r['file']:34} {r['n']:>3} {r['valid_json']:>6.0%} {r['no_error']:>6.0%} {r['invented_place']:>6.0%}"
              f" {r['over_budget']:>7.0%} {r['median_s'] or 0:>8.1f} {r['p90_s'] or 0:>6.1f}")
        print(f"   top errors: {r['top_errors']}")
    json.dump(results, open(os.path.join(HERE, "data", "eval_results.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)


if __name__ == "__main__":
    main()
