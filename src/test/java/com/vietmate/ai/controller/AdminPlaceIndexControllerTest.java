package com.vietmate.ai.controller;

import com.vietmate.ai.dto.AdminPlaceCreateForm;
import com.vietmate.ai.dto.PlaceSearchResult;
import com.vietmate.ai.service.CuratedPlaceExcelParser;
import com.vietmate.ai.service.PlaceEmbeddingService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.ui.ConcurrentModel;
import org.springframework.ui.Model;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminPlaceIndexControllerTest {

    @Mock
    PlaceEmbeddingService placeService;

    @Mock
    JdbcTemplate jdbc;

    @Test
    void pageLoadsStatsAndPaginatesAllProvincesWithDefaultTenPerPage() {
        when(placeService.collection()).thenReturn("vietmate_places");
        when(placeService.isRunning()).thenReturn(false);
        when(placeService.progressMessage()).thenReturn("IDLE");
        when(placeService.qdrantPointCount()).thenReturn(200);
        when(jdbc.queryForMap(anyString())).thenReturn(Map.of("total", 211, "indexed", 9));
        List<Map<String, Object>> twelveProvinces = java.util.stream.IntStream.rangeClosed(1, 12)
                .mapToObj(i -> Map.<String, Object>of("province", "Tỉnh " + i, "total", 20 - i, "indexed", 1))
                .toList();
        when(jdbc.queryForList(anyString())).thenReturn(twelveProvinces);

        AdminPlaceIndexController controller = new AdminPlaceIndexController(placeService, jdbc);
        Model model = new ConcurrentModel();

        String view = controller.page(0, 10, model);

        assertThat(view).isEqualTo("admin/place-index");
        assertThat(model.getAttribute("active")).isEqualTo("place-index");
        assertThat(model.getAttribute("totalPlaces")).isEqualTo(211);
        assertThat(model.getAttribute("qdrantPoints")).isEqualTo(200);
        assertThat(model.getAttribute("dbIndexedPlaces")).isEqualTo(9);
        assertThat(model.getAttribute("missingPlaces")).isEqualTo(11);
        assertThat(model.getAttribute("totalProvinces")).isEqualTo(12);
        assertThat(model.getAttribute("totalPages")).isEqualTo(2);
        assertThat((List<?>) model.getAttribute("provinces")).hasSize(10);

        Model page2 = new ConcurrentModel();
        controller.page(1, 10, page2);
        assertThat((List<?>) page2.getAttribute("provinces")).hasSize(2);

        Model customSizeModel = new ConcurrentModel();
        controller.page(0, 5, customSizeModel);
        assertThat((List<?>) customSizeModel.getAttribute("provinces")).hasSize(5);
        assertThat(customSizeModel.getAttribute("totalPages")).isEqualTo(3);
    }

    @Test
    void startAsyncTriggersBackgroundReindexWithValidConfirmKey() {
        when(placeService.isWriteEnabled()).thenReturn(true);
        when(placeService.startAsyncIndex(true)).thenReturn(true);
        when(placeService.collection()).thenReturn("vietmate_places");
        when(placeService.isRunning()).thenReturn(true);
        when(placeService.progressMessage()).thenReturn("STARTING");
        when(jdbc.queryForMap(anyString())).thenReturn(Map.of("total", 211, "indexed", 200));

        AdminPlaceIndexController controller = new AdminPlaceIndexController(placeService, jdbc, "SECRET-KEY-123");
        var res = controller.startAsync(true, "SECRET-KEY-123");

        verify(placeService).startAsyncIndex(true);
        assertThat(res.getStatusCode().value()).isEqualTo(200);
        assertThat(res.getBody()).containsEntry("startedNewRun", true);
        assertThat(res.getBody()).containsEntry("running", true);
    }

    @Test
    void startAsyncRejectsRecreateWhenConfirmKeyIsMissingOrWrong() {
        when(placeService.isWriteEnabled()).thenReturn(true);
        when(placeService.collection()).thenReturn("vietmate_places");
        when(placeService.isRunning()).thenReturn(false);
        when(placeService.progressMessage()).thenReturn("IDLE");
        when(jdbc.queryForMap(anyString())).thenReturn(Map.of("total", 211, "indexed", 200));

        AdminPlaceIndexController controller = new AdminPlaceIndexController(placeService, jdbc, "SECRET-KEY-123");
        var res = controller.startAsync(true, "WRONG-KEY");

        verify(placeService, never()).startAsyncIndex(anyBoolean());
        assertThat(res.getStatusCode().value()).isEqualTo(400);
        assertThat(res.getBody()).containsEntry("startedNewRun", false);
        assertThat(res.getBody()).containsKey("error");
    }

    @Test
    void startAsyncRejectsWhenQdrantWriteDisabled() {
        when(placeService.isWriteEnabled()).thenReturn(false);
        when(placeService.collection()).thenReturn("vietmate_places");
        when(placeService.isRunning()).thenReturn(false);
        when(placeService.progressMessage()).thenReturn("IDLE");
        when(jdbc.queryForMap(anyString())).thenReturn(Map.of("total", 211, "indexed", 200));

        AdminPlaceIndexController controller = new AdminPlaceIndexController(placeService, jdbc);
        var res = controller.startAsync(false, null);

        verify(placeService, never()).startAsyncIndex(anyBoolean());
        assertThat(res.getStatusCode().value()).isEqualTo(403);
        assertThat(res.getBody()).containsEntry("error", "Chỉ đồng bộ được trên máy chủ");
    }

    @Test
    void reindexFormSetsErrorFlashWhenAlreadyRunning() {
        when(placeService.isWriteEnabled()).thenReturn(true);
        when(placeService.startAsyncIndex(false)).thenReturn(false);

        AdminPlaceIndexController controller = new AdminPlaceIndexController(placeService, jdbc);
        RedirectAttributesModelMap ra = new RedirectAttributesModelMap();

        String redirect = controller.reindexForm(false, null, ra);

        assertThat(redirect).isEqualTo("redirect:/admin/places-index");
        assertThat(ra.getFlashAttributes()).containsKey("errorMessage");
    }

    @Test
    void searchClampsLimitAndDelegatesToEmbeddingService() {
        when(placeService.search("bãi biển", "Phú Quốc", 20, PlaceEmbeddingService.DEFAULT_MIN_SCORE, false))
                .thenReturn(List.of());

        AdminPlaceIndexController controller = new AdminPlaceIndexController(placeService, jdbc);
        List<PlaceSearchResult> results = controller.search("bãi biển", "Phú Quốc", 99);

        assertThat(results).isEmpty();
        verify(placeService).search("bãi biển", "Phú Quốc", 20, PlaceEmbeddingService.DEFAULT_MIN_SCORE, false);
    }

    @Test
    void createPlaceValidatesRequiredFieldsAndTimeFormat() {
        AdminPlaceIndexController controller = new AdminPlaceIndexController(placeService, jdbc);

        AdminPlaceCreateForm invalid = new AdminPlaceCreateForm();
        invalid.setName("Hồ Xuân Hương");
        invalid.setProvince("Lâm Đồng");
        invalid.setAddress("Phường 1, Đà Lạt");
        invalid.setPlaceType("Thiên nhiên");
        invalid.setHighlights("Hồ trung tâm | Đạp vịt");
        invalid.setLatitude(new BigDecimal("11.9404"));
        invalid.setLongitude(new BigDecimal("108.4380"));
        invalid.setOpenTime("07:30"); // missing closeTime

        var res = controller.createPlace(invalid);
        assertThat(res.getStatusCode().value()).isEqualTo(400);
        assertThat(res.getBody()).containsKey("error");
    }

    @Test
    void createPlaceInsertsAndIndexesSinglePlaceWhenSyncNowEnabled() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq("Hồ Xuân Hương Mới"), eq("Lâm Đồng")))
                .thenReturn(0);
        when(jdbc.update(any(PreparedStatementCreator.class), any(KeyHolder.class)))
                .thenAnswer(inv -> {
                    KeyHolder kh = inv.getArgument(1);
                    kh.getKeyList().add(Map.of("GENERATED_KEY", 999L));
                    return 1;
                });
        when(placeService.isWriteEnabled()).thenReturn(true);
        when(placeService.indexSinglePlace(999L)).thenReturn(true);

        AdminPlaceCreateForm form = new AdminPlaceCreateForm();
        form.setName("Hồ Xuân Hương Mới");
        form.setProvince("Lâm Đồng");
        form.setAddress("Phường 1, Đà Lạt");
        form.setPlaceType("Thiên nhiên");
        form.setTicketAdult(BigDecimal.ZERO);
        form.setOpenTime("0:00");
        form.setCloseTime("23:59");
        form.setOpenDays("Hằng ngày");
        form.setVisitMinutes("1 tiếng");
        form.setVisitWindow("Ngày hoặc tối");
        form.setIndoorOutdoor("Ngoài trời");
        form.setSunView("Hoàng hôn");
        form.setDressCode("Không");
        form.setHighlights("Hồ giữa trung tâm | Đạp vịt | Đẹp lúc hoàng hôn");
        form.setLatitude(new BigDecimal("11.9404"));
        form.setLongitude(new BigDecimal("108.4380"));
        form.setSyncNow(true);

        AdminPlaceIndexController controller = new AdminPlaceIndexController(placeService, jdbc);
        var res = controller.createPlace(form);

        assertThat(res.getStatusCode().value()).isEqualTo(200);
        assertThat(res.getBody()).containsEntry("id", 999L);
        assertThat(res.getBody()).containsEntry("placeType", "NATURE");
        assertThat(res.getBody()).containsEntry("indexed", true);
        verify(placeService).indexSinglePlace(999L);

        String desc = AdminPlaceIndexController.buildCuratedDescription(form);
        assertThat(desc).contains("Hồ giữa trung tâm. Đạp vịt. Đẹp lúc hoàng hôn");
        assertThat(desc).contains("Thời gian tham quan: 1 tiếng");
        assertThat(desc).contains("Ngắm cảnh: Hoàng hôn");
    }

    @Test
    void previewExcelParsesTemplateRowsSkipsSkippedStatusAndFlagsMissingFields() throws Exception {
        byte[] xlsx = buildSampleTemplateXlsx();
        MockMultipartFile file = new MockMultipartFile(
                "file", "template.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", xlsx);
        when(jdbc.queryForList(anyString())).thenReturn(List.of());

        AdminPlaceIndexController controller = new AdminPlaceIndexController(placeService, jdbc);
        var res = controller.previewExcel(file);

        assertThat(res.getStatusCode().value()).isEqualTo(200);
        assertThat(res.getBody()).containsEntry("totalRows", 2);
        assertThat(res.getBody()).containsEntry("readyCount", 1);
        assertThat(res.getBody()).containsEntry("missingCount", 1);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) res.getBody().get("rows");
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0)).containsEntry("name", "Hồ Xuân Hương")
                .containsEntry("province", "Lâm Đồng")
                .containsEntry("placeType", "NATURE")
                .containsEntry("openTime", "07:30")
                .containsEntry("closeTime", "17:00");
        assertThat((List<?>) rows.get(0).get("missingFields")).isEmpty();
        assertThat(rows.get(1)).containsEntry("name", "Thác Thiếu Tọa Độ");
        @SuppressWarnings("unchecked")
        List<String> missing2 = (List<String>) rows.get(1).get("missingFields");
        assertThat(missing2).contains("latitude", "longitude");
    }

    @Test
    void createPlacesBatchInsertsValidRowsAndTriggersSingleIndex() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq("Điểm Mới 1"), eq("Lâm Đồng"))).thenReturn(0);
        when(jdbc.update(any(PreparedStatementCreator.class), any(KeyHolder.class)))
                .thenAnswer(inv -> {
                    KeyHolder kh = inv.getArgument(1);
                    kh.getKeyList().add(Map.of("GENERATED_KEY", 1001L));
                    return 1;
                });
        when(placeService.isWriteEnabled()).thenReturn(true);
        when(placeService.indexSinglePlace(1001L)).thenReturn(true);

        AdminPlaceCreateForm f = new AdminPlaceCreateForm();
        f.setName("Điểm Mới 1");
        f.setProvince("Lâm Đồng");
        f.setAddress("Phường 1, Đà Lạt, Lâm Đồng");
        f.setPlaceType("NATURE");
        f.setHighlights("Cảnh đẹp | Không khí mát");
        f.setLatitude(new BigDecimal("11.94"));
        f.setLongitude(new BigDecimal("108.43"));

        AdminPlaceIndexController controller = new AdminPlaceIndexController(placeService, jdbc);
        var res = controller.createPlacesBatch(new AdminPlaceIndexController.BatchCreateRequest(List.of(f), true));

        assertThat(res.getStatusCode().value()).isEqualTo(200);
        assertThat(res.getBody()).containsEntry("inserted", 1);
        assertThat(res.getBody()).containsEntry("indexedNow", 1);
        verify(placeService).indexSinglePlace(1001L);
    }

    private static byte[] buildSampleTemplateXlsx() throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos, StandardCharsets.UTF_8)) {
            putEntry(zos, "xl/workbook.xml", """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                              xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                      <sheets>
                        <sheet name="Hướng dẫn" sheetId="1" r:id="rId1"/>
                        <sheet name="Đà Lạt" sheetId="2" r:id="rId2"/>
                      </sheets>
                    </workbook>
                    """);
            putEntry(zos, "xl/_rels/workbook.xml.rels", """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
                      <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
                    </Relationships>
                    """);
            putEntry(zos, "xl/worksheets/sheet1.xml", """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData/></worksheet>
                    """);
            putEntry(zos, "xl/worksheets/sheet2.xml", """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <sheetData>
                        <row r="3">
                          <c r="A3" t="inlineStr"><is><t>status</t></is></c>
                          <c r="C3" t="inlineStr"><is><t>name</t></is></c>
                          <c r="D3" t="inlineStr"><is><t>address</t></is></c>
                          <c r="E3" t="inlineStr"><is><t>place_type</t></is></c>
                          <c r="F3" t="inlineStr"><is><t>ticket_adult</t></is></c>
                          <c r="H3" t="inlineStr"><is><t>open_time</t></is></c>
                          <c r="I3" t="inlineStr"><is><t>close_time</t></is></c>
                          <c r="P3" t="inlineStr"><is><t>highlights</t></is></c>
                          <c r="Q3" t="inlineStr"><is><t>latitude</t></is></c>
                          <c r="R3" t="inlineStr"><is><t>longitude</t></is></c>
                        </row>
                        <row r="4">
                          <c r="A4" t="inlineStr"><is><t>Xong</t></is></c>
                          <c r="C4" t="inlineStr"><is><t>Hồ Xuân Hương</t></is></c>
                          <c r="D4" t="inlineStr"><is><t>Phường 1, Đà Lạt, Lâm Đồng</t></is></c>
                          <c r="E4" t="inlineStr"><is><t>Thiên nhiên</t></is></c>
                          <c r="F4"><v>0</v></c>
                          <c r="H4"><v>0.3125</v></c>
                          <c r="I4" t="inlineStr"><is><t>17:00</t></is></c>
                          <c r="P4" t="inlineStr"><is><t>Hồ trung tâm | Đạp vịt</t></is></c>
                          <c r="Q4"><v>11.9404</v></c>
                          <c r="R4"><v>108.438</v></c>
                        </row>
                        <row r="5">
                          <c r="A5" t="inlineStr"><is><t>Bỏ</t></is></c>
                          <c r="C5" t="inlineStr"><is><t>Điểm Bị Bỏ</t></is></c>
                          <c r="D5" t="inlineStr"><is><t>Đà Lạt, Lâm Đồng</t></is></c>
                        </row>
                        <row r="6">
                          <c r="A6" t="inlineStr"><is><t>Đang làm</t></is></c>
                          <c r="C6" t="inlineStr"><is><t>Thác Thiếu Tọa Độ</t></is></c>
                          <c r="D6" t="inlineStr"><is><t>Đà Lạt, Lâm Đồng</t></is></c>
                          <c r="E6" t="inlineStr"><is><t>Thiên nhiên</t></is></c>
                          <c r="P6" t="inlineStr"><is><t>Thác nước đẹp</t></is></c>
                        </row>
                      </sheetData>
                    </worksheet>
                    """);
        }
        return baos.toByteArray();
    }

    private static void putEntry(ZipOutputStream zos, String name, String content) throws Exception {
        zos.putNextEntry(new ZipEntry(name));
        zos.write(content.getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
    }
}
