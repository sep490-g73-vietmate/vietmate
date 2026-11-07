package com.vietmate.common.exception;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.ModelAndView;

import java.util.NoSuchElementException;

import static org.assertj.core.api.Assertions.assertThat;

/** Task 2.2: unhandled errors end on the friendly error pages with the right status. */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/trips/7");
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @Test
    void unexpectedErrorsShowThe500PageWithoutDetails() {
        ModelAndView mav = handler.unexpected(new IllegalStateException("db password wrong"), request, response);

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(mav.getViewName()).isEqualTo("error/500");
        assertThat(mav.getModel()).containsEntry("status", 500).doesNotContainKey("message");
    }

    @Test
    void missingDataAndForbiddenPagesUseTheir404And403Pages() {
        assertThat(handler.notFound(new NoSuchElementException(), request, response).getViewName()).isEqualTo("error/404");
        assertThat(response.getStatus()).isEqualTo(404);

        MockHttpServletResponse forbidden = new MockHttpServletResponse();
        assertThat(handler.forbidden(new AccessDeniedException("no"), request, forbidden).getViewName()).isEqualTo("error/403");
        assertThat(forbidden.getStatus()).isEqualTo(403);
    }

    @Test
    void businessRulesShowTheirMessageAs400() {
        ModelAndView mav = handler.businessRule(new BusinessException("Chuyến đi đã đủ thành viên"), response);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(mav.getModel()).containsEntry("message", "Chuyến đi đã đủ thành viên");
    }

    @Test
    void responseStatusKeepsTheStatusButHides500Reasons() {
        ModelAndView notFound = handler.withStatus(new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy người dùng"),
                response);
        assertThat(notFound.getViewName()).isEqualTo("error/404");
        assertThat(notFound.getModel()).containsEntry("message", "Không tìm thấy người dùng");

        ModelAndView failed = handler.withStatus(new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "stack"),
                new MockHttpServletResponse());
        assertThat(failed.getViewName()).isEqualTo("error/500");
        assertThat(failed.getModel()).doesNotContainKey("message");
    }
}
