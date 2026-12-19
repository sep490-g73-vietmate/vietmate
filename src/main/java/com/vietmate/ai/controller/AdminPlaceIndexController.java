package com.vietmate.ai.controller;

import com.vietmate.ai.dto.AdminPlaceCreateForm;
import com.vietmate.ai.dto.PlaceSearchResult;
import com.vietmate.ai.service.CuratedPlaceExcelParser;
import com.vietmate.ai.service.PlaceEmbeddingService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Admin UI and status endpoints for reindexing PLACE_DB records from MySQL into Qdrant.
 * Protected under /admin/** (ROLE_ADMIN in SecurityConfig) plus @PreAuthorize defense-in-depth.
 */
@Controller
@RequestMapping("/admin/places-index")
@PreAuthorize("hasRole('ADMIN')")
public class AdminPlaceIndexController {

    static final String DEFAULT_RECREATE_CONFIRM_KEY = "RECREATE_INDEX";

    private static final Pattern TIME_HH_MM = Pattern.compile("^([01]?\\d|2[0-3]):([0-5]\\d)$");

    /** Mapping from Excel template Danh_muc labels (and DB codes) to places.place_type codes. */
    private static final Map<String, String> PLACE_TYPE_MAP = Map.ofEntries(
            Map.entry("thiên nhiên", "NATURE"),
            Map.entry("nature", "NATURE"),
            Map.entry("biển", "BEACH"),
            Map.entry("beach", "BEACH"),
            Map.entry("di tích lịch sử", "HISTORIC_SITE"),
            Map.entry("historic_site", "HISTORIC_SITE"),
            Map.entry("văn hóa", "CULTURE"),
            Map.entry("culture", "CULTURE"),
            Map.entry("bảo tàng", "MUSEUM"),
            Map.entry("museum", "MUSEUM"),
            Map.entry("tâm linh (chùa, đền)", "RELIGIOUS_SITE"),
            Map.entry("religious_site", "RELIGIOUS_SITE"),
            Map.entry("công viên", "PARK"),
            Map.entry("park", "PARK"),
            Map.entry("chợ", "MARKET"),
            Map.entry("market", "MARKET"),
            Map.entry("khu du lịch", "TOURIST_AREA"),
            Map.entry("tourist_area", "TOURIST_AREA"),
            Map.entry("điểm tham quan khác", "ATTRACTION"),
            Map.entry("attraction", "ATTRACTION"),
            Map.entry("thể thao", "SPORTS"),
            Map.entry("sports", "SPORTS")
    );

    private final PlaceEmbeddingService placeService;
    private final JdbcTemplate jdbc;
    private final CuratedPlaceExcelParser excelParser;
    private final String recreateConfirmKey;

    @Autowired
    public AdminPlaceIndexController(
            PlaceEmbeddingService placeService,
            JdbcTemplate jdbc,
            CuratedPlaceExcelParser excelParser,
            @Value("${vietmate.ai.reindex-confirm-key:${AI_REINDEX_CONFIRM_KEY:RECREATE_INDEX}}") String recreateConfirmKey) {
        this.placeService = placeService;
        this.jdbc = jdbc;
        this.excelParser = excelParser != null ? excelParser : new CuratedPlaceExcelParser();
        this.recreateConfirmKey = StringUtils.hasText(recreateConfirmKey)
                ? recreateConfirmKey.trim()
                : DEFAULT_RECREATE_CONFIRM_KEY;
    }

    public AdminPlaceIndexController(PlaceEmbeddingService placeService, JdbcTemplate jdbc, String recreateConfirmKey) {
        this(placeService, jdbc, new CuratedPlaceExcelParser(), recreateConfirmKey);
    }

    public AdminPlaceIndexController(PlaceEmbeddingService placeService, JdbcTemplate jdbc) {
        this(placeService, jdbc, new CuratedPlaceExcelParser(), DEFAULT_RECREATE_CONFIRM_KEY);
    }

