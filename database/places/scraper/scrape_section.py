"""Scrape one section (rest | area | dest) of https://csdl.vietnamtourism.gov.vn.

Usage: python3 -I scrape_section.py <section> <out_dir>
Writes places.json, places.csv, places_seed.sql and a cache/ of raw HTML (resumable).
"""
import csv, html, json, os, re, sys, time, urllib.parse, urllib.request

BASE = "https://csdl.vietnamtourism.gov.vn"
DELAY = 0.4
UA = "Mozilla/5.0 (VietMate capstone data collection)"

SECTIONS = {  # section -> (default place_type, {type filter value: (label, place_type)}), priority order
    "dest": ("ATTRACTION", {
        "31": ("Bảo tàng", "MUSEUM"),
        "32": ("Công viên", "PARK"),
        "14": ("Chùa, đình, đền, tháp, nhà thờ, lăng mộ", "RELIGIOUS_SITE"),
        "13": ("Di tích", "HISTORIC_SITE"),
        "11": ("Du lịch biển", "BEACH"),
        "10": ("Du lịch tự nhiên", "NATURE"),
        "12": ("Du lịch thể thao", "SPORTS"),
        "9": ("Du lịch văn hóa", "CULTURE"),
    }),
    "area": ("TOURIST_AREA", {
        "30": ("Nghỉ dưỡng", "TOURIST_AREA"),
        "15": ("Tâm linh", "TOURIST_AREA"),
        "18": ("Văn hóa", "TOURIST_AREA"),
    }),
    "rest": ("RESTAURANT", {}),
}

section, out_dir = sys.argv[1], sys.argv[2]
DEFAULT_TYPE, TYPES = SECTIONS[section]
cache = os.path.join(out_dir, "cache")
os.makedirs(cache, exist_ok=True)


def fetch(path):
    key = re.sub(r"[^A-Za-z0-9]+", "_", path).strip("_") + ".html"
    fp = os.path.join(cache, key)
    if os.path.exists(fp):
        return open(fp, encoding="utf-8").read()
    for attempt in range(4):
        try:
            req = urllib.request.Request(BASE + path, headers={"User-Agent": UA})
            body = urllib.request.urlopen(req, timeout=40).read().decode("utf-8", "replace")
            break
        except Exception as e:
            print(f"  retry {attempt + 1} {path}: {e}", flush=True)
            time.sleep(3 * (attempt + 1))
    else:
        raise RuntimeError(f"failed {path}")
    open(fp, "w", encoding="utf-8").write(body)
    time.sleep(DELAY)
    return body


def text(fragment):
    fragment = re.sub(r"<br\s*/?>|</p>", "\n", fragment, flags=re.I)
    fragment = re.sub(r"<[^>]+>", " ", fragment)
    fragment = html.unescape(fragment).replace("\xa0", " ")
    lines = [re.sub(r"[ \t]+", " ", l).strip() for l in fragment.split("\n")]
    return "\n".join(l for l in lines if l)


def list_ids(query):
    """All item ids for a list query; some sections hide the pager, so walk until the total is reached."""
    ids, page = [], 1
    while True:
        q = query + ("&" if query else "") + f"page={page}"
        h = fetch(f"/{section}/?{q}")
        total = int(re.search(r"Tổng số: (\d+)", h).group(1)) if "Tổng số:" in h else 0
        found = [i for i in re.findall(rf'<h4><a href="/{section}/\?item=(\d+)"', h) if i not in ids]
        ids += found
        if not found or len(ids) >= total:
            return ids
        page += 1


def provinces():
    h = fetch(f"/{section}/?page=1")
    sel = re.search(r'<select[^>]*id="province".*?</select>', h, re.S).group(0)
    return [(v, html.unescape(n).strip()) for v, n in re.findall(r'<option value="([^"]+)"\s*>([^<]+)', sel)]


def field(spans, prefix):
    return next((s.split(":", 1)[1].strip() or None for s in spans if s.startswith(prefix)), None)


