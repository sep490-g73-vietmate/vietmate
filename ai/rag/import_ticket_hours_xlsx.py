"""Import verified rows (status == 'Xong') from ticket_hours_7dest.xlsx (or exported CSV)
using the hidden Row-3 machine column headers, updating database/places/places_import.json and generating SQL
for the MySQL `places` table (ticket_price, opening_hours, latitude, longitude, place_type, description).

Uses only Python's standard library (zipfile + xml.etree.ElementTree + csv + json) so no extra pip packages are needed.

Usage:
  python3 ai/rag/import_ticket_hours_xlsx.py ticket_hours_7dest.xlsx
  python3 ai/rag/import_ticket_hours_xlsx.py ticket_hours_7dest.xlsx --sql-out database/places_ticket_hours_7dest.sql
"""
import argparse
import csv
import hashlib
import json
import os
import re
import sys
import xml.etree.ElementTree as ET
import zipfile

_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
if _ROOT not in sys.path:
    sys.path.insert(0, _ROOT)

from common import PLACES_JSON

NS_MAIN = {"x": "http://schemas.openxmlformats.org/spreadsheetml/2006/main"}
REL_ATTR = "{http://schemas.openxmlformats.org/officeDocument/2006/relationships}id"

TYPE_VI_TO_CODE = {
    "Thiên nhiên": "NATURE",
    "Biển": "BEACH",
    "Di tích lịch sử": "HISTORIC_SITE",
    "Văn hóa": "CULTURE",
    "Bảo tàng": "MUSEUM",
    "Tâm linh (chùa, đền)": "RELIGIOUS_SITE",
    "Công viên": "PARK",
    "Chợ": "MARKET",
    "Khu du lịch": "TOURIST_AREA",
    "Điểm tham quan khác": "ATTRACTION",
    "Thể thao": "SPORTS",
}

SHEET_TO_PROVINCE = {
    "Đà Lạt": "Lâm Đồng",
    "Nha Trang": "Khánh Hòa",
    "Quy Nhơn": "Gia Lai",
    "Đà Nẵng – Hội An": "Đà Nẵng",
    "Hạ Long": "Quảng Ninh",
    "Hải Phòng – Cát Bà": "Hải Phòng",
    "Hà Nội": "Hà Nội",
    "Ninh Bình": "Ninh Bình",
    "TP Hồ Chí Minh": "Hồ Chí Minh",
    "Hà Giang": "Hà Giang",
    "Sa Pa": "Lào Cai",
    "Vũng Tàu": "Hồ Chí Minh",
    "Phú Quốc": "An Giang",
    "Huế": "Huế",
    "Cần Thơ": "Cần Thơ",
}


def col_index(cell_ref: str) -> int:
    letters = re.match(r"([A-Z]+)", cell_ref).group(1)
    idx = 0
    for ch in letters:
        idx = idx * 26 + (ord(ch) - ord("A") + 1)
    return idx - 1


def format_excel_time(raw_val: str) -> str:
    if not raw_val:
        return ""
    s = str(raw_val).strip()
    if re.match(r"^\d{1,2}:\d{2}$", s):
        h, m = s.split(":")
        return f"{int(h):02d}:{int(m):02d}"
    try:
        frac = float(s)
        total_min = round((frac % 1.0) * 1440) % 1440
        return f"{total_min // 60:02d}:{total_min % 60:02d}"
    except ValueError:
        return ""


