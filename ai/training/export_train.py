"""Step 4: write train_data.jsonl (approved train drafts) and test_data.jsonl (test scenarios, no answer needed).

Usage: python3 export_train.py [--allow-unreviewed]
Each line is a chat sample {"messages": [system, user, assistant]} – the format of TRL SFTTrainer / Unsloth.
--allow-unreviewed also takes drafts that passed the validator but nobody looked at yet (only for a first
technical run of the notebook, never for the final model).
"""
import argparse, json, os, sys
_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
if _ROOT not in sys.path:
    sys.path.insert(0, _ROOT)

from common import HERE, SYSTEM_PROMPT, load_places, user_prompt


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--allow-unreviewed", action="store_true")
    args = ap.parse_args()

    by_id = {p["google_place_id"]: p for p in load_places()}
    data = os.path.join(HERE, "data")
    counts = {}
    for split in ("train", "test"):
        n = 0
        with open(os.path.join(data, f"{split}_data.jsonl"), "w", encoding="utf-8") as out:
            for line in open(os.path.join(data, f"scenarios_{split}.jsonl"), encoding="utf-8"):
                sc = json.loads(line)
                cands = [by_id[i] for i in sc["candidate_ids"]]
                msgs = [{"role": "system", "content": SYSTEM_PROMPT},
                        {"role": "user", "content": user_prompt(sc, cands)}]
                if split == "train":
                    path = os.path.join(data, "drafts", "train", f"{sc['id']}.json")
                    if not os.path.exists(path):
                        continue
                    d = json.load(open(path, encoding="utf-8-sig"))
                    ok = d["review"]["status"] == "APPROVED" or (args.allow_unreviewed and d["review"]["status"] == "PENDING")
                    if not ok or d["errors"]:
                        continue
                    msgs.append({"role": "assistant",
                                 "content": json.dumps(d["itinerary"], ensure_ascii=False, separators=(",", ":"))})
                out.write(json.dumps({"scenario_id": sc["id"], "messages": msgs}, ensure_ascii=False) + "\n")
                n += 1
        counts[split] = n
    print(counts, "->", data)
    if counts["train"] < 150:
        print(f"warning: {counts['train']} train samples, the plan asks for 150-200")


if __name__ == "__main__":
    main()
