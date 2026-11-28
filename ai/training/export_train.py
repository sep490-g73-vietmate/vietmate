"""Step 4: write train_data.jsonl (approved train drafts) and test_data.jsonl (test scenarios, no answer needed).

Usage: python3 export_train.py [--allow-unreviewed]
Each line is a chat sample {"messages": [system, user, assistant]} – the format of TRL SFTTrainer / Unsloth.
--allow-unreviewed also takes drafts that passed the validator but nobody looked at yet (only for a first
technical run of the notebook, never for the final model).
"""
import argparse
import json
import os
import sys

_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
if _ROOT not in sys.path:
    sys.path.insert(0, _ROOT)

from common import HERE, SYSTEM_PROMPT, load_places, user_prompt

SIGHTS_ONLY_SYSTEM_PROMPT = (
    "Bạn là trợ lý lập lịch trình du lịch của VietMate. Chỉ dùng các địa điểm tham quan trong danh sách ứng viên, "
    "ghi đúng place_id và place_name của địa điểm đó (các thẻ bữa ăn và khách sạn nghỉ đêm sẽ do hệ thống tự thêm sau). "
    "Chia mỗi ngày thành buổi MORNING, AFTERNOON, EVENING; không xếp một địa điểm tham quan hai lần trong chuyến. "
    "Đặt thời lượng hợp lý theo loại điểm (chùa/đền ~45–60 phút, bảo tàng/di tích ~60–90 phút, biển/thiên nhiên ~90–120 phút, "
    "khu vui chơi cáp treo lớn gần trọn ngày) và tôn trọng giờ mở cửa nếu có. Mỗi ngày gom các điểm cùng khu vực (area). "
    "estimated_cost là tiền vé tham quan bằng VND cho cả nhóm (lấy ticket_price_vnd nhân số người; miễn phí ghi 0). "
    "Chỉ trả về một đối tượng JSON đúng cấu trúc: {\"title\", \"summary\", \"days\": [{\"day\", \"theme\", "
    "\"activities\": [{\"session\", \"start_time\", \"end_time\", \"place_id\", \"place_name\", \"estimated_cost\", "
    "\"reason\"}]}], \"total_estimated_cost\", \"notes\"}. Không viết gì ngoài JSON."
)


def strip_meals_and_hotels(itinerary, by_id):
    """Task A6: keep only distinct sightseeing stops in assistant outputs (meals & lodging are added by backend code)."""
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
            out_acts.append(a)
        clean_days.append({"day": d.get("day"), "theme": d.get("theme"), "activities": out_acts})
    copied = dict(itinerary)
    copied["days"] = clean_days
    copied["total_estimated_cost"] = grand_total
    return copied


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--allow-unreviewed", action="store_true")
    ap.add_argument("--sights-only", action="store_true",
                    help="Export Task A6 sights-only format (strip restaurants/hotels/cafes & deduplicate sights)")
    args = ap.parse_args()

    by_id = {p["google_place_id"]: p for p in load_places()}
    data = os.path.join(HERE, "data")
    sys_prompt = SIGHTS_ONLY_SYSTEM_PROMPT if args.sights_only else SYSTEM_PROMPT
    suffix = "_sights_only" if args.sights_only else ""
    counts = {}
    for split in ("train", "test"):
        n = 0
        with (
            open(os.path.join(data, f"{split}_data{suffix}.jsonl"), "w", encoding="utf-8") as out,
            open(os.path.join(data, f"scenarios_{split}.jsonl"), encoding="utf-8") as sc_in,
        ):
            for line in sc_in:
                sc = json.loads(line)
                cands = [by_id[i] for i in sc["candidate_ids"] if i in by_id]
                if args.sights_only:
                    cands = [c for c in cands if c.get("place_type") not in ("RESTAURANT", "HOTEL", "CAFE")]
                msgs = [{"role": "system", "content": sys_prompt},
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
                    target_it = strip_meals_and_hotels(d["itinerary"], by_id) if args.sights_only else d["itinerary"]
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
