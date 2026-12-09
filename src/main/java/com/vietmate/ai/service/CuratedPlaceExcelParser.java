package com.vietmate.ai.service;

import com.vietmate.ai.dto.AdminPlaceCreateForm;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Lightweight dependency-free OOXML (.xlsx) parser for VietMate's curated place Excel template.
 * Reads all destination sheets, skips instruction/progress/lookup sheets, parses Excel serial times,
 * and returns normalized rows ready for Admin review before saving to MySQL & Qdrant.
 */
@Service
public class CuratedPlaceExcelParser {

    private static final Set<String> SKIP_SHEETS = Set.of(
            "hướng dẫn", "huong dan", "tiến độ", "tien do", "danh_muc", "danh muc");

    private static final Pattern CELL_REF_COL = Pattern.compile("^([A-Z]+)\\d+$");
    private static final Pattern TIME_HH_MM = Pattern.compile("^([01]?\\d|2[0-3]):([0-5]\\d)(?::\\d{2})?$");

    private static final Map<String, String> SHEET_DEFAULT_PROVINCE = Map.ofEntries(
            Map.entry("đà lạt", "Lâm Đồng"),
            Map.entry("nha trang", "Khánh Hòa"),
            Map.entry("đà nẵng – hội an", "Đà Nẵng"),
            Map.entry("đà nẵng - hội an", "Đà Nẵng"),
            Map.entry("hạ long", "Quảng Ninh"),
            Map.entry("hà nội", "Hà Nội"),
            Map.entry("ninh bình", "Ninh Bình"),
            Map.entry("hà giang", "Hà Giang"),
            Map.entry("sa pa", "Lào Cai"),
            Map.entry("sapa", "Lào Cai"),
            Map.entry("phú quốc", "Kiên Giang"),
            Map.entry("huế", "Huế")
    );

    public record ParsedRow(
            String sheetName,
            int rowNumber,
            String status,
            String placeId,
            AdminPlaceCreateForm form
    ) { }

    public List<ParsedRow> parse(InputStream xlsxStream) throws IOException {
        Map<String, byte[]> entries = readZipEntries(xlsxStream);
        byte[] workbookBytes = entries.get("xl/workbook.xml");
        byte[] relsBytes = entries.get("xl/_rels/workbook.xml.rels");
        if (workbookBytes == null || relsBytes == null) {
            throw new IOException("File không đúng định dạng Excel (.xlsx).");
        }

        List<String> sharedStrings = parseSharedStrings(entries.get("xl/sharedStrings.xml"));
        Map<String, String> relTargets = parseRelationships(relsBytes);
        List<SheetRef> sheets = parseSheets(workbookBytes, relTargets);

        List<ParsedRow> results = new ArrayList<>();
        for (SheetRef sheet : sheets) {
            if (SKIP_SHEETS.contains(sheet.name().trim().toLowerCase(Locale.ROOT))) {
                continue;
            }
            byte[] sheetBytes = entries.get(sheet.entryPath());
            if (sheetBytes == null) {
                continue;
            }
            parseSheetRows(sheet.name(), sheetBytes, sharedStrings, results);
        }
        return results;
    }