    @GetMapping
    public String page(@RequestParam(defaultValue = "0") int page,
                       @RequestParam(defaultValue = "10") int size,
                       Model model) {
        IndexStats stats = loadStats();
        ProvincePage provincePage = paginateProvinces(page, size);

        model.addAttribute("active", "place-index");
        model.addAttribute("collection", placeService.collection());
        model.addAttribute("qdrantWriteEnabled", placeService.isWriteEnabled());
        model.addAttribute("pendingDeleteCount", placeService.pendingDeleteCount());
        model.addAttribute("maxAutoDelete", placeService.maxAutoDelete());
        model.addAttribute("running", placeService.isRunning());
        model.addAttribute("progress", placeService.progressMessage());
        model.addAttribute("totalPlaces", stats.totalPlaces());
        model.addAttribute("qdrantPoints", stats.qdrantPoints());
        model.addAttribute("dbIndexedPlaces", stats.dbIndexedPlaces());
        model.addAttribute("missingPlaces", stats.missingPlaces());
        model.addAttribute("provinces", provincePage.items());
        model.addAttribute("totalProvinces", provincePage.totalProvinces());
        model.addAttribute("page", provincePage.page());
        model.addAttribute("size", provincePage.size());
        model.addAttribute("totalPages", provincePage.totalPages());
        model.addAttribute("fromIndex", provincePage.fromIndex());
        model.addAttribute("toIndex", provincePage.toIndex());
        model.addAttribute("provinceOptions", provincePage.allProvinceNames());
        model.addAttribute("usingDefaultConfirmKey", DEFAULT_RECREATE_CONFIRM_KEY.equals(recreateConfirmKey));
        return "admin/place-index";
    }

    private ProvincePage paginateProvinces(int page, int size) {
        List<Map<String, Object>> allProvinces = loadProvinceSummary();
        int totalProvinces = allProvinces.size();
        int effectiveSize = normalizePageSize(size, totalProvinces);
        int totalPages = Math.max(1, (int) Math.ceil((double) totalProvinces / effectiveSize));
        int currentPage = Math.min(Math.max(page, 0), totalPages - 1);
        List<Map<String, Object>> pageItems;
        int fromIdx = 0;
        int toIdx = totalProvinces;
        if (totalProvinces == 0) {
            pageItems = allProvinces;
        } else {
            fromIdx = currentPage * effectiveSize;
            toIdx = Math.min(fromIdx + effectiveSize, totalProvinces);
            pageItems = allProvinces.subList(fromIdx, toIdx);
        }
        List<String> allNames = allProvinces.stream()
                .map(r -> r.get("province") == null ? "" : String.valueOf(r.get("province")))
                .filter(s -> !s.isBlank() && !s.startsWith("("))
                .toList();
        return new ProvincePage(
                pageItems,
                allNames,
                totalProvinces,
                currentPage,
                effectiveSize,
                totalPages,
                totalProvinces == 0 ? 0 : fromIdx + 1,
                toIdx);
    }

    private static int normalizePageSize(int size, int totalProvinces) {
        if (size <= 0) {
            return 10;
        }
        int maxAllowed = Math.max(100, totalProvinces);
        return Math.min(size, maxAllowed);
    }

    @PostMapping("/reindex")
    public String reindexForm(@RequestParam(defaultValue = "false") boolean recreate,
                              @RequestParam(required = false) String confirmKey,
                              @RequestParam(defaultValue = "false") boolean confirmBulkDelete,
                              RedirectAttributes ra) {
        if (!placeService.isWriteEnabled()) {
            ra.addFlashAttribute("errorMessage", com.vietmate.ai.service.QdrantClient.WRITE_DISABLED_MESSAGE);
            return "redirect:/admin/places-index";
        }
        if (recreate && !isValidConfirmKey(confirmKey)) {
            ra.addFlashAttribute("errorMessage",
                    "Mã xác nhận không đúng. Vui lòng nhập đúng khóa xác nhận để xóa và xây lại toàn bộ chỉ mục.");
            return "redirect:/admin/places-index";
        }
        boolean started = confirmBulkDelete
                ? placeService.startAsyncIndex(recreate, true)
                : placeService.startAsyncIndex(recreate);
        if (started) {
            ra.addFlashAttribute("successMessage", recreate
                    ? "Đã bắt đầu xây lại toàn bộ chỉ mục địa điểm AI (Recreate) chạy nền."
                    : "Đã bắt đầu đồng bộ các địa điểm mới / thay đổi lên Qdrant chạy nền.");
        } else {
            ra.addFlashAttribute("errorMessage", "Một tiến trình đồng bộ chỉ mục đang chạy. Vui lòng đợi hoàn tất.");
        }
        return "redirect:/admin/places-index";
    }