def read_xlsx_xong_rows(xlsx_path: str):
    rows_out = []
    with zipfile.ZipFile(xlsx_path, "r") as zf:
        shared = []
        if "xl/sharedStrings.xml" in zf.namelist():
            ss_root = ET.fromstring(zf.read("xl/sharedStrings.xml"))
            for si in ss_root.findall("x:si", NS_MAIN):
                shared.append("".join((t.text or "") for t in si.findall(".//x:t", NS_MAIN)))

        wb_root = ET.fromstring(zf.read("xl/workbook.xml"))
        rels_root = ET.fromstring(zf.read("xl/_rels/workbook.xml.rels"))
        rel_map = {r.attrib["Id"]: r.attrib["Target"] for r in rels_root}

        for sheet_el in wb_root.findall(".//x:sheets/x:sheet", NS_MAIN):
            sheet_name = sheet_el.attrib["name"]
            if sheet_name in ("Hướng dẫn", "Tiến độ", "Danh_muc"):
                continue
            target = rel_map[sheet_el.attrib[REL_ATTR]].lstrip("/")
            if not target.startswith("xl/"):
                target = "xl/" + target
            sh_root = ET.fromstring(zf.read(target))

            headers = {}
            for row_el in sh_root.findall(".//x:sheetData/x:row", NS_MAIN):
                r_num = int(row_el.attrib.get("r", "0"))
                vals = {}
                for c_el in row_el.findall("x:c", NS_MAIN):
                    c_idx = col_index(c_el.attrib["r"])
                    c_type = c_el.attrib.get("t", "")
                    v_el = c_el.find("x:v", NS_MAIN)
                    is_el = c_el.find("x:is", NS_MAIN)
                    val = ""
                    if c_type == "s" and v_el is not None and v_el.text is not None:
                        val = shared[int(v_el.text)]
                    elif c_type == "inlineStr" and is_el is not None:
                        val = "".join((t.text or "") for t in is_el.findall(".//x:t", NS_MAIN))
                    elif v_el is not None and v_el.text is not None:
                        val = v_el.text
                    vals[c_idx] = val.strip()

                if r_num == 3:
                    headers = {idx: name for idx, name in vals.items() if name}
                    continue
                if r_num < 4 or not headers:
                    continue
                rec = {headers[idx]: vals.get(idx, "") for idx in headers}
                if rec.get("status") != "Xong":
                    continue
                rec["open_time"] = format_excel_time(rec.get("open_time", ""))
                rec["close_time"] = format_excel_time(rec.get("close_time", ""))
                rec["sheet_dest"] = sheet_name
                rows_out.append(rec)
    return rows_out


def sql_lit(v):
    if v is None or v == "":
        return "NULL"
    if isinstance(v, (int, float)):
        return str(v)
    return "'" + str(v).replace("\\", "\\\\").replace("'", "''") + "'"


def infer_province(sheet_dest: str, address: str) -> str:
    addr_low = (address or "").lower()
    if "quảng nam" in addr_low or "hội an" in addr_low or "duy xuyên" in addr_low:
        return "Quảng Nam"
    return SHEET_TO_PROVINCE.get(sheet_dest, sheet_dest)


