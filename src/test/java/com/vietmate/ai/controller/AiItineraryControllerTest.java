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
        when(currentUserService.requireUserId("tung@vietmate.vn")).thenReturn(1L);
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

        when(aiItineraryService.generateItinerary(1L, form, "Ưu tiên cafe")).thenReturn(10L);

        String res = controller.generateWithAi(form, br, "Ưu tiên cafe", auth, model, ra);

        assertThat(res).isEqualTo("redirect:/itineraries/10");
        assertThat(ra.getFlashAttributes()).containsKey("successMessage");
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

        when(aiItineraryService.generateItinerary(1L, form, null))
                .thenThrow(new AiRuleException("Không kết nối được dịch vụ AI lúc này."));

        String res = controller.generateWithAi(form, br, null, auth, model, ra);

        assertThat(res).isEqualTo("itinerary/new-itinerary");
        assertThat(model.getAttribute("errorMessage")).isEqualTo("Không kết nối được dịch vụ AI lúc này.");
        assertThat(model.getAttribute("aiMode")).isEqualTo(true);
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
        String html = engine.process(
                "<div th:replace=\"~{ai/fragments/feasibility :: panel(${it}, ${feasibility})}\"></div>", ctx);
        assertThat(html).contains("feasibility-panel").contains("95").contains("/itineraries/10/feasibility/check");
    }
}