    public String reindexForm(boolean recreate, String confirmKey, RedirectAttributes ra) {
        return reindexForm(recreate, confirmKey, false, ra);
    }

    @PostMapping("/start")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> startAsync(@RequestParam(defaultValue = "false") boolean recreate,
                                                          @RequestParam(required = false) String confirmKey,
                                                          @RequestParam(defaultValue = "false") boolean confirmBulkDelete) {
        if (!placeService.isWriteEnabled()) {
            Map<String, Object> err = statusPayload();
            err.put("startedNewRun", false);
            err.put("error", com.vietmate.ai.service.QdrantClient.WRITE_DISABLED_MESSAGE);
            return ResponseEntity.status(403).body(err);
        }
        if (recreate && !isValidConfirmKey(confirmKey)) {
            Map<String, Object> err = statusPayload();
            err.put("startedNewRun", false);
            err.put("error", "Mã xác nhận không đúng. Vui lòng nhập đúng khóa xác nhận để xóa và xây lại toàn bộ chỉ mục.");
            return ResponseEntity.badRequest().body(err);
        }
        boolean started = confirmBulkDelete
                ? placeService.startAsyncIndex(recreate, true)
                : placeService.startAsyncIndex(recreate);
        Map<String, Object> body = statusPayload();
        body.put("startedNewRun", started);
        return ResponseEntity.ok(body);
    }

    public ResponseEntity<Map<String, Object>> startAsync(boolean recreate, String confirmKey) {
        return startAsync(recreate, confirmKey, false);
    }

    private boolean isValidConfirmKey(String provided) {
        if (!StringUtils.hasText(provided)) {
            return false;
        }
        return MessageDigest.isEqual(
                provided.trim().getBytes(StandardCharsets.UTF_8),
                recreateConfirmKey.getBytes(StandardCharsets.UTF_8));
    }

    @GetMapping("/status")
    @ResponseBody
    public Map<String, Object> status(@RequestParam(defaultValue = "0") int page,
                                      @RequestParam(defaultValue = "10") int size) {
        Map<String, Object> body = statusPayload();
        body.put("provinces", paginateProvinces(page, size).items());
        return body;
    }

    @GetMapping("/search")
    @ResponseBody
    public List<PlaceSearchResult> search(@RequestParam String q,
                                          @RequestParam(required = false) String province,
                                          @RequestParam(defaultValue = "5") int limit) {
        int safeLimit = Math.min(Math.max(limit, 1), 20);
        return placeService.search(q, province, safeLimit, PlaceEmbeddingService.DEFAULT_MIN_SCORE, false);
    }

