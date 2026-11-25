"""Shared parts of the itinerary fine-tuning pipeline: places, candidate retrieval, prompt and validator.

The prompt built here is the one the fine-tuned model sees in training and in the app, so the backend must
build the same text (see README, "Prompt contract").
"""
import json, math, os, random, re
from collections import Counter

HERE = os.path.dirname(os.path.abspath(__file__))
PLACES_JSON = os.path.join(HERE, "..", "database", "places", "places_import.json")

TYPE_LABEL = {
    "MUSEUM": "bảo tàng", "PARK": "công viên", "RELIGIOUS_SITE": "chùa, đền, nhà thờ",
    "HISTORIC_SITE": "di tích lịch sử", "BEACH": "biển", "NATURE": "thiên nhiên", "SPORTS": "thể thao",
    "CULTURE": "văn hóa", "TOURIST_AREA": "khu du lịch", "ATTRACTION": "điểm tham quan",
    "RESTAURANT": "nhà hàng, quán ăn", "HOTEL": "khách sạn, nhà nghỉ",
}
# session -> allowed [start, end] of an activity
SESSIONS = {"MORNING": ("05:30", "12:00"), "AFTERNOON": ("11:00", "18:00"), "EVENING": ("17:00", "23:55")}
EVENING_ONLY = re.compile(r"chợ đêm|phố đi bộ|bar\b|pub\b|night", re.I)
MAX_HOP_KM = 25   # two activities in a row further apart than this (straight line) make the day unrealistic
PRICE_LEVEL = {"PRICE_LEVEL_FREE": "miễn phí", "PRICE_LEVEL_INEXPENSIVE": "rẻ", "PRICE_LEVEL_MODERATE": "vừa phải",
               "PRICE_LEVEL_EXPENSIVE": "đắt", "PRICE_LEVEL_VERY_EXPENSIVE": "rất đắt"}

SYSTEM_PROMPT = (
    "Bạn là trợ lý lập lịch trình du lịch của VietMate. Chỉ dùng các địa điểm trong danh sách ứng viên, "
    "ghi đúng place_id và place_name của địa điểm đó. Chia mỗi ngày thành buổi MORNING, AFTERNOON, EVENING; "
    "mỗi ngày có bữa trưa và bữa tối ở địa điểm loại nhà hàng nếu danh sách có. Không xếp một địa điểm tham quan hai lần "
    "(riêng khách sạn/nhà nghỉ được lặp lại qua các đêm). Nếu chuyến đi có đêm lưu trú thì mọi ngày có đêm nghỉ "
    "phải kết thúc ở khách sạn/nhà nghỉ trong danh sách (nếu có); chỉ ngày cuối không có đêm nghỉ mới kết thúc ở nơi khác. "
    "Tôn trọng giờ mở cửa nếu có. Mỗi ngày chỉ di chuyển giữa tối đa 2 khu vực (trường area), "
    "các điểm liên tiếp nên cùng area để không mất nhiều thời gian đi lại. "
    "estimated_cost là chi phí bằng VND cho cả nhóm: địa điểm có ticket_price_vnd (giá vé một người) thì lấy đúng "
    "giá đó nhân số người; nhà hàng dựa vào price_range hoặc price_level; không có thông tin giá thì ước tính và "
    "ghi \"(ước tính)\" trong reason. Tổng không vượt ngân sách. "
    "Chỉ trả về một đối tượng JSON đúng cấu trúc: {\"title\", \"summary\", \"days\": [{\"day\", \"theme\", "
    "\"activities\": [{\"session\", \"start_time\", \"end_time\", \"place_id\", \"place_name\", \"estimated_cost\", "
    "\"reason\"}]}], \"total_estimated_cost\", \"notes\"}. Không viết gì ngoài JSON."
)

AREA_PREFIX = ("thành phố ", "thành ", "thị xã ", "thị trấn ", "quận ", "huyện ", "tp. ", "tp ")
STREET_PREFIX = re.compile(
    r"^(\d|số\s|đường\s|phố\s|ấp\s|khóm\s|thôn\s|tổ\s|bản\s|làng\s|khu\s|cụm\s|cách\s|km\s|ql\d|tl\d|đt\d)",
    re.I
)


def load_places(path=PLACES_JSON):
    return [p for p in json.load(open(path, encoding="utf-8")) if p.get("province")]


def area_of(p):
    """District-level area of a place: the address part just before the province, e.g.
    '149 Trần Phú, Hội An, Thành phố Đà Nẵng' -> 'Hội An'. Empty when the address has no such part
    or when parts[-2] is a street/hamlet address rather than a district/city."""
    parts = [s.strip() for s in (p.get("address") or "").split(",") if s.strip()]
    if len(parts) < 2:
        return ""
    cand = parts[-2]
    low = cand.lower()
    if any(w in low for w in ("tọa lạc", "nằm ở", "sinh sống", "cách ", "gần ")) or (len(cand) > 30 and not low.startswith(AREA_PREFIX)):
        return ""
    if STREET_PREFIX.search(cand) and not low.startswith(AREA_PREFIX):
        return ""
    return cand