    private void parseSheetRows(String sheetName, byte[] sheetBytes, List<String> sharedStrings, List<ParsedRow> out)
            throws IOException {
        Document doc = parseXml(sheetBytes);
        NodeList rowNodes = doc.getElementsByTagNameNS("*", "row");
        Map<String, Integer> colByKey = null;

        for (int i = 0; i < rowNodes.getLength(); i++) {
            Element rowEl = (Element) rowNodes.item(i);
            int rowNum = parseIntAttr(rowEl, "r", i + 1);
            Map<Integer, String> cells = readRowCells(rowEl, sharedStrings);
            if (cells.isEmpty()) {
                continue;
            }

            if (colByKey == null) {
                Map<String, Integer> detected = detectHeaderRow(cells);
                if (detected != null) {
                    colByKey = detected;
                }
                continue;
            }

            // Skip Vietnamese/English sub-header row if row 2 was detected and row 3 is machine keys
            String rawName = cell(cells, colByKey, "name");
            String rawStatus = cell(cells, colByKey, "status");
            if (!StringUtils.hasText(rawName) || "name".equalsIgnoreCase(rawName.trim())
                    || "tên địa điểm".equalsIgnoreCase(rawName.trim())) {
                continue;
            }
            if ("bỏ".equalsIgnoreCase(trim(rawStatus))) {
                continue;
            }

            AdminPlaceCreateForm form = new AdminPlaceCreateForm();
            form.setName(trim(rawName));
            String address = trim(cell(cells, colByKey, "address"));
            form.setAddress(address);
            form.setProvince(inferProvince(sheetName, address));
            form.setPlaceType(trim(cell(cells, colByKey, "place_type")));
            form.setTicketAdult(parseDecimal(cell(cells, colByKey, "ticket_adult")));
            form.setTicketChild(parseDecimal(cell(cells, colByKey, "ticket_child")));
            form.setOpenTime(parseExcelTime(cell(cells, colByKey, "open_time")));
            form.setCloseTime(parseExcelTime(cell(cells, colByKey, "close_time")));
            form.setOpenDays(defaultIfBlank(cell(cells, colByKey, "open_days"), "Hằng ngày"));
            form.setVisitMinutes(defaultIfBlank(cell(cells, colByKey, "visit_minutes"), "1 tiếng 30"));
            form.setVisitWindow(defaultIfBlank(cell(cells, colByKey, "visit_window"), "Ban ngày"));
            form.setIndoorOutdoor(defaultIfBlank(cell(cells, colByKey, "indoor_outdoor"), "Ngoài trời"));
            form.setSunView(trim(cell(cells, colByKey, "sun_view")));
            form.setDressCode(defaultIfBlank(cell(cells, colByKey, "dress_code"), "Không"));
            form.setHighlights(trim(cell(cells, colByKey, "highlights")));
            form.setLatitude(parseDecimal(cell(cells, colByKey, "latitude")));
            form.setLongitude(parseDecimal(cell(cells, colByKey, "longitude")));
            form.setSourceUrl(trim(cell(cells, colByKey, "source_url")));
            form.setNote(trim(cell(cells, colByKey, "note")));
            form.setSyncNow(true);

            out.add(new ParsedRow(
                    sheetName,
                    rowNum,
                    defaultIfBlank(rawStatus, "Chưa làm"),
                    trim(cell(cells, colByKey, "place_id")),
                    form
            ));
        }
    }

    private Map<String, Integer> detectHeaderRow(Map<Integer, String> cells) {
        Map<String, Integer> map = new HashMap<>();
        for (Map.Entry<Integer, String> e : cells.entrySet()) {
            String v = e.getValue() == null ? "" : e.getValue().trim().toLowerCase(Locale.ROOT);
            switch (v) {
                case "status", "trạng thái" -> map.put("status", e.getKey());
                case "place_id", "mã địa điểm" -> map.put("place_id", e.getKey());
                case "name", "tên địa điểm" -> map.put("name", e.getKey());
                case "address", "địa chỉ" -> map.put("address", e.getKey());
                case "place_type", "loại địa điểm" -> map.put("place_type", e.getKey());
                case "ticket_adult", "giá vé người lớn (đ)" -> map.put("ticket_adult", e.getKey());
                case "ticket_child", "giá vé trẻ em (đ)" -> map.put("ticket_child", e.getKey());
                case "open_time", "giờ mở cửa" -> map.put("open_time", e.getKey());
                case "close_time", "giờ đóng cửa" -> map.put("close_time", e.getKey());
                case "open_days", "ngày mở cửa" -> map.put("open_days", e.getKey());
                case "visit_minutes", "thời gian tham quan" -> map.put("visit_minutes", e.getKey());
                case "visit_window", "nên đi lúc nào" -> map.put("visit_window", e.getKey());
                case "indoor_outdoor", "trong nhà / ngoài trời" -> map.put("indoor_outdoor", e.getKey());
                case "sun_view", "ngắm bình minh / hoàng hôn" -> map.put("sun_view", e.getKey());
                case "dress_code", "cần mặc kín đáo" -> map.put("dress_code", e.getKey());
                case "highlights", "điểm nổi bật" -> map.put("highlights", e.getKey());
                case "latitude", "vĩ độ", "vĩ độ (google maps)", "vĩ độ (chỉ điểm mới)" -> map.put("latitude", e.getKey());
                case "longitude", "kinh độ", "kinh độ (google maps)", "kinh độ (chỉ điểm mới)" -> map.put("longitude", e.getKey());
                case "source_url", "link nguồn" -> map.put("source_url", e.getKey());
                case "note", "ghi chú" -> map.put("note", e.getKey());
                default -> {
                    if (v.startsWith("vĩ độ")) map.put("latitude", e.getKey());
                    else if (v.startsWith("kinh độ")) map.put("longitude", e.getKey());
                }
            }
        }
        return (map.containsKey("name") && map.containsKey("address")) ? map : null;
    }