    @PostMapping("/places")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> createPlace(@ModelAttribute AdminPlaceCreateForm form) {
        if (jdbc == null) {
            return ResponseEntity.internalServerError().body(Map.of("error", "Không thể kết nối cơ sở dữ liệu."));
        }
        String name = trimToNull(form.getName());
        String province = trimToNull(form.getProvince());
        String address = trimToNull(form.getAddress());
        String placeType = normalizePlaceType(form.getPlaceType());
        String highlights = trimToNull(form.getHighlights());

        if (name == null) {
            return badRequest("Vui lòng nhập tên địa điểm.");
        }
        if (province == null) {
            return badRequest("Vui lòng nhập tỉnh / thành phố.");
        }
        if (address == null) {
            return badRequest("Vui lòng nhập địa chỉ địa điểm.");
        }
        if (placeType == null) {
            return badRequest("Vui lòng chọn loại địa điểm hợp lệ.");
        }
        if (highlights == null) {
            return badRequest("Vui lòng nhập điểm nổi bật.");
        }
        if (form.getLatitude() == null || form.getLongitude() == null) {
            return badRequest("Vui lòng nhập đầy đủ vĩ độ và kinh độ (lấy trên Google Maps).");
        }
        double lat = form.getLatitude().doubleValue();
        double lng = form.getLongitude().doubleValue();
        if (lat < -90.0 || lat > 90.0 || lng < -180.0 || lng > 180.0) {
            return badRequest("Vĩ độ phải trong [-90, 90] và kinh độ trong [-180, 180].");
        }
        if (form.getTicketAdult() != null && form.getTicketAdult().signum() < 0) {
            return badRequest("Giá vé người lớn không được âm.");
        }
        if (form.getTicketChild() != null && form.getTicketChild().signum() < 0) {
            return badRequest("Giá vé trẻ em không được âm.");
        }

        String openTime = normalizeTime(form.getOpenTime());
        String closeTime = normalizeTime(form.getCloseTime());
        boolean hasOpen = StringUtils.hasText(form.getOpenTime());
        boolean hasClose = StringUtils.hasText(form.getCloseTime());
        if (hasOpen && openTime == null) {
            return badRequest("Giờ mở cửa phải theo định dạng HH:mm (ví dụ 07:30).");
        }
        if (hasClose && closeTime == null) {
            return badRequest("Giờ đóng cửa phải theo định dạng HH:mm (ví dụ 17:00).");
        }
        if (hasOpen != hasClose) {
            return badRequest("Vui lòng nhập đủ cả giờ mở cửa và giờ đóng cửa (hoặc để trống cả hai).");
        }
        String openingHours = (openTime != null && closeTime != null) ? (openTime + "-" + closeTime) : null;

        Integer dupCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM places WHERE source = 'PLACE_DB' AND LOWER(TRIM(name)) = LOWER(?) AND LOWER(TRIM(province)) = LOWER(?)",
                Integer.class, name, province);
        if (dupCount != null && dupCount > 0) {
            return badRequest("Địa điểm \"" + name + "\" tại " + province + " đã tồn tại trong cơ sở dữ liệu.");
        }