def area_key(p):
    """area_of without 'Quận/Huyện/Thành phố...' prefix and case, so that 'Thành phố Cam Ranh' == 'Cam Ranh'."""
    a = area_of(p).lower()
    for pre in AREA_PREFIX:
        if a.startswith(pre):
            return a[len(pre):].strip()
    return a


def candidate_view(p):
    """What the model sees about a candidate place (compact view so 12-18 candidates prefill fast on GPU)."""
    desc = re.sub(r"\s+", " ", p.get("summary") or p.get("content") or "")[:65]
    v = {"place_id": p["google_place_id"], "name": p["name"], "type": TYPE_LABEL.get(p["place_type"], "")}
    if area_of(p):
        v["area"] = area_of(p)
    elif p.get("address"):
        v["address"] = (p.get("address") or "")[:55]
    if desc:
        v["description"] = desc
    if p.get("open_time") and p.get("close_time"):
        v["open_hours"] = f"{p['open_time']}-{p['close_time']}"
    if p.get("ticket_price") is not None and p["ticket_price"] > 0:
        v["ticket_price_vnd"] = p["ticket_price"]
    if p.get("price_range") and any(p["price_range"]):
        v["price_range"] = p["price_range"]
    elif p.get("price_level") in PRICE_LEVEL:
        v["price_level"] = PRICE_LEVEL[p["price_level"]]
    return v


def km(a, b):
    """Straight-line distance between two places with coordinates (haversine)."""
    la1, lo1, la2, lo2 = map(math.radians, (a["latitude"], a["longitude"], b["latitude"], b["longitude"]))
    h = math.sin((la2 - la1) / 2) ** 2 + math.cos(la1) * math.cos(la2) * math.sin((lo2 - lo1) / 2) ** 2
    return 6371 * 2 * math.asin(math.sqrt(h))


def _words(text):
    return set(re.findall(r"\w+", (text or "").lower()))


def retrieve(places, province, interests, k=20, restaurants=6, seed=0, days=3):
    """Offline stand-in for the RAG step (Qdrant + embedding in the app): places of the province ranked by
    word overlap with the interests, plus a few restaurants so that meals can be planned.

    Candidates are clustered: sights come from the best-matching few areas (days + 1, at most 5) and the
    restaurants from the same areas, so that a day can be planned without long drives."""
    rnd = random.Random(seed)
    query = _words(" ".join(interests))
    pool = [p for p in places if p["province"] == province]
    sights = [p for p in pool if p["place_type"] != "RESTAURANT"]
    foods = [p for p in pool if p["place_type"] == "RESTAURANT"]

    scores = {}
    for p in sights:
        text = _words(f"{p['name']} {TYPE_LABEL.get(p['place_type'], '')} {p.get('categories')} {p.get('summary')}")
        scores[p["google_place_id"]] = len(query & text) + rnd.random() * 0.5

    def sc(p):
        return scores[p["google_place_id"]]

    n_foods = min(restaurants, len(foods))
    n_sights = k - n_foods
    by_area = {}
    for p in sights:
        by_area.setdefault(area_key(p), []).append(p)
    ranked = sorted(by_area, key=lambda a: sum(sorted((sc(p) for p in by_area[a]), reverse=True)[:4]), reverse=True)
    want_areas = max(2, min(days + 1, 5))
    chosen, count = [], 0
    for a in ranked:
        chosen.append(a)
        count += len(by_area[a])
        if len(chosen) >= want_areas and count >= n_sights:
            break
    chosen_set = set(chosen)

    picked_sights = sorted((p for a in chosen for p in by_area[a]), key=sc, reverse=True)[:n_sights]
    if len(picked_sights) < n_sights:   # small province: fill up from the other areas
        rest = sorted((p for p in sights if p not in picked_sights), key=sc, reverse=True)
        picked_sights += rest[:n_sights - len(picked_sights)]
    near = [p for p in foods if area_key(p) in chosen_set]
    far = [p for p in foods if area_key(p) not in chosen_set]
    rnd.shuffle(near)
    rnd.shuffle(far)
    picked = picked_sights + (near + far)[:n_foods]
    picked = picked[:k]
    rnd.shuffle(picked)   # the model must not learn "the first candidates are the best ones"
    return picked


