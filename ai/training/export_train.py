"""Step 4: write train_data.jsonl (approved train drafts) and test_data.jsonl (test scenarios, no answer needed).

Usage: python3 export_train.py [--allow-unreviewed]
Each line is a chat sample {"messages": [system, user, assistant]} – the format of TRL SFTTrainer / Unsloth.
--allow-unreviewed also takes drafts that passed the validator but nobody looked at yet (only for a first
technical run of the notebook, never for the final model).
"""
import argparse
import json
import os
import re
import sys

_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
if _ROOT not in sys.path:
    sys.path.insert(0, _ROOT)

from common import (
    HERE,
    SYSTEM_PROMPT,
    load_places,
    user_prompt,
)


def compact_text(text, max_chars, max_words=None):
    """Trim verbose prose to one concise phrase so the v3 model learns compact, fast JSON outputs."""
    s = re.sub(r"\s+", " ", (text or "")).strip()
    if not s:
        return ""
    # Strip verbose price calculation boilerplate that belongs in backend code
    s = re.sub(r"\s*\(?Giá vé[^.)]*\)?\.?", "", s, flags=re.IGNORECASE).strip()
    s = re.sub(r"\s*\(ước tính\)\.?", "", s, flags=re.IGNORECASE).strip()
    # Keep first sentence/clause if long
    if len(s) > max_chars:
        first_sent = re.split(r"[.!?;]\s+", s, maxsplit=1)[0].strip()
        if 12 <= len(first_sent) <= max_chars:
            s = first_sent
    if max_words:
        words = s.split()
        if len(words) > max_words:
            s = " ".join(words[:max_words]).rstrip(",;:-")
    if len(s) > max_chars:
        s = s[:max_chars].rsplit(" ", 1)[0].rstrip(",;:-")
    return s


def strip_meals_and_hotels(itinerary, by_id):
    """v3 sights-only + compact JSON normalizer:
    - Keeps only distinct sightseeing stops (meals & lodging are inserted by backend code)
    - Compacts summary, theme, reason and clears notes to cut output tokens by ~45-55%
    """
    seen_sights = set()
    clean_days = []
    grand_total = 0
    for d in itinerary.get("days") or []:
        out_acts = []
        for a in d.get("activities") or []:
            pid = a.get("place_id")
            p = by_id.get(pid) or {}
            ptype = (p.get("place_type") or "").upper()
            pname_low = (a.get("place_name") or "").lower()
            if ptype in ("RESTAURANT", "FOOD", "HOTEL", "LODGING", "CAFE"):
                continue
            if any(w in pname_low for w in ("nhà hàng", "quán ăn", "khách sạn", "nhà nghỉ", "homestay", "resort", "tiệm cà phê")):
                continue
            key = pid or pname_low
            if key in seen_sights:
                continue
            seen_sights.add(key)
            cost = int(a.get("estimated_cost") or 0)
            grand_total += max(0, cost)
            act_copy = dict(a)
            act_copy["reason"] = compact_text(a.get("reason") or f"Tham quan {a.get('place_name', '')}", 65, max_words=11) or "Tham quan nổi bật"
            out_acts.append(act_copy)
        clean_days.append({
            "day": d.get("day"),
            "theme": compact_text(d.get("theme") or f"Ngày {d.get('day')}", 55),
            "activities": out_acts,
        })
    copied = dict(itinerary)
    copied["title"] = compact_text(itinerary.get("title") or "Lịch trình du lịch", 95)
    copied["summary"] = compact_text(itinerary.get("summary") or copied["title"], 110, max_words=20)
    copied["days"] = clean_days
    copied["total_estimated_cost"] = grand_total
    copied["notes"] = []
    return copied


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--allow-unreviewed", action="store_true")
    args = ap.parse_args()

    by_id = {p["google_place_id"]: p for p in load_places()}
    data = os.path.join(HERE, "data")
    counts = {}
    for split in ("train", "test"):
        n = 0
        with (
            open(os.path.join(data, f"{split}_data.jsonl"), "w", encoding="utf-8") as out,
            open(os.path.join(data, f"scenarios_{split}.jsonl"), encoding="utf-8") as sc_in,
        ):
            for line in sc_in:
                sc = json.loads(line)
                cands = [
                    by_id[i]
                    for i in sc["candidate_ids"]
                    if i in by_id
                    and by_id[i].get("place_type") not in ("RESTAURANT", "FOOD", "HOTEL", "LODGING", "CAFE")
                ]
                msgs = [{"role": "system", "content": SYSTEM_PROMPT},
                        {"role": "user", "content": user_prompt(sc, cands)}]
                if split == "train":
                    path = os.path.join(data, "drafts", "train", f"{sc['id']}.json")
                    if not os.path.exists(path):
                        continue
                    with open(path, encoding="utf-8-sig") as df:
                        d = json.load(df)
                    ok = d["review"]["status"] == "APPROVED" or (args.allow_unreviewed and d["review"]["status"] == "PENDING")
                    if not ok or d["errors"]:
                        continue
                    target_it = strip_meals_and_hotels(d["itinerary"], by_id)
                    if any(not dy.get("activities") for dy in target_it.get("days", [])):
                        continue
                    msgs.append({"role": "assistant",
                                 "content": json.dumps(target_it, ensure_ascii=False, separators=(",", ":"))})
                out.write(json.dumps({"scenario_id": sc["id"], "messages": msgs}, ensure_ascii=False) + "\n")
                n += 1
        counts[split] = n
    print(counts, "->", data)
    if counts["train"] < 150:
        print(f"warning: {counts['train']} train samples, the plan asks for 150-200")


if __name__ == "__main__":
    main()
