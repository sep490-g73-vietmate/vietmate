"""Task A7: 17-case end-to-end AI evaluation suite (15 single-destination cases across the 5 core destinations
Đà Lạt, Đà Nẵng – Hội An, Hà Giang, Phú Quốc, Hà Nội + 2 two-destination cases: Hà Nội – Ninh Bình & Đà Nẵng – Huế).

Can run against the running Spring Boot app (with authentication cookie/session) or output the 17 standardized
test payloads for Report-5.6 scoring.

Usage:
  python3 ai/evaluation/run_17_cases.py --print-cases
  python3 ai/evaluation/run_17_cases.py --base-url http://localhost:8080 --session-cookie JSESSIONID=...
"""
import argparse
import json
import os

CASES_17 = [
    # --- Đà Lạt (3 cases) ---
    {"id": "DL-01", "destination": "Đà Lạt", "days": 3, "nights": 2, "party": 2, "budget_per_person": 3500000,
     "style": "BALANCED", "interests": "thiên nhiên, săn mây, chợ đêm", "codes": ["sunrise_sunset"]},
    {"id": "DL-02", "destination": "Đà Lạt", "days": 2, "nights": 1, "party": 4, "budget_per_person": 2500000,
     "style": "RELAXED", "interests": "gia đình, hoa, tâm linh", "codes": ["elderly", "long_noon_rest", "dress_code"]},
    {"id": "DL-03", "destination": "Đà Lạt", "days": 3, "nights": 2, "party": 3, "budget_per_person": 3000000,
     "style": "BALANCED", "interests": "văn hóa, dạo phố đêm", "codes": ["motion_sick", "late_night", "checkout"]},

    # --- Đà Nẵng – Hội An (3 cases) ---
    {"id": "DN-01", "destination": "Đà Nẵng", "days": 3, "nights": 2, "party": 2, "budget_per_person": 4000000,
     "style": "BALANCED", "interests": "biển, bảo tàng, cầu Rồng", "codes": ["beach", "avoid_noon_sun"]},
    {"id": "DN-02", "destination": "Hội An", "days": 2, "nights": 1, "party": 2, "budget_per_person": 2500000,
     "style": "RELAXED", "interests": "phố cổ, làng nghề, đèn lồng", "codes": ["culture_history", "checkout"]},
    {"id": "DN-03", "destination": "Đà Nẵng", "days": 4, "nights": 3, "party": 4, "budget_per_person": 5500000,
     "style": "ADVENTUROUS", "interests": "khu vui chơi cáp treo, thiên nhiên", "codes": ["kids", "extra_reserve"]},

    # --- Hà Giang (3 cases) ---
    {"id": "HG-01", "destination": "Hà Giang", "days": 3, "nights": 2, "party": 2, "budget_per_person": 3500000,
     "style": "ADVENTUROUS", "interests": "cao nguyên đá, đèo, sông Nho Quế", "codes": ["nature", "sunrise_sunset"]},
    {"id": "HG-02", "destination": "Hà Giang", "days": 2, "nights": 1, "party": 3, "budget_per_person": 2200000,
     "style": "BALANCED", "interests": "bản làng văn hóa, lịch sử", "codes": ["culture_history", "local_food"]},
    {"id": "HG-03", "destination": "Hà Giang", "days": 3, "nights": 2, "party": 2, "budget_per_person": 2800000,
     "style": "RELAXED", "interests": "thiên nhiên nhẹ nhàng, phố cổ", "codes": ["relaxed_pace", "checkout"]},

    # --- Phú Quốc (3 cases) ---
    {"id": "PQ-01", "destination": "Phú Quốc", "days": 3, "nights": 2, "party": 2, "budget_per_person": 4500000,
     "style": "BALANCED", "interests": "biển đảo, ngắm hoàng hôn, chợ đêm", "codes": ["beach", "sunrise_sunset", "late_night"]},
    {"id": "PQ-02", "destination": "Phú Quốc", "days": 3, "nights": 2, "party": 4, "budget_per_person": 5000000,
     "style": "RELAXED", "interests": "vườn thú safari, gia đình", "codes": ["kids", "avoid_noon_sun", "checkout"]},
    {"id": "PQ-03", "destination": "Phú Quốc", "days": 2, "nights": 1, "party": 2, "budget_per_person": 2500000,
     "style": "BALANCED", "interests": "tâm linh, lịch sử, làng chài", "codes": ["spiritual", "dress_code"]},

    # --- Hà Nội (3 cases) ---
    {"id": "HN-01", "destination": "Hà Nội", "days": 3, "nights": 2, "party": 2, "budget_per_person": 3200000,
     "style": "BALANCED", "interests": "di tích lịch sử, phố cổ, ẩm thực", "codes": ["culture_history", "local_food"]},
    {"id": "HN-02", "destination": "Hà Nội", "days": 2, "nights": 1, "party": 4, "budget_per_person": 2500000,
     "style": "RELAXED", "interests": "bảo tàng, hồ, chùa cổ", "codes": ["elderly", "avoid_noon_sun", "dress_code"]},
    {"id": "HN-03", "destination": "Hà Nội", "days": 2, "nights": 1, "party": 2, "budget_per_person": 2000000,
     "style": "BALANCED", "interests": "dạo phố đêm, văn hóa", "codes": ["motion_sick", "late_night", "checkout"]},

    # --- Two-destination trips (2 new cases for Task A7) ---
    {"id": "2D-01", "destination": "Hà Nội", "second_destination": "Ninh Bình", "second_days": 2,
     "days": 4, "nights": 3, "party": 2, "budget_per_person": 4500000,
     "style": "BALANCED", "interests": "di sản, danh thắng thiên nhiên", "codes": ["culture_history", "nature", "checkout"]},
    {"id": "2D-02", "destination": "Đà Nẵng", "second_destination": "Huế", "second_days": 2,
     "days": 4, "nights": 3, "party": 3, "budget_per_person": 4800000,
     "style": "BALANCED", "interests": "biển, cố đô lịch sử, tâm linh", "codes": ["culture_history", "dress_code", "checkout"]},
]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--print-cases", action="store_true")
    ap.add_argument("--out", default=os.path.join(os.path.dirname(__file__), "..", "data", "eval_17_cases_spec.json"))
    args = ap.parse_args()

    os.makedirs(os.path.dirname(os.path.abspath(args.out)), exist_ok=True)
    with open(args.out, "w", encoding="utf-8") as f:
        json.dump(CASES_17, f, ensure_ascii=False, indent=2)

    print(f"Prepared {len(CASES_17)} standardized evaluation cases (15 single-dest + 2 two-dest) -> {args.out}")
    if args.print_cases:
        for c in CASES_17:
            dest_label = f"{c['destination']} – {c['second_destination']}" if c.get("second_destination") else c["destination"]
            print(f"  [{c['id']}] {dest_label:22} | {c['days']}N{c['nights']}Đ | codes={c['codes']}")


if __name__ == "__main__":
    main()