    static String inferProvince(String sheetName, String address) {
        if (StringUtils.hasText(address)) {
            String[] parts = address.split(",");
            for (int i = parts.length - 1; i >= 0; i--) {
                String seg = parts[i].trim();
                if (seg.isEmpty()) continue;
                String cleaned = seg
                        .replaceFirst("(?i)^tỉnh\\s+", "")
                        .replaceFirst("(?i)^thành phố\\s+", "")
                        .replaceFirst("(?i)^tp\\.?\\s*", "")
                        .trim();
                if (!cleaned.isEmpty()) {
                    if ("thừa thiên huế".equalsIgnoreCase(cleaned)) {
                        return "Huế";
                    }
                    if ("khánh hoà".equalsIgnoreCase(cleaned)) {
                        return "Khánh Hòa";
                    }
                    return cleaned;
                }
            }
        }
        String key = sheetName == null ? "" : sheetName.trim().toLowerCase(Locale.ROOT);
        return SHEET_DEFAULT_PROVINCE.getOrDefault(key, sheetName == null ? "" : sheetName.trim());
    }

    static String parseExcelTime(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String s = raw.trim();
        Matcher m = TIME_HH_MM.matcher(s);
        if (m.matches()) {
            int h = Integer.parseInt(m.group(1));
            int min = Integer.parseInt(m.group(2));
            return String.format("%02d:%02d", h, min);
        }
        try {
            double fraction = Double.parseDouble(s);
            if (fraction >= 0.0 && fraction < 1.0) {
                int totalMinutes = (int) Math.round(fraction * 24.0 * 60.0);
                if (totalMinutes >= 24 * 60) {
                    totalMinutes = 23 * 60 + 59;
                }
                return String.format("%02d:%02d", totalMinutes / 60, totalMinutes % 60);
            }
        } catch (NumberFormatException ignored) {
        }
        return s;
    }

