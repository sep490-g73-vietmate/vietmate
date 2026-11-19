"""Step 1: build the travel requests (scenarios) and their 20 candidate places.

Usage: python3 make_scenarios.py [--train 500] [--test 60] [--seed 7]
Writes data/scenarios_train.jsonl and data/scenarios_test.jsonl. The test set also has two provinces that never
appear in training, to see whether the model generalises instead of remembering places.
Provinces are used in turn, so each one gets (nearly) the same number of training scenarios. Provinces with few
sights get shorter trips, because 20 candidates cannot fill a long trip without repeating or inventing.
Candidates are clustered by area (common.retrieve), so a good itinerary without long drives exists.
"""
import argparse, json, os, random, sys
from collections import Counter

_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
if _ROOT not in sys.path:
    sys.path.insert(0, _ROOT)

from common import HERE, load_places, retrieve

GROUPS = [
    ("SOLO", "một người", 1, 0),
    ("COUPLE", "cặp đôi", 2, 0),
    ("FRIENDS", "nhóm 4 người bạn", 4, 0),
    ("FAMILY", "gia đình 2 người lớn và 2 trẻ nhỏ", 2, 2),
    ("ELDERLY", "đưa bố mẹ lớn tuổi đi cùng", 3, 0),
]
INTERESTS = ["thiên nhiên", "biển", "lịch sử", "văn hóa", "chùa chiền, tâm linh", "ẩm thực địa phương",
             "chụp ảnh", "bảo tàng", "leo núi, trekking", "vui chơi cho trẻ em", "làng nghề", "yên tĩnh, nghỉ dưỡng"]
PACES = [("RELAXED", "đi thong thả, không muốn quá mệt"), ("NORMAL", "lịch vừa phải"),
         ("PACKED", "muốn đi được càng nhiều nơi càng tốt")]
# VND per person per day for sights + food
BUDGETS = [("thấp", 300_000), ("vừa", 700_000), ("cao", 1_500_000)]
TEMPLATES = [
    "Mình {group}, đi {province} {days} ngày, thích {interests}, ngân sách {budget_word}, {pace}.",
    "Lên lịch giúp {days} ngày ở {province} cho {group}. Sở thích: {interests}. {pace_cap}. Ngân sách khoảng {budget_m}.",
    "{group_cap} muốn khám phá {province} trong {days} ngày, ưu tiên {interests}, tổng chi tiêu tầm {budget_m}.",
    "Đi {province} {days} ngày {days_m1} đêm, {group}, {pace}. Thích {interests}.",
]


def money(v):
    return f"{v / 1_000_000:.1f}".rstrip("0").rstrip(".").replace(".", ",") + " triệu"


def max_days(n_sights):
    """Longest trip a province can support with ~14 sight candidates per request."""
    return 2 if n_sights < 30 else 3 if n_sights < 60 else 5


def scenario(rnd, sid, province, places, n_sights):
    gid, group, adults, kids = rnd.choice(GROUPS)
    days = min(rnd.choice([1, 2, 2, 3, 3, 3, 4, 5]), max_days(n_sights))
    interests = rnd.sample(INTERESTS, rnd.choice([1, 2, 3]))
    if gid != "FAMILY" and "vui chơi cho trẻ em" in interests:
        interests.remove("vui chơi cho trẻ em")
        interests = interests or ["thiên nhiên"]
    pace, pace_text = rnd.choice(PACES)
    budget_word, per_day = rnd.choice(BUDGETS)
    budget = int(per_day * (adults + kids * 0.5) * days / 100_000) * 100_000
    request = rnd.choice(TEMPLATES).format(
        group=group, group_cap=group[0].upper() + group[1:], province=province, days=days, days_m1=max(days - 1, 0),
        interests=", ".join(interests), budget_word=budget_word, budget_m=money(budget), pace=pace_text,
        pace_cap=pace_text[0].upper() + pace_text[1:])
    candidates = retrieve(places, province, interests, k=20, restaurants=6, seed=sid, days=days)
    return {"id": sid, "province": province, "days": days, "group": gid, "adults": adults, "children": kids,
            "interests": interests, "pace": pace, "budget_vnd": budget, "request": request,
            "candidate_ids": [p["google_place_id"] for p in candidates]}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--train", type=int, default=500)
    ap.add_argument("--test", type=int, default=60)
    ap.add_argument("--seed", type=int, default=7)
    args = ap.parse_args()

    rnd = random.Random(args.seed)
    places = load_places()
    sights = Counter(p["province"] for p in places if p["place_type"] != "RESTAURANT")
    foods = Counter(p["province"] for p in places if p["place_type"] == "RESTAURANT")
    # provinces with enough places for a trip
    provinces = sorted(pv for pv in sights if sights[pv] >= 15 and foods[pv] >= 6)
    held_out = rnd.sample(provinces, 2)
    seen = [pv for pv in provinces if pv not in held_out]

    out = os.path.join(HERE, "data")
    os.makedirs(out, exist_ok=True)
    sid = 0
    for name, n in (("train", args.train), ("test", args.test)):
        order = []   # provinces in turn, reshuffled every round, so counts differ by at most 1
        with open(os.path.join(out, f"scenarios_{name}.jsonl"), "w", encoding="utf-8") as f:
            for i in range(n):
                sid += 1
                if name == "train":
                    if not order:
                        order = seen[:]
                        rnd.shuffle(order)
                    province = order.pop()
                else:   # half of the test set uses the held-out provinces
                    province = rnd.choice(held_out if i % 2 == 0 else seen)
                f.write(json.dumps(scenario(rnd, sid, province, places, sights[province]), ensure_ascii=False) + "\n")
    print(f"{len(provinces)} provinces usable, held out for test: {held_out}")
    print(f"train {args.train} ({args.train // len(seen)}-{-(-args.train // len(seen))} per province), "
          f"test {args.test} -> {out}")


if __name__ == "__main__":
    main()
