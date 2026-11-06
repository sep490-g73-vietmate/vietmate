"""Shared parts of the itinerary fine-tuning pipeline: places, candidate retrieval, prompt and validator.

The prompt built here is the one the fine-tuned model sees in training and in the app, so the backend must
build the same text (see README, "Prompt contract").
"""
import json, os, random, re
from collections import Counter

HERE = os.path.dirname(os.path.abspath(__file__))
PLACES_JSON = os.path.join(HERE, "..", "..", "database", "places", "places_import.json")

TYPE_LABEL = {
    "MUSEUM": "bảo tàng", "PARK": "công viên", "RELIGIOUS_SITE": "chùa, đền, nhà thờ",
    "HISTORIC_SITE": "di tích lịch sử", "BEACH": "biển", "NATURE": "thiên nhiên", "SPORTS": "thể thao",
    "CULTURE": "văn hóa", "TOURIST_AREA": "khu du lịch", "ATTRACTION": "điểm tham quan",
    "RESTAURANT": "nhà hàng, quán ăn",
}
# session -> allowed [start, end] of an activity
SESSIONS = {"MORNING": ("05:30", "11:30"), "AFTERNOON": ("11:00", "18:00"), "EVENING": ("17:00", "23:00")}
EVENING_ONLY = re.compile(r"chợ đêm|phố đi bộ|bar\b|pub\b|night", re.I)

SYSTEM_PROMPT = (
    "Bạn là trợ lý lập lịch trình du lịch của VietMate. Chỉ dùng các địa điểm trong danh sách ứng viên, "
    "ghi đúng place_id và place_name của địa điểm đó. Chia mỗi ngày thành buổi MORNING, AFTERNOON, EVENING; "
    "mỗi ngày có bữa trưa và bữa tối ở địa điểm loại nhà hàng nếu danh sách có. Không xếp một địa điểm hai lần. "
    "Tôn trọng giờ mở cửa nếu có, các điểm trong cùng một buổi nên cùng khu vực (xem địa chỉ). "
    "estimated_cost là chi phí ước tính bằng VND cho cả nhóm; tổng không vượt ngân sách. "
    "Chỉ trả về một đối tượng JSON đúng cấu trúc: {\"title\", \"summary\", \"days\": [{\"day\", \"theme\", "
    "\"activities\": [{\"session\", \"start_time\", \"end_time\", \"place_id\", \"place_name\", \"estimated_cost\", "
    "\"reason\"}]}], \"total_estimated_cost\", \"notes\"}. Không viết gì ngoài JSON."
)


def load_places(path=PLACES_JSON):
    return [p for p in json.load(open(path, encoding="utf-8")) if p.get("province")]


def candidate_view(p):
    """What the model sees about a candidate place (keep it short: 20 of them go into one prompt)."""
    desc = re.sub(r"\s+", " ", p.get("summary") or p.get("content") or "")[:220]
    v = {"place_id": p["google_place_id"], "name": p["name"], "type": TYPE_LABEL.get(p["place_type"], ""),
         "address": (p.get("address") or "")[:120], "description": desc}
    if p.get("open_time") and p.get("close_time"):
        v["open_hours"] = f"{p['open_time']}-{p['close_time']}"
    return v


def _words(text):
    return set(re.findall(r"\w+", (text or "").lower()))


def retrieve(places, province, interests, k=20, restaurants=6, seed=0):
    """Offline stand-in for the RAG step (Qdrant + embedding in the app): places of the province ranked by
    word overlap with the interests, plus a few restaurants so that meals can be planned."""
    rnd = random.Random(seed)
    query = _words(" ".join(interests))
    pool = [p for p in places if p["province"] == province]
    sights = [p for p in pool if p["place_type"] != "RESTAURANT"]
    foods = [p for p in pool if p["place_type"] == "RESTAURANT"]

    def score(p):
        text = _words(f"{p['name']} {TYPE_LABEL.get(p['place_type'], '')} {p.get('categories')} {p.get('summary')}")
        return len(query & text) + rnd.random() * 0.5

    sights.sort(key=score, reverse=True)
    rnd.shuffle(foods)
    picked = sights[:k - min(restaurants, len(foods))] + foods[:restaurants]
    picked = picked[:k]
    rnd.shuffle(picked)   # the model must not learn "the first candidates are the best ones"
    return picked


def user_prompt(scenario, candidates):
    return (f"Yêu cầu của khách: {scenario['request']}\n"
            f"Số ngày: {scenario['days']}. Ngân sách: {scenario['budget_vnd']} VND cho cả nhóm "
            f"(không gồm vé máy bay, khách sạn).\n"
            f"Danh sách địa điểm ứng viên (JSON):\n"
            f"{json.dumps([candidate_view(p) for p in candidates], ensure_ascii=False)}")


