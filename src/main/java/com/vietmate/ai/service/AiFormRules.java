package com.vietmate.ai.service;

import com.vietmate.itinerary.dto.ItineraryForm;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;

/**
 * Checks of the "create with AI" form (UC041), shared by the page and by the background job (DEF-104), so a wrong
 * value is refused at once with the same message instead of failing after the AI has answered.
 */
public final class AiFormRules {

    private AiFormRules() {
    }

    /** First problem of the form, or null when it can be sent to the AI. */
    public static String firstProblem(ItineraryForm form, BindingResult binding) {
        String rule = firstProblem(form);
        if (rule != null || binding == null) {
            return rule;
        }
        return binding.getFieldErrors().stream()
                .filter(fe -> !"title".equals(fe.getField()))   // the AI writes the title when it is left empty
                .findFirst()
                .map(AiFormRules::messageOf)
                .orElse(null);
    }

    private static String messageOf(FieldError fe) {
        return fe.isBindingFailure() || fe.getDefaultMessage() == null ? "Dữ liệu nhập chưa hợp lệ." : fe.getDefaultMessage();
    }

    public static String firstProblem(ItineraryForm form) {
        if (form == null || form.getDestination() == null || form.getDestination().isBlank()) {
            return "Vui lòng nhập điểm đến.";
        }
        // DR-08: the number of days is required, the start date is optional (fixed when the trip is published).
        int days = form.days();
        if (days < 1 || days > AiCoinPricing.MAX_AI_DAYS) {
            return "Tạo bằng AI hỗ trợ chuyến từ 1 đến " + AiCoinPricing.MAX_AI_DAYS + " ngày.";
        }
        int nights = form.nights();
        if (nights != days && nights != days - 1) {
            return "Số đêm phải bằng số ngày hoặc ít hơn một (ví dụ 3 ngày 2 đêm).";
        }
        if (isNegative(form.getBudget()) || isNegative(form.getBudgetPerPerson()) || isNegative(form.getBudgetMinPerPerson())) {
            return "Ngân sách không được âm.";
        }
        if (form.getBudgetMinPerPerson() != null && form.getBudgetPerPerson() != null
                && form.getBudgetPerPerson().compareTo(form.getBudgetMinPerPerson()) < 0) {
            return "Ngân sách mỗi người: mức \"đến\" không được nhỏ hơn mức \"từ\".";
        }
        if (form.getPartySize() == null || form.getPartySize() < 1 || form.getPartySize() > 50) {
            return "Số người đi phải từ 1 đến 50.";
        }
        return null;
    }

    private static boolean isNegative(java.math.BigDecimal v) {
        return v != null && v.signum() < 0;
    }
}