    private static BigDecimal parseDecimal(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String cleaned = raw.trim().replace(",", "");
        try {
            return new BigDecimal(cleaned);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static Map<String, byte[]> readZipEntries(InputStream in) throws IOException {
        Map<String, byte[]> entries = new HashMap<>();
        try (ZipInputStream zis = new ZipInputStream(in)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (!entry.isDirectory()) {
                    entries.put(entry.getName().replace('\\', '/'), zis.readAllBytes());
                }
            }
        }
        return entries;
    }

    private static List<String> parseSharedStrings(byte[] bytes) throws IOException {
        if (bytes == null) {
            return List.of();
        }
        Document doc = parseXml(bytes);
        NodeList sis = doc.getElementsByTagNameNS("*", "si");
        List<String> list = new ArrayList<>(sis.getLength());
        for (int i = 0; i < sis.getLength(); i++) {
            Element si = (Element) sis.item(i);
            NodeList ts = si.getElementsByTagNameNS("*", "t");
            StringBuilder sb = new StringBuilder();
            for (int j = 0; j < ts.getLength(); j++) {
                sb.append(ts.item(j).getTextContent());
            }
            list.add(sb.toString());
        }
        return list;
    }

    private static Map<String, String> parseRelationships(byte[] bytes) throws IOException {
        Document doc = parseXml(bytes);
        NodeList rels = doc.getElementsByTagNameNS("*", "Relationship");
        Map<String, String> map = new HashMap<>();
        for (int i = 0; i < rels.getLength(); i++) {
            Element el = (Element) rels.item(i);
            String id = el.getAttribute("Id");
            String target = el.getAttribute("Target");
            if (StringUtils.hasText(id) && StringUtils.hasText(target)) {
                String normalized = target.startsWith("/") ? target.substring(1)
                        : (target.startsWith("xl/") ? target : "xl/" + target);
                map.put(id, normalized);
            }
        }
        return map;
    }

    private static List<SheetRef> parseSheets(byte[] workbookBytes, Map<String, String> relTargets) throws IOException {
        Document doc = parseXml(workbookBytes);
        NodeList sheets = doc.getElementsByTagNameNS("*", "sheet");
        List<SheetRef> list = new ArrayList<>();
        for (int i = 0; i < sheets.getLength(); i++) {
            Element el = (Element) sheets.item(i);
            String name = el.getAttribute("name");
            String state = el.getAttribute("state");
            if ("hidden".equalsIgnoreCase(state) || "veryHidden".equalsIgnoreCase(state)) {
                continue;
            }
            String rid = el.getAttributeNS("http://schemas.openxmlformats.org/officeDocument/2006/relationships", "id");
            if (!StringUtils.hasText(rid)) {
                rid = el.getAttribute("r:id");
            }
            String target = relTargets.get(rid);
            if (StringUtils.hasText(name) && StringUtils.hasText(target)) {
                list.add(new SheetRef(name, target));
            }
        }
        return list;
    }

    private static Map<Integer, String> readRowCells(Element rowEl, List<String> sharedStrings) {
        Map<Integer, String> cells = new LinkedHashMap<>();
        NodeList children = rowEl.getChildNodes();
        int fallbackCol = 0;
        for (int i = 0; i < children.getLength(); i++) {
            Node n = children.item(i);
            if (!(n instanceof Element c) || !"c".equals(c.getLocalName())) {
                continue;
            }
            int colIdx = columnIndex(c.getAttribute("r"), fallbackCol);
            fallbackCol = colIdx + 1;
            String val = readCellValue(c, sharedStrings);
            if (StringUtils.hasText(val)) {
                cells.put(colIdx, val);
            }
        }
        return cells;
    }

    private static String readCellValue(Element c, List<String> sharedStrings) {
        String type = c.getAttribute("t");
        if ("inlineStr".equals(type)) {
            NodeList ts = c.getElementsByTagNameNS("*", "t");
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < ts.getLength(); i++) {
                sb.append(ts.item(i).getTextContent());
            }
            return sb.toString();
        }
        NodeList vs = c.getElementsByTagNameNS("*", "v");
        if (vs.getLength() == 0) {
            return null;
        }
        String raw = vs.item(0).getTextContent();
        if ("s".equals(type)) {
            try {
                int idx = Integer.parseInt(raw.trim());
                return (idx >= 0 && idx < sharedStrings.size()) ? sharedStrings.get(idx) : null;
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return raw;
    }

    private static int columnIndex(String ref, int fallback) {
        if (!StringUtils.hasText(ref)) {
            return fallback;
        }
        Matcher m = CELL_REF_COL.matcher(ref.trim().toUpperCase(Locale.ROOT));
        if (!m.matches()) {
            return fallback;
        }
        String letters = m.group(1);
        int col = 0;
        for (int i = 0; i < letters.length(); i++) {
            col = col * 26 + (letters.charAt(i) - 'A' + 1);
        }
        return col - 1;
    }

    private static Document parseXml(byte[] bytes) throws IOException {
        try {
            DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
            dbf.setNamespaceAware(true);
            dbf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            dbf.setFeature("http://xml.org/sax/features/external-general-entities", false);
            dbf.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            DocumentBuilder db = dbf.newDocumentBuilder();
            return db.parse(new ByteArrayInputStream(bytes));
        } catch (Exception e) {
            throw new IOException("Không thể đọc nội dung XML trong file Excel: " + e.getMessage(), e);
        }
    }

    private static int parseIntAttr(Element el, String attr, int fallback) {
        String v = el.getAttribute(attr);
        if (!StringUtils.hasText(v)) return fallback;
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static String cell(Map<Integer, String> cells, Map<String, Integer> colByKey, String key) {
        Integer idx = colByKey.get(key);
        return idx == null ? null : cells.get(idx);
    }

    private static String trim(String s) {
        return s == null ? null : s.trim();
    }

    private static String defaultIfBlank(String s, String def) {
        return StringUtils.hasText(s) ? s.trim() : def;
    }

    private record SheetRef(String name, String entryPath) { }
}