def generated_place_id(sheet_dest: str, name: str) -> str:
    digest = hashlib.sha1(f"{sheet_dest}|{name}".encode()).hexdigest()[:8].upper()
    return f"VNT-CURATED-{digest}"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("input_file", help="Path to ticket_hours_7dest.xlsx")
    ap.add_argument("--csv-out", default=os.path.join(os.path.dirname(__file__), "ticket_hours_7dest_xong.csv"))
    ap.add_argument("--sql-out", default=os.path.join(os.path.dirname(_ROOT), "database", "places_ticket_hours_7dest.sql"))
    args = ap.parse_args()

    xong_rows = read_xlsx_xong_rows(args.input_file)
    if not xong_rows:
        raise SystemExit("No rows with status == 'Xong' found.")

    csv_cols = [
        "sheet_dest", "status", "place_id", "name", "address", "place_type",
        "ticket_adult", "ticket_child", "open_time", "close_time", "open_days",
        "visit_minutes", "visit_window", "indoor_outdoor", "sun_view", "dress_code",
        "highlights", "latitude", "longitude", "source_url", "checked_date", "filled_by", "note"
    ]
    with open(args.csv_out, "w", encoding="utf-8", newline="") as cf:
        w = csv.DictWriter(cf, fieldnames=csv_cols)
        w.writeheader()
        for r in xong_rows:
            w.writerow({k: r.get(k, "") for k in csv_cols})

    places = []
    if os.path.exists(PLACES_JSON):
        with open(PLACES_JSON, encoding="utf-8") as pf:
            places = json.load(pf)
    by_id = {p.get("google_place_id"): p for p in places if p.get("google_place_id")}

    sql_lines = [
        "-- Auto-generated from verified 'Xong' rows in ticket_hours Excel (Task A4)",
        "START TRANSACTION;"
    ]
    updated_json = 0
    added_json = 0

    for r in xong_rows:
        pid = r.get("place_id") or generated_place_id(r["sheet_dest"], r["name"])
        ptype = TYPE_VI_TO_CODE.get(r.get("place_type", ""), "ATTRACTION")
        prov = infer_province(r["sheet_dest"], r.get("address", ""))
        ticket = int(float(r["ticket_adult"])) if r.get("ticket_adult", "") != "" else None
        ot, ct = r.get("open_time", ""), r.get("close_time", "")
        oh = f"{ot}-{ct}" if ot and ct else None
        lat = round(float(r["latitude"]), 7) if r.get("latitude", "") != "" else None
        lng = round(float(r["longitude"]), 7) if r.get("longitude", "") != "" else None
        desc = r.get("highlights", "").replace(" | ", ". ").strip() or None

        if r.get("place_id"):
            sets = [f"place_type = {sql_lit(ptype)}"]
            if ticket is not None:
                sets.append(f"ticket_price = {ticket}")
            if oh:
                sets.append(f"opening_hours = {sql_lit(oh)}")
            if lat is not None and lng is not None:
                sets.append(f"latitude = {lat}")
                sets.append(f"longitude = {lng}")
            if desc:
                sets.append(f"description = COALESCE(NULLIF(description, ''), {sql_lit(desc)})")
            sql_lines.append(f"UPDATE places SET {', '.join(sets)} WHERE google_place_id = {sql_lit(pid)};")
        else:
            sql_lines.append(
                "INSERT INTO places (google_place_id, source, name, address, province, place_type, description, "
                "opening_hours, ticket_price, latitude, longitude, business_status) VALUES ("
                f"{sql_lit(pid)}, 'PLACE_DB', {sql_lit(r['name'])}, {sql_lit(r.get('address'))}, "
                f"{sql_lit(prov)}, {sql_lit(ptype)}, {sql_lit(desc)}, {sql_lit(oh)}, "
                f"{sql_lit(ticket)}, {sql_lit(lat)}, {sql_lit(lng)}, 'OPERATIONAL') "
                "ON DUPLICATE KEY UPDATE "
                f"place_type = VALUES(place_type), opening_hours = COALESCE(VALUES(opening_hours), opening_hours), "
                f"ticket_price = COALESCE(VALUES(ticket_price), ticket_price), "
                f"latitude = COALESCE(VALUES(latitude), latitude), longitude = COALESCE(VALUES(longitude), longitude);"
            )

        if pid in by_id:
            p = by_id[pid]
            p["place_type"] = ptype
            if ticket is not None:
                p["ticket_price"] = ticket
            if ot and ct:
                p["open_time"], p["close_time"] = ot, ct
            if lat is not None and lng is not None:
                p["latitude"], p["longitude"] = lat, lng
            if desc and not p.get("summary"):
                p["summary"] = desc
            updated_json += 1
        else:
            entry = {
                "google_place_id": pid,
                "name": r["name"],
                "province": prov,
                "place_type": ptype,
                "address": r.get("address") or prov,
                "summary": desc,
            }
            if ot and ct:
                entry["open_time"], entry["close_time"] = ot, ct
            if ticket is not None:
                entry["ticket_price"] = ticket
            if lat is not None and lng is not None:
                entry["latitude"], entry["longitude"] = lat, lng
            places.append(entry)
            by_id[pid] = entry
            added_json += 1

    if any(r.get("sheet_dest") == "Đà Nẵng – Hội An" for r in xong_rows):
        sql_lines.append("UPDATE places SET business_status = 'CLOSED_TEMPORARILY' WHERE google_place_id = 'VNT-DEST-955';")
    sql_lines.append("COMMIT;\n")
    with open(args.sql_out, "w", encoding="utf-8") as sf:
        sf.write("\n".join(sql_lines))
    if places:
        with open(PLACES_JSON, "w", encoding="utf-8") as pf:
            json.dump(places, pf, ensure_ascii=False, indent=1)

    print(f"Exported {len(xong_rows)} 'Xong' rows -> {args.csv_out}")
    print(f"Generated SQL -> {args.sql_out}")
    print(f"Updated places_import.json: {updated_json} updated, {added_json} added")


if __name__ == "__main__":
    main()
