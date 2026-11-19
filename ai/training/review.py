"""Step 3: members review the drafts one by one in the terminal.

Usage: python3 review.py --reviewer Tinh [--split train] [--status PENDING]
For each draft it prints the request, the itinerary and the validator errors, then asks:
  a = approve, r = reject, e = open the JSON in $EDITOR (fix it, then it is checked again), s = skip, q = quit
Only APPROVED drafts without errors go into train_data.jsonl. Split the work, e.g. Tỉnh reviews ids 1-50.
"""
import argparse, json, os, subprocess, sys
_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
if _ROOT not in sys.path:
    sys.path.insert(0, _ROOT)

from common import HERE, load_places, validate


def show(sc, d):
    print("=" * 100)
    print(f"#{sc['id']} {sc['province']} · {sc['days']} ngày · {sc['group']} · {sc['pace']} · ngân sách {sc['budget_vnd']:,}")
    print(sc["request"])
    it = d["itinerary"] or {}
    for day in it.get("days", []):
        print(f"  Ngày {day.get('day')}: {day.get('theme')}")
        for a in day.get("activities", []):
            print(f"    {a.get('session', ''):9} {a.get('start_time')}-{a.get('end_time')} {a.get('place_name')}"
                  f" ({a.get('estimated_cost', 0):,}đ) – {a.get('reason')}")
    print(f"  Tổng: {it.get('total_estimated_cost')}")
    for e in d["errors"]:
        print(f"  ! {e}")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--reviewer", required=True)
    ap.add_argument("--split", default="train")
    ap.add_argument("--status", default="PENDING")
    ap.add_argument("--ids", default="", help="e.g. 1-50")
    args = ap.parse_args()
    lo, hi = (map(int, args.ids.split("-")) if args.ids else (0, 10 ** 9))

    by_id = {p["google_place_id"]: p for p in load_places()}
    folder = os.path.join(HERE, "data", "drafts", args.split)
    for line in open(os.path.join(HERE, "data", f"scenarios_{args.split}.jsonl"), encoding="utf-8"):
        sc = json.loads(line)
        path = os.path.join(folder, f"{sc['id']}.json")
        if not (lo <= sc["id"] <= hi) or not os.path.exists(path):
            continue
        d = json.load(open(path, encoding="utf-8"))
        if d["review"]["status"] != args.status:
            continue
        cands = [by_id[i] for i in sc["candidate_ids"]]
        while True:
            show(sc, d)
            ans = input("[a]pprove [r]eject [e]dit [s]kip [q]uit > ").strip().lower()
            if ans == "e":
                tmp = path + ".edit.json"
                json.dump(d["itinerary"], open(tmp, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
                subprocess.call([os.environ.get("EDITOR", "nano"), tmp])
                d["itinerary"], d["errors"] = validate(open(tmp, encoding="utf-8").read(), sc, cands)
                os.remove(tmp)
                d["edited"] = True
                continue
            if ans in ("a", "r"):
                if ans == "a" and d["errors"]:
                    print("  Còn lỗi, sửa (e) hoặc loại (r).")
                    continue
                comment = input("comment (Enter to skip) > ").strip() or None
                d["review"] = {"status": "APPROVED" if ans == "a" else "REJECTED", "reviewer": args.reviewer,
                               "comment": comment}
                json.dump(d, open(path, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
            if ans == "q":
                return
            break


if __name__ == "__main__":
    main()