def extract_json(text):
    """The model may wrap the JSON in ```json fences; take the outermost object."""
    text = text.strip()
    m = re.search(r"\{.*\}", text, re.S)
    if not m:
        raise ValueError("no JSON object")
    return json.loads(m.group(0))


def _minutes(hhmm):
    h, m = hhmm.split(":")
    return int(h) * 60 + int(m)


TIME = re.compile(r"^([01]\d|2[0-3]):[0-5]\d$")


def validate(output, scenario, candidates):
    """Checks of section 4 of the plan that can run without a map: JSON shape, no invented place, sessions and
    times, opening hours, budget. Returns (itinerary or None, list of error strings)."""
    errors = []
    try:
        it = extract_json(output) if isinstance(output, str) else output
    except (ValueError, json.JSONDecodeError) as e:
        return None, [f"json: {e}"]

    for key in ("title", "summary", "days", "total_estimated_cost"):
        if key not in it:
            errors.append(f"missing {key}")
    days = it.get("days") or []
    if not isinstance(days, list) or len(days) != scenario["days"]:
        errors.append(f"days: expected {scenario['days']}, got {len(days) if isinstance(days, list) else days}")
        days = days if isinstance(days, list) else []

    by_id = {p["google_place_id"]: p for p in candidates}
    used, total = Counter(), 0
    for d_i, day in enumerate(days, 1):
        acts = day.get("activities") or []
        if day.get("day") != d_i:
            errors.append(f"day {d_i}: numbered {day.get('day')}")
        meals, last_end, last_session = 0, -1, -1
        for a in acts:
            where = f"day {d_i} {a.get('place_id')}"
            p = by_id.get(a.get("place_id"))
            if p is None:
                errors.append(f"{where}: not a candidate (invented place)")
                continue
            if a.get("place_name") != p["name"]:
                errors.append(f"{where}: name '{a.get('place_name')}' != '{p['name']}'")
            used[p["google_place_id"]] += 1
            s = a.get("session")
            if s not in SESSIONS:
                errors.append(f"{where}: session {s}")
                continue
            st, et = a.get("start_time", ""), a.get("end_time", "")
            if not (TIME.match(st) and TIME.match(et)) or _minutes(et) <= _minutes(st):
                errors.append(f"{where}: time {st}-{et}")
                continue
            lo, hi = SESSIONS[s]
            if _minutes(st) < _minutes(lo) or _minutes(et) > _minutes(hi):
                errors.append(f"{where}: {st}-{et} outside {s} {lo}-{hi}")
            if _minutes(st) < last_end:
                errors.append(f"{where}: overlaps the previous activity")
            order = list(SESSIONS).index(s)
            if order < last_session:
                errors.append(f"{where}: {s} after a later session")
            last_end, last_session = _minutes(et), order
            if p.get("open_time") and p.get("close_time"):
                if _minutes(st) < _minutes(p["open_time"]) or _minutes(et) > _minutes(p["close_time"]):
                    errors.append(f"{where}: {st}-{et} outside opening hours {p['open_time']}-{p['close_time']}")
            if EVENING_ONLY.search(p["name"]) and s != "EVENING":
                errors.append(f"{where}: '{p['name']}' only makes sense in the evening")
            meals += p["place_type"] == "RESTAURANT"
            cost = a.get("estimated_cost")
            if not isinstance(cost, int) or cost < 0:
                errors.append(f"{where}: estimated_cost {cost}")
            else:
                total += cost
        has_food = any(p["place_type"] == "RESTAURANT" for p in candidates)
        if has_food and meals == 0:
            errors.append(f"day {d_i}: no meal at a restaurant")
        if len(acts) > {"RELAXED": 5, "NORMAL": 6, "PACKED": 8}.get(scenario.get("pace"), 7):
            errors.append(f"day {d_i}: {len(acts)} activities is too dense for pace {scenario.get('pace')}")
    for pid, n in used.items():
        # restaurants may come back for another meal, sights may not
        if n > 1 and by_id[pid]["place_type"] != "RESTAURANT":
            errors.append(f"{pid}: visited {n} times")
    declared = it.get("total_estimated_cost")
    if not isinstance(declared, int):
        errors.append(f"total_estimated_cost {declared}")
    elif abs(declared - total) > max(1000, total * 0.02):
        errors.append(f"total_estimated_cost {declared} != sum of activities {total}")
    if total > scenario["budget_vnd"]:
        errors.append(f"over budget: {total} > {scenario['budget_vnd']}")
    return it, errors
