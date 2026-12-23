package com.vietmate.ai.controller;

import com.vietmate.ai.dto.*;
import com.vietmate.ai.service.AiItineraryService;
import com.vietmate.ai.service.AiRuleException;
import com.vietmate.ai.service.FeasibilityService;
import com.vietmate.itinerary.dto.ItineraryForm;
import com.vietmate.itinerary.dto.ItineraryView;
import com.vietmate.itinerary.entity.FeasibilityTriggerType;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.entity.TripTravelStyle;
import com.vietmate.itinerary.service.ItineraryService;
import com.vietmate.member.service.CurrentUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.ui.ConcurrentModel;
import org.springframework.ui.Model;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindingResult;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AiItineraryControllerTest {

    @Mock AiItineraryService aiItineraryService;
    @Mock FeasibilityService feasibilityService;
    @Mock ItineraryService itineraryService;
    @Mock CurrentUserService currentUserService;

    private AiItineraryController controller;
    private Authentication auth;

    @BeforeEach
    void setUp() {
        controller = new AiItineraryController(aiItineraryService, feasibilityService, itineraryService, currentUserService);
        auth = new UsernamePasswordAuthenticationToken("tung@vietmate.vn", "pw");
        org.mockito.Mockito.lenient().when(currentUserService.requireUserId("tung@vietmate.vn")).thenReturn(1L);
    }

    private ItineraryView sampleView(boolean canEdit) {
        return new ItineraryView(
                10L, "Đà Lạt", "Mô tả", "Đà Lạt",
                LocalDate.of(2026, 11, 5), LocalDate.of(2026, 11, 6),
                new BigDecimal("4000000"), 2, TripTravelStyle.BALANCED, "Cà phê",
                TripStatus.DRAFT, false, canEdit, new BigDecimal("500000"),
                List.of(new ItineraryView.Day(100L, 1, LocalDate.of(2026, 11, 5), null, BigDecimal.ZERO, List.of()))
        );
    }

    @Test
    void generateWithAiRedirectsToNewTripOnSuccessEvenWithoutManualTitle() {
        ItineraryForm form = new ItineraryForm();
        form.setTitle(null); // Simplified AI mode does not require manual title
        form.setDestination("Đà Lạt");
        form.setStartDate(LocalDate.of(2026, 11, 5));
        form.setEndDate(LocalDate.of(2026, 11, 6));
        form.setPartySize(2);
        BindingResult br = new BeanPropertyBindingResult(form, "form");
        Model model = new ConcurrentModel();
        RedirectAttributesModelMap ra = new RedirectAttributesModelMap();

        when(aiItineraryService.generateItinerary(eq(1L), eq(form), eq("Ưu tiên cafe"), any())).thenReturn(10L);

        String res = controller.generateWithAi(form, br, "Ưu tiên cafe", auth, model, ra);

        assertThat(res).isEqualTo("redirect:/itineraries/10");
        assertThat(ra.getFlashAttributes()).containsKey("successMessage");
    }

    @Test
    void generateWithAiTellsTheUserWhenTheFallbackPlannerWasUsed() {
        ItineraryForm form = new ItineraryForm();
        form.setDestination("Đà Lạt");
        form.setPartySize(2);
        BindingResult br = new BeanPropertyBindingResult(form, "form");
        RedirectAttributesModelMap ra = new RedirectAttributesModelMap();
        when(aiItineraryService.generateItinerary(eq(1L), eq(form), isNull(), any())).thenAnswer(inv -> {
            inv.getArgument(3, com.vietmate.ai.service.AiGenerationProgressListener.class).onFallbackPlanner();
            return 11L;
        });

        String res = controller.generateWithAi(form, br, null, auth, new ConcurrentModel(), ra);

        assertThat(res).isEqualTo("redirect:/itineraries/11?fallback=1");
        assertThat(ra.getFlashAttributes()).doesNotContainKey("successMessage");
    }

    @Test
    void generateWithAiReturnsNewItineraryPageWhenAiRuleExceptionOccurs() {
        ItineraryForm form = new ItineraryForm();
        form.setTitle("Đà Lạt AI");
        form.setDestination("Đà Lạt");
        form.setStartDate(LocalDate.of(2026, 11, 5));
        form.setEndDate(LocalDate.of(2026, 11, 6));
        form.setPartySize(2);
        BindingResult br = new BeanPropertyBindingResult(form, "form");
        Model model = new ConcurrentModel();
        RedirectAttributesModelMap ra = new RedirectAttributesModelMap();

        when(aiItineraryService.generateItinerary(eq(1L), eq(form), isNull(), any()))
                .thenThrow(new AiRuleException("Không kết nối được dịch vụ AI lúc này."));

        String res = controller.generateWithAi(form, br, null, auth, model, ra);

        assertThat(res).isEqualTo("itinerary/new-itinerary");
        assertThat(model.getAttribute("errorMessage")).isEqualTo("Không kết nối được dịch vụ AI lúc này.");
        assertThat(model.getAttribute("aiMode")).isEqualTo(true);
    }

    @Test
    void generateWithAiValidatesSpecialRequestCodesAndBlocksConflictingChoices() {
        ItineraryForm validForm = new ItineraryForm();
        validForm.setDestination("Đà Nẵng");
        validForm.setStartDate(LocalDate.of(2026, 11, 5));
        validForm.setEndDate(LocalDate.of(2026, 11, 7));
        validForm.setPartySize(4);
        BindingResult br = new BeanPropertyBindingResult(validForm, "form");
        Model model = new ConcurrentModel();
        RedirectAttributesModelMap ra = new RedirectAttributesModelMap();

        when(aiItineraryService.generateItinerary(eq(1L), eq(validForm), eq("Ngày đầu từ 11h"), any())).thenReturn(22L);
        String ok = controller.generateWithAi(
                validForm, br, "Ngày đầu từ 11h", List.of("elderly", "kids", "vegetarian"), auth, model, ra);
        assertThat(ok).isEqualTo("redirect:/itineraries/22");
        assertThat(validForm.getSpecialRequestCodes()).containsExactly("elderly", "kids", "vegetarian");

        // Conflicting codes (budget_saving + budget_luxury) must be rejected cleanly
        ItineraryForm conflictForm = new ItineraryForm();
        conflictForm.setDestination("Đà Nẵng");
        conflictForm.setStartDate(LocalDate.of(2026, 11, 5));
        conflictForm.setEndDate(LocalDate.of(2026, 11, 7));
        conflictForm.setPartySize(2);
        Model errModel = new ConcurrentModel();
        String rejected = controller.generateWithAi(
                conflictForm,
                new BeanPropertyBindingResult(conflictForm, "form"),
                null,
                List.of("budget_saving", "budget_luxury"),
                auth,
                errModel,
                new RedirectAttributesModelMap());
        assertThat(rejected).isEqualTo("itinerary/new-itinerary");
        assertThat(errModel.getAttribute("errorMessage").toString()).contains("mâu thuẫn");
    }

    @Test
    void regenerateSectionPopulatesModelForOwner() {
        when(itineraryService.view(10L, 1L)).thenReturn(sampleView(true));
        Model model = new ConcurrentModel();
        RedirectAttributesModelMap ra = new RedirectAttributesModelMap();

        String view = controller.regenerateSection(10L, 1, RegenerateScope.MORNING, auth, model, ra);

        assertThat(view).isEqualTo("ai/regenerate-section");
        RegenerateForm form = (RegenerateForm) model.getAttribute("form");
        assertThat(form.getDayNumber()).isEqualTo(1);
        assertThat(form.scopeEnum()).isEqualTo(RegenerateScope.MORNING);
    }

    @Test
    void previewAndApplyRegenerateWorkEndToEnd() {
        when(itineraryService.view(10L, 1L)).thenReturn(sampleView(true));
        RegenerateForm form = new RegenerateForm(1, RegenerateScope.MORNING, "Đổi quán");
        BindingResult br = new BeanPropertyBindingResult(form, "form");
        Model model = new ConcurrentModel();

        RegeneratePreview preview = new RegeneratePreview(
                10L, 1, RegenerateScope.MORNING, "Đổi quán",
                List.of(), List.of(), "[]");
        when(aiItineraryService.previewRegenerate(10L, 1L, form)).thenReturn(preview);

        String view = controller.previewRegenerate(10L, form, br, auth, model);
        assertThat(view).isEqualTo("ai/regenerate-section");
        assertThat(model.getAttribute("preview")).isEqualTo(preview);

        RedirectAttributesModelMap ra = new RedirectAttributesModelMap();
        String applyRedirect = controller.applyRegenerate(10L, 1, RegenerateScope.MORNING, "[]", auth, ra);
        assertThat(applyRedirect).isEqualTo("redirect:/itineraries/10");
        verify(aiItineraryService).applyRegenerate(10L, 1L, 1, RegenerateScope.MORNING, "[]");
    }

    @Test
    void checkSuggestApplyAndDismissFeasibilityRedirectToPanel() {
        RedirectAttributesModelMap ra = new RedirectAttributesModelMap();
        FeasibilityReportView report = new FeasibilityReportView(
                1L, 10L, 95, 0, 1, true, LocalDateTime.now(), "Khả thi", List.of(), List.of());
        when(feasibilityService.check(10L, 1L, FeasibilityTriggerType.RECHECK)).thenReturn(report);
        when(aiItineraryService.generateFixSuggestions(10L, 1L, 55L)).thenReturn(List.of());

        assertThat(controller.checkFeasibility(10L, auth, ra))
                .isEqualTo("redirect:/itineraries/10#feasibility-panel");
        assertThat(ra.getFlashAttributes().get("showFeasibilityPanel")).isEqualTo(true);
        assertThat(controller.suggestFixes(10L, 55L, auth, ra))
                .isEqualTo("redirect:/itineraries/10#feasibility-panel");
        assertThat(controller.applyFixSuggestion(10L, "sug-1", auth, ra))
                .isEqualTo("redirect:/itineraries/10#feasibility-panel");
        assertThat(controller.dismissFixSuggestion(10L, "sug-1", auth, ra))
                .isEqualTo("redirect:/itineraries/10#feasibility-panel");

        verify(aiItineraryService).applyFixSuggestion(10L, 1L, "sug-1");
        verify(aiItineraryService).dismissFixSuggestion(10L, 1L, "sug-1");
    }

    @Test
    void itineraryControllerViewUnwrapsFeasibilityOptionalIntoModel() {
        var itineraryController = new com.vietmate.itinerary.controller.ItineraryController(itineraryService, currentUserService);
        itineraryController.setFeasibilityService(feasibilityService);

        when(itineraryService.view(10L, 1L)).thenReturn(sampleView(true));
        FeasibilityReportView report = new FeasibilityReportView(
                1L, 10L, 95, 0, 1, true, LocalDateTime.now(), "Khả thi", List.of(), List.of());
        when(feasibilityService.latestOrCheck(10L, 1L)).thenReturn(java.util.Optional.of(report));

        Model model = new ConcurrentModel();
        String viewName = itineraryController.view(10L, auth, model);

        assertThat(viewName).isEqualTo("itinerary/itinerary-edit");
        assertThat(model.getAttribute("feasibility")).isInstanceOf(FeasibilityReportView.class).isEqualTo(report);

        // Render the feasibility panel the itinerary page includes (the full page needs the
        // Spring Security context of the running app and is covered by the page tests)
        var files = new org.thymeleaf.templateresolver.ClassLoaderTemplateResolver();
        files.setPrefix("templates/");
        files.setSuffix(".html");
        files.setTemplateMode(org.thymeleaf.templatemode.TemplateMode.HTML);
        files.setCharacterEncoding("UTF-8");
        files.setCheckExistence(true);
        files.setOrder(1);
        var inline = new org.thymeleaf.templateresolver.StringTemplateResolver();
        inline.setOrder(2);
        var engine = new org.thymeleaf.spring6.SpringTemplateEngine();
        engine.addTemplateResolver(files);
        engine.addTemplateResolver(inline);

        // The panel uses context-relative links (@{/itineraries/...}), so it needs a web context
        var servletContext = new org.springframework.mock.web.MockServletContext();
        var exchange = org.thymeleaf.web.servlet.JakartaServletWebApplication.buildApplication(servletContext)
                .buildExchange(new org.springframework.mock.web.MockHttpServletRequest(servletContext),
                        new org.springframework.mock.web.MockHttpServletResponse());
        var ctx = new org.thymeleaf.context.WebContext(exchange, java.util.Locale.forLanguageTag("vi-VN"));
        ctx.setVariable("it", sampleView(true));
        ctx.setVariable("feasibility", report);
        // Hidden by default until the user explicitly clicks "Kiểm tra tính khả thi" in the ⋯ menu
        String hiddenHtml = engine.process(
                "<div th:replace=\"~{ai/fragments/feasibility :: panel(${it}, ${feasibility})}\"></div>", ctx);
        assertThat(hiddenHtml).doesNotContain("feasibility-panel");

        ctx.setVariable("showFeasibilityPanel", true);
        String html = engine.process(
                "<div th:replace=\"~{ai/fragments/feasibility :: panel(${it}, ${feasibility})}\"></div>", ctx);
        assertThat(html).contains("feasibility-panel").contains("Đánh giá tính khả thi").contains("95").contains("/itineraries/10/feasibility/check");
    }

    @Test
    void redesignedItineraryRouteEditAndRegenerateTemplatesRenderCleanly() {
        var layoutStub = new org.thymeleaf.templateresolver.AbstractTemplateResolver() {
            @Override
            protected org.thymeleaf.templateresource.ITemplateResource computeTemplateResource(
                    org.thymeleaf.IEngineConfiguration configuration, String ownerTemplate, String template,
                    java.util.Map<String, Object> templateResolutionAttributes) {
                return switch (template) {
                    case "layout/main" -> new org.thymeleaf.templateresource.StringTemplateResource(
                            "<html xmlns:th=\"http://www.thymeleaf.org\">"
                            + "<head th:fragment=\"head(title)\"><title th:text=\"${title}\"></title></head>"
                            + "<body><header th:fragment=\"header(active)\"></header>"
                            + "<footer th:fragment=\"footer\"></footer></body></html>");
                    case "itinerary/fragments/trip-nav" -> new org.thymeleaf.templateresource.StringTemplateResource(
                            "<html xmlns:th=\"http://www.thymeleaf.org\"><body>"
                            + "<aside th:fragment=\"nav(tripId, active, draft)\"></aside></body></html>");
                    case "advertising/fragments/slot" -> new org.thymeleaf.templateresource.StringTemplateResource(
                            "<html xmlns:th=\"http://www.thymeleaf.org\"><body>"
                            + "<th:block th:fragment=\"trip(destination, page)\"></th:block></body></html>");
                    default -> null;
                };
            }

            @Override
            protected org.thymeleaf.templatemode.TemplateMode computeTemplateMode(
                    org.thymeleaf.IEngineConfiguration configuration, String ownerTemplate, String template,
                    java.util.Map<String, Object> templateResolutionAttributes) {
                return org.thymeleaf.templatemode.TemplateMode.HTML;
            }

            @Override
            protected org.thymeleaf.cache.ICacheEntryValidity computeValidity(
                    org.thymeleaf.IEngineConfiguration configuration, String ownerTemplate, String template,
                    java.util.Map<String, Object> templateResolutionAttributes) {
                return org.thymeleaf.cache.NonCacheableCacheEntryValidity.INSTANCE;
            }
        };
        layoutStub.setOrder(1);
        layoutStub.setResolvablePatterns(java.util.Set.of(
                "layout/main", "itinerary/fragments/trip-nav", "advertising/fragments/slot"));

        var files = new org.thymeleaf.templateresolver.ClassLoaderTemplateResolver();
        files.setOrder(2);
        files.setPrefix("templates/");
        files.setSuffix(".html");
        files.setTemplateMode(org.thymeleaf.templatemode.TemplateMode.HTML);
        files.setCharacterEncoding("UTF-8");
        files.setCheckExistence(true);

        var msgSource = new org.springframework.context.support.ResourceBundleMessageSource();
        msgSource.setBasenames("messages/common", "messages/itinerary", "messages/ai", "messages/place");
        msgSource.setDefaultEncoding("UTF-8");

        var engine = new org.thymeleaf.spring6.SpringTemplateEngine();
        engine.addTemplateResolver(layoutStub);
        engine.addTemplateResolver(files);
        engine.setTemplateEngineMessageSource(msgSource);

        var servletContext = new org.springframework.mock.web.MockServletContext();
        var appCtx = new org.springframework.web.context.support.StaticWebApplicationContext();
        appCtx.setServletContext(servletContext);
        appCtx.getBeanFactory().registerSingleton("adSlots", new Object() {
            @SuppressWarnings("unused")
            public List<Object> trip(String destination, String page) { return List.of(); }
        });
        appCtx.refresh();
        servletContext.setAttribute(org.springframework.web.context.WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, appCtx);

        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("owner@vietmate.vn", "pw",
                        List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER"))));

        try {
            var req = new org.springframework.mock.web.MockHttpServletRequest(servletContext);
            var res = new org.springframework.mock.web.MockHttpServletResponse();
            var exchange = org.thymeleaf.web.servlet.JakartaServletWebApplication.buildApplication(servletContext).buildExchange(req, res);

            // 1. Render /itineraries/{id} (owner & member)
            var transport = new ItineraryView.TransportInfo(com.vietmate.itinerary.entity.VehicleType.COACH,
                    LocalDateTime.of(2026, 11, 1, 6, 0), LocalDateTime.of(2026, 11, 1, 12, 0), "Ghế 12", false, false);
            var stop1 = new ItineraryView.Item(5L, 1, "Hồ Xuân Hương", "Đà Lạt",
                    new BigDecimal("11.9416"), new BigDecimal("108.4383"),
                    java.time.LocalTime.of(8, 0), java.time.LocalTime.of(10, 0),
                    new BigDecimal("50000"), null, "Gần khách sạn", true, false, transport);
            var stop2 = new ItineraryView.Item(6L, 2, "Chợ Đà Lạt", "Nguyễn Thị Minh Khai, Đà Lạt",
                    new BigDecimal("11.9428"), new BigDecimal("108.4369"),
                    java.time.LocalTime.of(18, 0), java.time.LocalTime.of(19, 30),
                    BigDecimal.ZERO, null, null, false, false, null);
            var day1 = new ItineraryView.Day(100L, 1, LocalDate.of(2026, 11, 1), null, new BigDecimal("50000"), List.of(stop1, stop2));
            var ownerView = new ItineraryView(10L, "Đà Lạt cuối tuần", "Cuối tuần cùng gia đình", "Đà Lạt",
                    LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 2),
                    new BigDecimal("6000000"), 4, TripTravelStyle.BALANCED, "Cà phê", TripStatus.DRAFT, false, true,
                    new BigDecimal("50000"), List.of(day1));
            var memberView = new ItineraryView(10L, "Đà Lạt cuối tuần", "Cuối tuần cùng gia đình", "Đà Lạt",
                    LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 2),
                    new BigDecimal("6000000"), 4, TripTravelStyle.BALANCED, "Cà phê", TripStatus.DRAFT, false, false,
                    new BigDecimal("50000"), List.of(day1));

            java.util.Map<String, Object> baseVars = new java.util.HashMap<>();
            baseVars.put(org.thymeleaf.spring6.naming.SpringContextVariableNames.THYMELEAF_REQUEST_CONTEXT,
                    new org.thymeleaf.spring6.context.webmvc.SpringWebMvcThymeleafRequestContext(
                            new org.springframework.web.servlet.support.RequestContext(req, res, servletContext, baseVars), req));

            var ownerCtx = new org.thymeleaf.context.WebContext(exchange, java.util.Locale.forLanguageTag("vi-VN"), baseVars);
            ownerCtx.setVariable("it", ownerView);
            ownerCtx.setVariable("vehicles", com.vietmate.itinerary.entity.VehicleType.values());
            ownerCtx.setVariable("canRateAiTrip", true);
            ownerCtx.setVariable("aiRatingForm", new AiItineraryRatingForm());
            ownerCtx.setVariable("aiCoinBalance", 30);
            String ownerHtml = engine.process("itinerary/itinerary-edit", ownerCtx);
            assertThat(ownerHtml)
                    .contains("it-tab")
                    .contains("it-leg")
                    .contains("/itineraries/10/days/100/reorder")
                    .contains("google.com/maps/dir")
                    .contains("google.com/maps/search")
                    .contains("Mở trong Google Maps")
                    .contains("Hồ Xuân Hương")
                    .contains("Xe khách")
                    .contains("class=\"vm-add\">Thêm địa điểm</summary>")
                    .contains("Mở khóa")
                    .contains("Tạo lại toàn bộ các ngày")
                    .contains("/itineraries/10/feasibility/check")
                    .contains("ai-rate-card")
                    .doesNotContain("Bản đồ &amp; Lộ trình")
                    .doesNotContain("Làm lại ngày")
                    .doesNotContain("Tóm tắt các điểm dừng");

            var memberCtx = new org.thymeleaf.context.WebContext(exchange, java.util.Locale.forLanguageTag("vi-VN"), baseVars);
            memberCtx.setVariable("it", memberView);
            memberCtx.setVariable("vehicles", com.vietmate.itinerary.entity.VehicleType.values());
            String memberHtml = engine.process("itinerary/itinerary-edit", memberCtx);
            assertThat(memberHtml)
                    .contains("Chỉ chủ chuyến được sửa lịch trình")
                    .contains("Mở trong Google Maps")
                    .doesNotContain("class=\"vm-add\">Thêm địa điểm</summary>");

            // 2. Render /itineraries/{id}/route
            var rStop1 = new com.vietmate.place.dto.TripRouteView.Stop(1, 1, "Hồ Xuân Hương", "Đà Lạt", 11.9416, 108.4383,
                    java.time.LocalTime.of(8, 0), java.time.LocalTime.of(10, 0));
            var rStop2 = new com.vietmate.place.dto.TripRouteView.Stop(2, 2, "Chợ Đà Lạt", "Đà Lạt", 11.9428, 108.4369,
                    java.time.LocalTime.of(18, 0), java.time.LocalTime.of(19, 30));
            var leg = new com.vietmate.place.dto.TripRouteView.Leg(1, rStop1, rStop2, 1200, 5, null, false, null);
            var tl1 = new com.vietmate.place.dto.TripRouteView.TimelineItem(1, 0, "Hồ Xuân Hương", "Đà Lạt", true,
                    java.time.LocalTime.of(8, 0), java.time.LocalTime.of(10, 0), leg);
            var tl2 = new com.vietmate.place.dto.TripRouteView.TimelineItem(2, 1, "Chợ Đà Lạt", "Đà Lạt", true,
                    java.time.LocalTime.of(18, 0), java.time.LocalTime.of(19, 30), null);
            var routeView = new com.vietmate.place.dto.TripRouteView(10L, "Đà Lạt cuối tuần", "Đà Lạt", 1,
                    LocalDate.of(2026, 11, 1), com.vietmate.place.dto.TravelMode.DRIVE,
                    List.of(new com.vietmate.place.dto.TripRouteView.DayTab(100L, 1, LocalDate.of(2026, 11, 1), 2, 2)),
                    List.of(rStop1, rStop2), 0, List.of(leg), 1200, 5, List.of(), null, List.of(tl1, tl2));

            var routeCtx = new org.thymeleaf.context.WebContext(exchange, java.util.Locale.forLanguageTag("vi-VN"), baseVars);
            routeCtx.setVariable("routeView", routeView);
            routeCtx.setVariable("modes", com.vietmate.place.dto.TravelMode.values());
            routeCtx.setVariable("selectedDayId", 100L);
            routeCtx.setVariable("types", List.of("tourist_attraction", "restaurant"));
            routeCtx.setVariable("browserKey", "");
            String routeHtml = engine.process("place/trip-route", routeCtx);
            assertThat(routeHtml)
                    .contains("Mở lộ trình trong Google Maps")
                    .contains("/itineraries/10/feasibility/check")
                    .contains("google.com/maps/dir")
                    .contains("google.com/maps/search")
                    .doesNotContain("← Xem lịch trình");

            // 3. Render /itineraries/{id}/edit
            ItineraryForm editForm = new ItineraryForm();
            editForm.setTitle("Đà Lạt cuối tuần");
            editForm.setDestination("Đà Lạt");
            editForm.setDayCount(3);
            editForm.setNightCount(2);
            editForm.setPartySize(4);
            editForm.setBudgetPerPerson(new BigDecimal("2500000"));
            editForm.setTravelStyle(TripTravelStyle.BALANCED);
            java.util.Map<String, Object> editModel = new java.util.HashMap<>();
            editModel.put("tripId", 10L);
            editModel.put("form", editForm);
            editModel.put("styles", TripTravelStyle.values());
            editModel.put(BindingResult.MODEL_KEY_PREFIX + "form", new BeanPropertyBindingResult(editForm, "form"));
            req.setAttribute(org.thymeleaf.spring6.naming.SpringContextVariableNames.THYMELEAF_FIELD_BIND_STATUS, null);
            var editReqCtx = new org.springframework.web.servlet.support.RequestContext(req, res, servletContext, editModel);
            editModel.put(org.thymeleaf.spring6.naming.SpringContextVariableNames.THYMELEAF_REQUEST_CONTEXT,
                    new org.thymeleaf.spring6.context.webmvc.SpringWebMvcThymeleafRequestContext(editReqCtx, req));
            var editCtx = new org.thymeleaf.context.WebContext(exchange, java.util.Locale.forLanguageTag("vi-VN"), editModel);
            String editHtml = engine.process("itinerary/itinerary-info", editCtx);
            assertThat(editHtml)
                    .contains("budgetSlider")
                    .contains("Chi phí chưa bao gồm đi lại/di chuyển.")
                    .contains("eiCustomBudgetBtn")
                    .contains("nightStdBtn")
                    .contains(".ei-field > label")
                    .doesNotContain("ei-wrap")
                    .contains("Lưu thay đổi");

            // 4. Render /trips/{id}/regenerate (with preview)
            RegenerateForm rgForm = new RegenerateForm(1, RegenerateScope.EVENING, "Quán ăn gần hơn");
            RegeneratePreview preview = new RegeneratePreview(
                    10L, 1, RegenerateScope.EVENING, "Quán ăn gần hơn",
                    List.of(new RegeneratePreview.ExistingItem(6L, 2, "Chợ Đà Lạt", "Đà Lạt",
                            java.time.LocalTime.of(18, 0), java.time.LocalTime.of(19, 30), BigDecimal.ZERO, false)),
                    List.of(new AiItineraryPlan.PlanActivity("EVENING", "18:00", "19:30", "p-1",
                            "Lẩu gà lá é Tao Ngộ", 200000L, "Gần trung tâm")),
                    "[]");
            java.util.Map<String, Object> rgModel = new java.util.HashMap<>();
            rgModel.put("it", ownerView);
            rgModel.put("form", rgForm);
            rgModel.put("scopes", RegenerateScope.values());
            rgModel.put("preview", preview);
            rgModel.put(BindingResult.MODEL_KEY_PREFIX + "form", new BeanPropertyBindingResult(rgForm, "form"));
            var rgReqCtx = new org.springframework.web.servlet.support.RequestContext(req, res, servletContext, rgModel);
            rgModel.put(org.thymeleaf.spring6.naming.SpringContextVariableNames.THYMELEAF_REQUEST_CONTEXT,
                    new org.thymeleaf.spring6.context.webmvc.SpringWebMvcThymeleafRequestContext(rgReqCtx, req));
            var rgCtx = new org.thymeleaf.context.WebContext(exchange, java.util.Locale.forLanguageTag("vi-VN"), rgModel);
            String rgHtml = engine.process("ai/regenerate-section", rgCtx);
            assertThat(rgHtml)
                    .contains("rgDayPills")
                    .contains("rgOvertimeNotice")
                    .contains("rgToggleConfigBtn")
                    .doesNotContain("<details")
                    .contains("Lẩu gà lá é Tao Ngộ")
                    .contains("Áp dụng phương án này");

            // 4b. Render /trips/{id}/regenerate with ALL_TRIP day-by-day preview
            RegenerateForm fullRgForm = new RegenerateForm(1, RegenerateScope.ALL_TRIP, "Đổi mới toàn bộ");
            RegeneratePreview fullPreview = new RegeneratePreview(
                    10L, 1, RegenerateScope.ALL_TRIP, "Đổi mới toàn bộ",
                    List.of(), List.of(), "{}",
                    List.of(new RegeneratePreview.DayComparison(
                            1, "Khám phá trung tâm Đà Lạt",
                            List.of(new RegeneratePreview.ExistingItem(5L, 1, "Hồ Xuân Hương", "Đà Lạt",
                                    java.time.LocalTime.of(8, 0), java.time.LocalTime.of(10, 0), BigDecimal.ZERO, true)),
                            List.of(new AiItineraryPlan.PlanActivity("AFTERNOON", "14:00", "16:00", "p-2",
                                    "Thung lũng Tình Yêu", 250000L, "Cảnh đẹp"))
                    )));
            java.util.Map<String, Object> fullRgModel = new java.util.HashMap<>(rgModel);
            fullRgModel.put("form", fullRgForm);
            fullRgModel.put("preview", fullPreview);
            fullRgModel.put(BindingResult.MODEL_KEY_PREFIX + "form", new BeanPropertyBindingResult(fullRgForm, "form"));
            var fullRgReqCtx = new org.springframework.web.servlet.support.RequestContext(req, res, servletContext, fullRgModel);
            fullRgModel.put(org.thymeleaf.spring6.naming.SpringContextVariableNames.THYMELEAF_REQUEST_CONTEXT,
                    new org.thymeleaf.spring6.context.webmvc.SpringWebMvcThymeleafRequestContext(fullRgReqCtx, req));
            var fullRgCtx = new org.thymeleaf.context.WebContext(exchange, java.util.Locale.forLanguageTag("vi-VN"), fullRgModel);
            String fullRgHtml = engine.process("ai/regenerate-section", fullRgCtx);
            assertThat(fullRgHtml)
                    .contains("Tất cả các ngày")
                    .contains("Thung lũng Tình Yêu")
                    .contains("Giữ nguyên");

            // 5. Render /ai/coins (AI Coin Wallet, Tasks & Ledger)
            AiWalletSummaryView walletSummary = new AiWalletSummaryView(
                    27, 42, 15, false,
                    List.of(new AiWalletSummaryView.UnratedAiTrip(10L, "Đà Lạt cuối tuần", "Đà Lạt", 2)),
                    List.of(new AiWalletSummaryView.ReviewablePlace(10L, "Đà Lạt cuối tuần", 5L, "gp_hxh", "Hồ Xuân Hương", "Đà Lạt")),
                    5, 1,
                    List.of(new AiWalletSummaryView.TxItem(1L, com.vietmate.ai.entity.AiCoinTxType.SIGNUP_BONUS,
                            15, 15, null, "Tặng 15 Xu AI đăng nhập lần đầu", LocalDateTime.of(2026, 11, 25, 8, 0)))
            );
            var coinsCtx = new org.thymeleaf.context.WebContext(exchange, java.util.Locale.forLanguageTag("vi-VN"), baseVars);
            coinsCtx.setVariable("wallet", walletSummary);
            coinsCtx.setVariable("placeReviewForm", new AiPlaceReviewForm());
            String coinsHtml = engine.process("ai/coins", coinsCtx);
            assertThat(coinsHtml)
                    .contains("Ví Xu AI")
                    .contains("27")
                    .contains("/id-verifications")
                    .contains("+15 Xu")
                    .contains("+30 Xu")
                    .contains("/ai/coins/checkin")
                    .contains("/ai/coins/claim-community")
                    .contains("/ai/coins/place-review")
                    .contains("Hồ Xuân Hương")
                    .contains("Tặng 15 Xu AI đăng nhập lần đầu");

            // 6. Render /itineraries/new (Việc 1: Special Requirements Pop-up + Tags)
            ItineraryForm newForm = new ItineraryForm();
            newForm.setDestination("Đà Nẵng");
            newForm.setDayCount(3);
            newForm.setNightCount(2);
            newForm.setPartySize(4);
            newForm.setSpecialRequestCodes(List.of("elderly", "kids"));
            java.util.Map<String, Object> newModel = new java.util.HashMap<>();
            newModel.put("form", newForm);
            newModel.put("aiMode", true);
            newModel.put("aiPrompt", "Ngày đầu bắt đầu lúc 11:00");
            newModel.put("styles", TripTravelStyle.values());
            newModel.put("specialRequestGroups", com.vietmate.ai.service.SpecialRequestCatalog.groupedOptions());
            newModel.put("specialRequestConflicts", com.vietmate.ai.service.SpecialRequestCatalog.conflictRules());
            newModel.put(BindingResult.MODEL_KEY_PREFIX + "form", new BeanPropertyBindingResult(newForm, "form"));
            var newReqCtx = new org.springframework.web.servlet.support.RequestContext(req, res, servletContext, newModel);
            newModel.put(org.thymeleaf.spring6.naming.SpringContextVariableNames.THYMELEAF_REQUEST_CONTEXT,
                    new org.thymeleaf.spring6.context.webmvc.SpringWebMvcThymeleafRequestContext(newReqCtx, req));
            var newCtx = new org.thymeleaf.context.WebContext(exchange, java.util.Locale.forLanguageTag("vi-VN"), newModel);
            String newHtml = engine.process("itinerary/new-itinerary", newCtx);
            assertThat(newHtml)
                    .contains("Thêm yêu cầu đặc biệt")
                    .contains("specialReqOverlay")
                    .contains("Người đi cùng")
                    .contains("Sức khỏe và nhịp độ")
                    .doesNotContain("data-label=\"Ăn chay\"")
                    .contains("Bỏ chọn tất cả")
                    .contains("Xác nhận")
                    .contains("Yêu cầu khác")
                    .contains("name=\"specialRequestCodes\"")
                    .contains("value=\"elderly\"");
        } finally {
            org.springframework.security.core.context.SecurityContextHolder.clearContext();
        }
    }
}