        String googlePlaceId = "VNT-CURATED-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
        String description = buildCuratedDescription(form);

        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO places (
                        google_place_id, source, name, address, province, place_type,
                        description, opening_hours, ticket_price, latitude, longitude, business_status
                    ) VALUES (?, 'PLACE_DB', ?, ?, ?, ?, ?, ?, ?, ?, ?, 'OPERATIONAL')
                    """, Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, googlePlaceId);
            ps.setString(2, truncate(name, 200));
            ps.setString(3, truncate(address, 300));
            ps.setString(4, truncate(province, 100));
            ps.setString(5, placeType);
            ps.setString(6, description);
            if (openingHours != null) {
                ps.setString(7, openingHours);
            } else {
                ps.setNull(7, Types.VARCHAR);
            }
            if (form.getTicketAdult() != null) {
                ps.setBigDecimal(8, form.getTicketAdult());
            } else {
                ps.setNull(8, Types.DECIMAL);
            }
            ps.setBigDecimal(9, form.getLatitude());
            ps.setBigDecimal(10, form.getLongitude());
            return ps;
        }, keyHolder);

        Number generatedId = keyHolder.getKey();
        long newId = generatedId != null ? generatedId.longValue() : -1L;

        boolean indexed = false;
        String syncWarning = null;
        if (form.isSyncNow() && newId > 0) {
            if (!placeService.isWriteEnabled()) {
                syncWarning = "Đã lưu vào cơ sở dữ liệu. " + com.vietmate.ai.service.QdrantClient.WRITE_DISABLED_MESSAGE + ".";
            } else {
                try {
                    indexed = placeService.indexSinglePlace(newId);
                } catch (Exception e) {
                    syncWarning = "Đã lưu vào DB nhưng chưa đồng bộ được lên Qdrant: " + e.getMessage();
                }
            }
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", newId);
        body.put("googlePlaceId", googlePlaceId);
        body.put("name", name);
        body.put("province", province);
        body.put("placeType", placeType);
        body.put("indexed", indexed);
        if (syncWarning != null) {
            body.put("warning", syncWarning);
        }
        return ResponseEntity.ok(body);
    }

    @PostMapping("/import-excel")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> previewExcel(@RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            return badRequest("Vui lòng chọn file Excel (.xlsx).");
        }
        String origName = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
        if (!origName.endsWith(".xlsx")) {
            return badRequest("Chỉ hỗ trợ file định dạng .xlsx.");
        }
        try {
            List<CuratedPlaceExcelParser.ParsedRow> parsed = excelParser.parse(file.getInputStream());
            Set<String> existingIds = new HashSet<>();
            Set<String> existingNameProvs = new HashSet<>();
            loadExistingKeys(existingIds, existingNameProvs);

            Set<String> sheets = new LinkedHashSet<>();
            List<Map<String, Object>> previewRows = new ArrayList<>(parsed.size());
            int readyCount = 0;
            int missingCount = 0;
            int dupCount = 0;

            for (CuratedPlaceExcelParser.ParsedRow pr : parsed) {
                sheets.add(pr.sheetName());
                AdminPlaceCreateForm f = pr.form();
                String normalizedType = normalizePlaceType(f.getPlaceType());
                boolean duplicate = (StringUtils.hasText(pr.placeId()) && existingIds.contains(pr.placeId().trim().toLowerCase(Locale.ROOT)))
                        || (StringUtils.hasText(f.getName()) && StringUtils.hasText(f.getProvince())
                        && existingNameProvs.contains(nameProvKey(f.getName(), f.getProvince())));

                List<String> missingFields = detectMissingFields(f, normalizedType);
                if (duplicate) {
                    dupCount++;
                } else if (!missingFields.isEmpty()) {
                    missingCount++;
                } else {
                    readyCount++;
                }

                Map<String, Object> item = new LinkedHashMap<>();
                item.put("sheetName", pr.sheetName());
                item.put("rowNumber", pr.rowNumber());
                item.put("status", pr.status());
                item.put("placeId", pr.placeId());
                item.put("name", f.getName());
                item.put("province", f.getProvince());
                item.put("address", f.getAddress());
                item.put("placeType", normalizedType != null ? normalizedType : "");
                item.put("ticketAdult", f.getTicketAdult());
                item.put("ticketChild", f.getTicketChild());
                item.put("openTime", f.getOpenTime());
                item.put("closeTime", f.getCloseTime());
                item.put("openDays", f.getOpenDays());
                item.put("visitMinutes", f.getVisitMinutes());
                item.put("visitWindow", f.getVisitWindow());
                item.put("indoorOutdoor", f.getIndoorOutdoor());
                item.put("sunView", f.getSunView());
                item.put("dressCode", f.getDressCode());
                item.put("highlights", f.getHighlights());
                item.put("latitude", f.getLatitude());
                item.put("longitude", f.getLongitude());
                item.put("sourceUrl", f.getSourceUrl());
                item.put("note", f.getNote());
                item.put("duplicate", duplicate);
                item.put("missingFields", missingFields);
                previewRows.add(item);
            }

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("fileName", file.getOriginalFilename());
            body.put("totalRows", previewRows.size());
            body.put("readyCount", readyCount);
            body.put("missingCount", missingCount);
            body.put("duplicateCount", dupCount);
            body.put("sheets", List.copyOf(sheets));
            body.put("rows", previewRows);
            return ResponseEntity.ok(body);
        } catch (Exception e) {
            return badRequest("Không thể đọc file Excel: " + e.getMessage());
        }
    }

    @PostMapping("/places/batch")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> createPlacesBatch(@RequestBody BatchCreateRequest req) {
        if (jdbc == null) {
            return ResponseEntity.internalServerError().body(Map.of("error", "Không thể kết nối cơ sở dữ liệu."));
        }
        if (req == null || req.places() == null || req.places().isEmpty()) {
            return badRequest("Chưa chọn địa điểm nào để lưu.");
        }

        List<Long> insertedIds = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        int skippedDup = 0;

        for (int i = 0; i < req.places().size(); i++) {
            AdminPlaceCreateForm form = req.places().get(i);
            String label = StringUtils.hasText(form.getName()) ? form.getName().trim() : ("Dòng #" + (i + 1));
            String err = validatePlaceForm(form);
            if (err != null) {
                errors.add(label + ": " + err);
                continue;
            }
            String name = form.getName().trim();
            String province = form.getProvince().trim();
            Integer dupCount = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM places WHERE source = 'PLACE_DB' AND LOWER(TRIM(name)) = LOWER(?) AND LOWER(TRIM(province)) = LOWER(?)",
                    Integer.class, name, province);
            if (dupCount != null && dupCount > 0) {
                skippedDup++;
                continue;
            }
            String placeType = normalizePlaceType(form.getPlaceType());
            String openTime = normalizeTime(form.getOpenTime());
            String closeTime = normalizeTime(form.getCloseTime());
            String openingHours = (openTime != null && closeTime != null) ? (openTime + "-" + closeTime) : null;
            String googlePlaceId = "VNT-CURATED-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
            String description = buildCuratedDescription(form);

            KeyHolder keyHolder = new GeneratedKeyHolder();
            jdbc.update(con -> {
                PreparedStatement ps = con.prepareStatement("""
                        INSERT INTO places (
                            google_place_id, source, name, address, province, place_type,
                            description, opening_hours, ticket_price, latitude, longitude, business_status
                        ) VALUES (?, 'PLACE_DB', ?, ?, ?, ?, ?, ?, ?, ?, ?, 'OPERATIONAL')
                        """, Statement.RETURN_GENERATED_KEYS);
                ps.setString(1, googlePlaceId);
                ps.setString(2, truncate(name, 200));
                ps.setString(3, truncate(form.getAddress().trim(), 300));
                ps.setString(4, truncate(province, 100));
                ps.setString(5, placeType);
                ps.setString(6, description);
                if (openingHours != null) {
                    ps.setString(7, openingHours);
                } else {
                    ps.setNull(7, Types.VARCHAR);
                }
                if (form.getTicketAdult() != null) {
                    ps.setBigDecimal(8, form.getTicketAdult());
                } else {
                    ps.setNull(8, Types.DECIMAL);
                }
                ps.setBigDecimal(9, form.getLatitude());
                ps.setBigDecimal(10, form.getLongitude());
                return ps;
            }, keyHolder);
            Number key = keyHolder.getKey();
            if (key != null) {
                insertedIds.add(key.longValue());
            }
        }

        int indexedNow = 0;
        boolean startedBackgroundSync = false;
        if (req.syncNow() && !insertedIds.isEmpty()) {
            if (!placeService.isWriteEnabled()) {
                errors.add(com.vietmate.ai.service.QdrantClient.WRITE_DISABLED_MESSAGE + " (đã lưu địa điểm vào DB cục bộ).");
            } else if (insertedIds.size() <= 5) {
                for (Long id : insertedIds) {
                    try {
                        if (placeService.indexSinglePlace(id)) {
                            indexedNow++;
                        }
                    } catch (Exception e) {
                        errors.add("Đồng bộ vector thất bại cho ID " + id + ": " + e.getMessage());
                    }
                }
            } else {
                startedBackgroundSync = placeService.startAsyncIndex(false);
            }
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("inserted", insertedIds.size());
        body.put("skippedDuplicates", skippedDup);
        body.put("indexedNow", indexedNow);
        body.put("startedBackgroundSync", startedBackgroundSync);
        body.put("errors", errors);
        return ResponseEntity.ok(body);
    }

    private void loadExistingKeys(Set<String> existingIds, Set<String> existingNameProvs) {
        if (jdbc == null) return;
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT google_place_id, name, province FROM places WHERE source = 'PLACE_DB'");
            for (Map<String, Object> r : rows) {
                Object gid = r.get("google_place_id");
                if (gid != null && StringUtils.hasText(String.valueOf(gid))) {
                    existingIds.add(String.valueOf(gid).trim().toLowerCase(Locale.ROOT));
                }
                Object n = r.get("name");
                Object p = r.get("province");
                if (n != null && p != null) {
                    existingNameProvs.add(nameProvKey(String.valueOf(n), String.valueOf(p)));
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static String nameProvKey(String name, String province) {
        return name.trim().toLowerCase(Locale.ROOT) + "||" + province.trim().toLowerCase(Locale.ROOT);
    }

    private static List<String> detectMissingFields(AdminPlaceCreateForm f, String normalizedType) {
        List<String> missing = new ArrayList<>();
        if (!StringUtils.hasText(f.getName())) missing.add("name");
        if (!StringUtils.hasText(f.getProvince())) missing.add("province");
        if (!StringUtils.hasText(f.getAddress())) missing.add("address");
        if (normalizedType == null) missing.add("placeType");
        if (!StringUtils.hasText(f.getHighlights())) missing.add("highlights");
        if (f.getLatitude() == null) missing.add("latitude");
        if (f.getLongitude() == null) missing.add("longitude");
        return missing;
    }

    private static String validatePlaceForm(AdminPlaceCreateForm form) {
        if (!StringUtils.hasText(form.getName())) return "Thiếu tên địa điểm";
        if (!StringUtils.hasText(form.getProvince())) return "Thiếu tỉnh";
        if (!StringUtils.hasText(form.getAddress())) return "Thiếu địa chỉ";
        if (normalizePlaceType(form.getPlaceType()) == null) return "Loại địa điểm không hợp lệ";
        if (!StringUtils.hasText(form.getHighlights())) return "Thiếu điểm nổi bật";
        if (form.getLatitude() == null || form.getLongitude() == null) return "Thiếu vĩ độ hoặc kinh độ";
        double lat = form.getLatitude().doubleValue();
        double lng = form.getLongitude().doubleValue();
        if (lat < -90.0 || lat > 90.0 || lng < -180.0 || lng > 180.0) return "Tọa độ không hợp lệ";
        if (form.getTicketAdult() != null && form.getTicketAdult().signum() < 0) return "Giá vé người lớn âm";
        if (form.getTicketChild() != null && form.getTicketChild().signum() < 0) return "Giá vé trẻ em âm";
        boolean hasOpen = StringUtils.hasText(form.getOpenTime());
        boolean hasClose = StringUtils.hasText(form.getCloseTime());
        if (hasOpen && normalizeTime(form.getOpenTime()) == null) return "Giờ mở cửa sai định dạng HH:mm";
        if (hasClose && normalizeTime(form.getCloseTime()) == null) return "Giờ đóng cửa sai định dạng HH:mm";
        if (hasOpen != hasClose) return "Cần nhập đủ cả giờ mở cửa và giờ đóng cửa";
        return null;
    }

    public record BatchCreateRequest(List<AdminPlaceCreateForm> places, boolean syncNow) { }

    private static ResponseEntity<Map<String, Object>> badRequest(String message) {
        return ResponseEntity.badRequest().body(Map.of("error", message));
    }

    static String normalizePlaceType(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        return PLACE_TYPE_MAP.get(raw.trim().toLowerCase(Locale.ROOT));
    }

    static String normalizeTime(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        Matcher m = TIME_HH_MM.matcher(raw.trim());
        if (!m.matches()) {
            return null;
        }
        int h = Integer.parseInt(m.group(1));
        int min = Integer.parseInt(m.group(2));
        return String.format("%02d:%02d", h, min);
    }

    static String buildCuratedDescription(AdminPlaceCreateForm form) {
        List<String> parts = new ArrayList<>();
        String highlights = trimToNull(form.getHighlights());
        if (highlights != null) {
            String cleaned = highlights.replaceAll("\\s*\\|\\s*", ". ").replaceAll("\\.+", ".").trim();
            parts.add(cleaned);
        }
        List<String> meta = new ArrayList<>();
        addMeta(meta, "Thời gian tham quan", form.getVisitMinutes());
        addMeta(meta, "Nên đi", form.getVisitWindow());
        addMeta(meta, "Không gian", form.getIndoorOutdoor());
        addMeta(meta, "Ngắm cảnh", form.getSunView());
        if ("Có".equalsIgnoreCase(trimToNull(form.getDressCode()))) {
            meta.add("Cần mặc kín đáo");
        }
        String openDays = trimToNull(form.getOpenDays());
        if (openDays != null && !"Hằng ngày".equalsIgnoreCase(openDays)) {
            meta.add("Ngày mở cửa: " + openDays);
        }
        if (form.getTicketChild() != null) {
            meta.add("Vé trẻ em: " + form.getTicketChild().toPlainString() + "đ");
        }
        if (!meta.isEmpty()) {
            parts.add(String.join("; ", meta));
        }
        String note = trimToNull(form.getNote());
        if (note != null) {
            parts.add("Ghi chú: " + note);
        }
        String sourceUrl = trimToNull(form.getSourceUrl());
        if (sourceUrl != null) {
            parts.add("Nguồn: " + sourceUrl);
        }
        return truncate(String.join(". ", parts), 1000);
    }

    private static void addMeta(List<String> meta, String label, String value) {
        String v = trimToNull(value);
        if (v != null && !"Không".equalsIgnoreCase(v)) {
            meta.add(label + ": " + v);
        }
    }

    private static String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    private static String truncate(String s, int maxLen) {
        if (s == null || s.length() <= maxLen) {
            return s;
        }
        return s.substring(0, maxLen);
    }

    private Map<String, Object> statusPayload() {
        IndexStats stats = loadStats();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("collection", placeService.collection());
        body.put("qdrantWriteEnabled", placeService.isWriteEnabled());
        body.put("pendingDeleteCount", placeService.pendingDeleteCount());
        body.put("running", placeService.isRunning());
        body.put("progress", placeService.progressMessage());
        body.put("totalPlaces", stats.totalPlaces());
        body.put("qdrantPoints", stats.qdrantPoints());
        body.put("dbIndexedPlaces", stats.dbIndexedPlaces());
        body.put("missingPlaces", stats.missingPlaces());
        return body;
    }

    private IndexStats loadStats() {
        int qdrantCount = placeService.qdrantPointCount();
        if (jdbc == null) {
            return new IndexStats(0, qdrantCount, 0, 0);
        }
        try {
            Map<String, Object> row = jdbc.queryForMap("""
                    SELECT COUNT(*) AS total,
                           SUM(CASE WHEN vector_id IS NOT NULL AND TRIM(vector_id) <> '' THEN 1 ELSE 0 END) AS indexed
                    FROM places
                    WHERE source = 'PLACE_DB'
                    """);
            int total = toInt(row.get("total"));
            int dbIndexed = toInt(row.get("indexed"));
            int effectiveIndexed = qdrantCount >= 0 ? qdrantCount : dbIndexed;
            return new IndexStats(total, qdrantCount, dbIndexed, Math.max(0, total - effectiveIndexed));
        } catch (Exception ignored) {
            return new IndexStats(0, qdrantCount, 0, 0);
        }
    }

    private List<Map<String, Object>> loadProvinceSummary() {
        if (jdbc == null) {
            return List.of();
        }
        try {
            return jdbc.queryForList("""
                    SELECT COALESCE(NULLIF(TRIM(province), ''), '(Chưa rõ tỉnh/thành)') AS province,
                           COUNT(*) AS total,
                           SUM(CASE WHEN vector_id IS NOT NULL AND TRIM(vector_id) <> '' THEN 1 ELSE 0 END) AS indexed
                    FROM places
                    WHERE source = 'PLACE_DB'
                    GROUP BY COALESCE(NULLIF(TRIM(province), ''), '(Chưa rõ tỉnh/thành)')
                    ORDER BY total DESC, province ASC
                    """);
        } catch (Exception ignored) {
            return List.of();
        }
    }

    private static int toInt(Object v) {
        return v instanceof Number n ? n.intValue() : 0;
    }

    private record IndexStats(int totalPlaces, int qdrantPoints, int dbIndexedPlaces, int missingPlaces) {
    }

    private record ProvincePage(List<Map<String, Object>> items,
                                List<String> allProvinceNames,
                                int totalProvinces,
                                int page,
                                int size,
                                int totalPages,
                                int fromIndex,
                                int toIndex) {
    }
}