def user_prompt(scenario, candidates):
    return (f"Yêu cầu của khách: {scenario['request']}\n"
            f"Số ngày: {scenario['days']}. Số người: {scenario.get('adults', 1)} người lớn, "
            f"{scenario.get('children', 0)} trẻ em. Ngân sách: {scenario['budget_vnd']} VND cho cả nhóm "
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


def _coerce_cost(val):
    if isinstance(val, bool):
        return None
    if isinstance(val, int):
        return val
    if isinstance(val, float):
        return int(round(val))
    if isinstance(val, str):
        m = re.search(r"[\d\.]+", val)
        if m:
            digits = m.group(0).replace(".", "")
            if digits.isdigit():
                return int(digits)
    return None


TIME = re.compile(r"^([01]\d|2[0-3]):[0-5]\d$")


def validate(output, scenario, candidates):
    """Checks of section 4 of the plan that can run without a map: JSON shape, no invented place, right province,
    sessions and times, opening hours, travel between areas, budget. Returns (itinerary or None, list of errors)."""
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
        meals, last_end, last_session, prev = 0, -1, -1, None
        prev_area, area_path = None, []
        for a in acts:
            where = f"day {d_i} {a.get('place_id')}"
            p = by_id.get(a.get("place_id"))
            if p is None:
                errors.append(f"{where}: not a candidate (invented place)")
                continue
            if a.get("place_name") != p["name"]:
                errors.append(f"{where}: name '{a.get('place_name')}' != '{p['name']}'")
            if scenario.get("province") and p.get("province") != scenario["province"]:
                errors.append(f"{where}: wrong province '{p.get('province')}' != '{scenario['province']}' (HARD-01)")
            used[p["google_place_id"]] += 1
            ak = area_key(p)
            if ak:   # places without a known area are not checked
                if ak != prev_area:
                    area_path.append(area_of(p))
                prev_area = ak
            st, et = a.get("start_time", ""), a.get("end_time", "")
            s = (a.get("session") or "").upper().strip()
            if s in ("LUNCH", "NOON", "TRƯA", "CHIỀU"):
                s = "AFTERNOON"
                a["session"] = s
            elif s in ("DINNER", "NIGHT", "TỐI"):
                s = "EVENING"
                a["session"] = s
            elif s in ("BREAKFAST", "SÁNG"):
                s = "MORNING"
                a["session"] = s
            if TIME.match(st) and TIME.match(et) and _minutes(et) > _minutes(st):
                sm, em = _minutes(st), _minutes(et)
                if s not in SESSIONS or sm < _minutes(SESSIONS[s][0]) or em > _minutes(SESSIONS[s][1]):
                    for cand_s, (clo, chi) in SESSIONS.items():
                        if sm >= _minutes(clo) and em <= _minutes(chi):
                            s = cand_s
                            a["session"] = s
                            break
            if s not in SESSIONS:
                errors.append(f"{where}: session {s}")
                continue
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
            if prev is not None and p.get("latitude") is not None and prev.get("latitude") is not None:
                d = km(prev, p)
                if d > MAX_HOP_KM:
                    errors.append(f"{where}: {d:.0f} km from the previous place (max {MAX_HOP_KM})")
            prev = p
            raw_cost = a.get("estimated_cost")
            cost = _coerce_cost(raw_cost)
            if cost is not None:
                a["estimated_cost"] = cost
                if isinstance(raw_cost, str) and "ước tính" in raw_cost and "ước tính" not in (a.get("reason") or ""):
                    a["reason"] = (a.get("reason") or "").rstrip(".") + " (ước tính)."
            if not isinstance(cost, int) or cost < 0:
                errors.append(f"{where}: estimated_cost {raw_cost}")
            else:
                total += cost
                # adults pay at least the known ticket price (children may pay less, so they are not counted)
                need = (p.get("ticket_price") or 0) * scenario.get("adults", 1)
                if cost < need:
                    errors.append(f"{where}: cost {cost} below the ticket price {p['ticket_price']} x {scenario.get('adults', 1)}")
        # travel: at most one change of area per day (A -> B), never A -> B -> A or a third area
        if len(area_path) > 2:
            errors.append(f"day {d_i}: moves between too many areas ({' -> '.join(area_path)}), "
                          f"use at most 2 areas and change area only once (TRAVEL_TIME)")
        has_food = any(p["place_type"] == "RESTAURANT" for p in candidates)
        if has_food and meals == 0:
            errors.append(f"day {d_i}: no meal at a restaurant")
        if len(acts) > {"RELAXED": 5, "NORMAL": 6, "PACKED": 8}.get(scenario.get("pace"), 7):
            errors.append(f"day {d_i}: {len(acts)} activities is too dense for pace {scenario.get('pace')}")
    for pid, n in used.items():
        # restaurants and hotels/lodging may come back across meals or nights, sights may not
        if n > 1 and by_id[pid]["place_type"] not in ("RESTAURANT", "HOTEL"):
            errors.append(f"{pid}: visited {n} times")
    if isinstance(it.get("notes"), str):
        it["notes"] = [it["notes"]]
    raw_declared = it.get("total_estimated_cost")
    declared = _coerce_cost(raw_declared)
    if declared is not None:
        it["total_estimated_cost"] = declared
    if not isinstance(declared, int):
        errors.append(f"total_estimated_cost {raw_declared}")
    elif abs(declared - total) > max(1000, total * 0.02):
        errors.append(f"total_estimated_cost {declared} != sum of activities {total}")
    if total > scenario["budget_vnd"]:
        errors.append(f"over budget: {total} > {scenario['budget_vnd']}")
    return it, errors