def parse_detail(item_id):
    h = fetch(f"/{section}/?item={item_id}")
    start = h.find('h-100 cslt-detail">')
    end = h.find('<div class="album-content', start)
    if start < 0 or end < 0:
        return None
    block = h[start:end]
    name = text(re.search(r"<h4><a>(.*?)</a></h4>", block, re.S).group(1))
    spans = [text(s) for s in re.findall(r'<span class="d-block">(.*?)</span>', block, re.S)]
    contents = [text(c) for c in re.findall(r'<div class="col-12 py-2 content-detail">(.*?)</div>', block, re.S)]
    hours = re.findall(r"Giờ (?:mở|đóng) cửa:&nbsp;([0-9:]+)", block)
    main = h[h.find('<div class="col-lg-8">'):h.find("<footer")]
    images = list(dict.fromkeys(re.findall(r'<a href="([^"]+)" data-toggle="lightbox"', main)))
    p = {
        "source_id": int(item_id),
        "name": name,
        "address": field(spans, "Địa chỉ"),
        "phone": field(spans, "Điện thoại"),
        "email": field(spans, "Email"),
        "website": field(spans, "Website"),
        # rest pages show one open/close pair; 00:00-00:00 is the site's "not set" value
        "open_time": hours[0] if len(hours) == 2 and hours != ["00:00", "00:00"] else None,
        "close_time": hours[1] if len(hours) == 2 and hours != ["00:00", "00:00"] else None,
        "summary": None,
        "content": None,
        "images": images,
        "url": f"{BASE}/{section}/?item={item_id}",
    }
    if len(contents) > 1:
        p["summary"], p["content"] = contents[0] or None, "\n".join(contents[1:]) or None
    elif contents:
        p["content"] = contents[0] or None
    return p


print(f"[{section}] listing all ids...", flush=True)
all_ids = list_ids("")
print(f"  {len(all_ids)} ids", flush=True)

types_of = {}
for val, (label, _) in TYPES.items():
    ids = list_ids("type%5B%5D=" + val)
    print(f"  type {label}: {len(ids)}", flush=True)
    for i in ids:
        types_of.setdefault(i, []).append(val)

province_of = {}
for val, name in provinces():
    ids = list_ids("province=" + urllib.parse.quote(val))
    print(f"  province {name}: {len(ids)}", flush=True)
    for i in ids:
        province_of[i] = name

places = []
uniq = list(dict.fromkeys(all_ids))
for n, i in enumerate(uniq, 1):
    p = parse_detail(i)
    if not p:
        print(f"  skip {i}: no detail block", flush=True)
        continue
    tv = [v for v in TYPES if v in types_of.get(i, [])]
    p["categories"] = [TYPES[v][0] for v in tv]
    p["place_type"] = TYPES[tv[0]][1] if tv else DEFAULT_TYPE
    p["province"] = province_of.get(i)
    places.append(p)
    if n % 100 == 0:
        print(f"  detail {n}/{len(uniq)}", flush=True)

with open(os.path.join(out_dir, "places.json"), "w", encoding="utf-8") as f:
    json.dump(places, f, ensure_ascii=False, indent=2)

cols = ["source_id", "name", "address", "province", "place_type", "categories", "phone", "email", "website",
        "open_time", "close_time", "summary", "content", "images", "url"]
with open(os.path.join(out_dir, "places.csv"), "w", encoding="utf-8-sig", newline="") as f:
    w = csv.DictWriter(f, fieldnames=cols)
    w.writeheader()
    for p in places:
        w.writerow({**p, "categories": "; ".join(p["categories"]), "images": " ".join(p["images"])})


def sql(v, limit=None):
    if v is None:
        return "NULL"
    v = str(v)
    if limit and len(v) > limit:
        v = v[: limit - 1].rstrip() + "…"
    return "'" + v.replace("\\", "\\\\").replace("'", "''").replace("\n", "\\n") + "'"


prefix = f"VNT-{section.upper()}-"
with open(os.path.join(out_dir, "places_seed.sql"), "w", encoding="utf-8") as f:
    f.write(f"-- {section} from csdl.vietnamtourism.gov.vn/{section} (source = PLACE_DB)\n")
    f.write(f"-- google_place_id holds '{prefix}<item id>' until matched to a Google place id.\n")
    for p in places:
        f.write(
            "INSERT INTO places (google_place_id, source, name, address, province, place_type, description) VALUES ("
            f"{sql(prefix + str(p['source_id']))}, 'PLACE_DB', {sql(p['name'], 200)}, {sql(p['address'], 300)}, "
            f"{sql(p['province'], 100)}, {sql(p['place_type'])}, {sql(p['summary'] or p['content'], 1000)}) "
            "ON DUPLICATE KEY UPDATE name = VALUES(name), address = VALUES(address), province = VALUES(province), "
            "place_type = VALUES(place_type), description = VALUES(description);\n"
        )

print(f"done: {len(places)} places -> {out_dir}", flush=True)
