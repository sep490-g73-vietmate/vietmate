package com.vietmate.common.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.MutablePropertyValues;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.WebDataBinder;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** DEF-116: letters in a number, time or list field give a Vietnamese default message and keep the message codes. */
class FriendlyBindingErrorsTest {

    public static class Form {
        private Integer dayCount;
        private BigDecimal estimatedCost;
        private LocalTime startTime;
        private List<Long> participantIds = new ArrayList<>();
        private String title;

        public Integer getDayCount() { return dayCount; }
        public void setDayCount(Integer dayCount) { this.dayCount = dayCount; }
        public BigDecimal getEstimatedCost() { return estimatedCost; }
        public void setEstimatedCost(BigDecimal estimatedCost) { this.estimatedCost = estimatedCost; }
        public LocalTime getStartTime() { return startTime; }
        public void setStartTime(LocalTime startTime) { this.startTime = startTime; }
        public List<Long> getParticipantIds() { return participantIds; }
        public void setParticipantIds(List<Long> participantIds) { this.participantIds = participantIds; }
        public String getTitle() { return title; }
        public void setTitle(String title) { this.title = title; }
    }

    private BindingResult bind(String field, String value) {
        Form form = new Form();
        WebDataBinder binder = new WebDataBinder(form, "form");
        binder.setConversionService(new org.springframework.format.support.DefaultFormattingConversionService());
        new FriendlyBindingErrors().useFriendlyMessages(binder);
        MutablePropertyValues values = new MutablePropertyValues();
        values.add(field, value);
        binder.bind(values);
        return binder.getBindingResult();
    }

    @Test
    void lettersInANumberFieldGiveAVietnameseMessageAndKeepTheCodes() {
        BindingResult result = bind("dayCount", "abc");
        FieldError error = result.getFieldError("dayCount");
        assertThat(error).isNotNull();
        assertThat(error.getDefaultMessage()).isEqualTo(FriendlyBindingErrors.NUMBER);
        assertThat(error.getCodes()).contains("typeMismatch.java.lang.Integer");
        assertThat(error.getRejectedValue()).isEqualTo("abc");

        assertThat(bind("estimatedCost", "abc").getFieldError("estimatedCost").getDefaultMessage())
                .isEqualTo(FriendlyBindingErrors.NUMBER);
    }

    @Test
    void wrongTimeAndListValuesAreVietnameseToo() {
        assertThat(bind("startTime", "25:00").getFieldError("startTime").getDefaultMessage())
                .isEqualTo(FriendlyBindingErrors.TIME);
        String listMessage = bind("participantIds", "abc").getFieldError("participantIds").getDefaultMessage();
        assertThat(listMessage).isIn(FriendlyBindingErrors.NUMBER, FriendlyBindingErrors.OTHER);
        assertThat(listMessage).doesNotContain("Failed to convert");
    }

    @Test
    void validValuesStillBindWithoutErrors() {
        assertThat(bind("dayCount", "3").hasErrors()).isFalse();
        assertThat(bind("startTime", "09:30").hasErrors()).isFalse();
        assertThat(bind("title", "abc").hasErrors()).isFalse();
    }
}
