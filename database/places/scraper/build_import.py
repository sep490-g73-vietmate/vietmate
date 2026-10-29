"""Merge scraped sections, normalise provinces to the 34 post-2025 names, write one import SQL.

Usage: python3 -I build_import.py <out_sql> <section>=<places.json> [...]
"""
import json, re, sys, unicodedata

# new province -> old provinces / well-known cities that now belong to it
PROVINCES = {
    "Hà Nội": [], "Huế": ["Thừa Thiên Huế"], "Lai Châu": [], "Điện Biên": [], "Sơn La": [],
    "Lạng Sơn": [], "Quảng Ninh": ["Hạ Long"], "Thanh Hóa": ["Sầm Sơn"], "Nghệ An": ["Vinh"],
    "Hà Tĩnh": [], "Cao Bằng": [],
    "Tuyên Quang": ["Hà Giang"], "Lào Cai": ["Yên Bái", "Sa Pa", "Sapa"],
    "Thái Nguyên": ["Bắc Kạn", "Bắc Cạn"], "Phú Thọ": ["Vĩnh Phúc", "Hòa Bình", "Tam Đảo"],
    "Bắc Ninh": ["Bắc Giang"], "Hưng Yên": ["Thái Bình"], "Hải Phòng": ["Hải Dương"],
    "Ninh Bình": ["Hà Nam", "Nam Định"], "Quảng Trị": ["Quảng Bình", "Đồng Hới"],
    "Đà Nẵng": ["Quảng Nam", "Hội An", "Tam Kỳ"], "Quảng Ngãi": ["Kon Tum"],
    "Gia Lai": ["Bình Định", "Quy Nhơn", "Pleiku"], "Khánh Hòa": ["Ninh Thuận", "Nha Trang", "Phan Rang"],
    "Lâm Đồng": ["Đắk Nông", "Đắc Nông", "Bình Thuận", "Đà Lạt", "Phan Thiết", "Mũi Né"],
    "Đắk Lắk": ["Đắc Lắk", "Phú Yên", "Buôn Ma Thuột", "Tuy Hòa"],
    "Hồ Chí Minh": ["Sài Gòn", "Bình Dương", "Bà Rịa - Vũng Tàu", "Bà Rịa", "Vũng Tàu", "Côn Đảo"],
    "Đồng Nai": ["Bình Phước", "Biên Hòa"], "Tây Ninh": ["Long An"],
    "Cần Thơ": ["Sóc Trăng", "Hậu Giang"], "Vĩnh Long": ["Bến Tre", "Trà Vinh"],
    "Đồng Tháp": ["Tiền Giang", "Mỹ Tho"], "Cà Mau": ["Bạc Liêu"],
    "An Giang": ["Kiên Giang", "Long Xuyên", "Châu Đốc", "Phú Quốc", "Rạch Giá", "Hà Tiên"],
}


def norm(s):
    s = unicodedata.normalize("NFD", s.replace("đ", "d").replace("Đ", "D"))
    s = "".join(c for c in s if unicodedata.category(c) != "Mn").lower()
    return re.sub(r"[^a-z0-9]+", " ", s).strip()


ALIASES = sorted(
    ((norm(a), new) for new, olds in PROVINCES.items() for a in [new, *olds]),
    key=lambda x: -len(x[0]),
)
# whole-token matches only, longest alias first
PATTERNS = [(re.compile(rf"(?:^| ){re.escape(a)}(?: |$)"), new) for a, new in ALIASES]


def province_from(site_province, address):
    if site_province:
        name = re.sub(r"^Thành phố ", "", site_province)
        for new in PROVINCES:
            if norm(new) == norm(name):
                return new
    if address:
        # check address segments from the end: the province is normally the last one
        for seg in reversed([norm(x) for x in address.split(",")]):
            for pat, new in PATTERNS:
                if pat.search(seg):
                    return new
    return None


def sql(v, limit=None):
    if v is None:
        return "NULL"
    v = str(v)
    if limit and len(v) > limit:
        v = v[: limit - 1].rstrip() + "…"
    return "'" + v.replace("\\", "\\\\").replace("'", "''").replace("\n", "\\n") + "'"


out_sql = sys.argv[1]
rows, missing = [], []
for arg in sys.argv[2:]:
    section, path = arg.split("=", 1)
    for p in json.load(open(path, encoding="utf-8")):
        prov = province_from(p.get("province"), p.get("address"))
        if not prov:
            missing.append((section, p["source_id"], p["name"], p["address"]))
        rows.append((f"VNT-{section.upper()}-{p['source_id']}", p, prov))

with open(out_sql, "w", encoding="utf-8") as f:
    f.write("-- Places from csdl.vietnamtourism.gov.vn (dest, area, rest); source = PLACE_DB\n")
    f.write("-- google_place_id = 'VNT-<SECTION>-<item id>' until matched to a Google place id.\n")
    f.write("SET NAMES utf8mb4;\nSTART TRANSACTION;\n")
    for key, p, prov in rows:
        f.write(
            "INSERT INTO places (google_place_id, source, name, address, province, place_type, description) VALUES ("
            f"{sql(key)}, 'PLACE_DB', {sql(p['name'], 200)}, {sql(p['address'], 300)}, {sql(prov)}, "
            f"{sql(p['place_type'])}, {sql(p.get('summary') or p.get('content'), 1000)}) "
            "ON DUPLICATE KEY UPDATE name = VALUES(name), address = VALUES(address), province = VALUES(province), "
            "place_type = VALUES(place_type), description = VALUES(description);\n"
        )
    f.write("COMMIT;\n")

merged = [{"google_place_id": key, "section": key.split("-")[1].lower(), **p, "province": prov} for key, p, prov in rows]
out_json = re.sub(r"\.sql$", "", out_sql) + ".json"
with open(out_json, "w", encoding="utf-8") as f:
    json.dump(merged, f, ensure_ascii=False, indent=1)

print(f"{len(rows)} rows -> {out_sql}, {out_json}; {len(missing)} without province")
for m in missing[:30]:
    print("  ", *m)
