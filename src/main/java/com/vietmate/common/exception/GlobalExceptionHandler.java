package com.vietmate.common.exception;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.NoSuchElementException;

/**
 * Errors that a controller does not handle itself end here (FE-01). The user sees a friendly page
 * (templates/error/*.html); unexpected errors are logged with the request so they can be debugged.
 * A controller-level {@code @ExceptionHandler} still wins over these handlers.
 */
@ControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler({NotFoundException.class, NoSuchElementException.class, NoResourceFoundException.class})
    public ModelAndView notFound(Exception e, HttpServletRequest request, HttpServletResponse response) {
        log.debug("404 {} {}: {}", request.getMethod(), request.getRequestURI(), e.getMessage());
        return page(response, HttpStatus.NOT_FOUND, "error/404", null);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ModelAndView forbidden(AccessDeniedException e, HttpServletRequest request, HttpServletResponse response) {
        log.info("403 {} {} user={}: {}", request.getMethod(), request.getRequestURI(),
                request.getRemoteUser(), e.getMessage());
        return page(response, HttpStatus.FORBIDDEN, "error/403", null);
    }

    @ExceptionHandler(BusinessException.class)
    public ModelAndView businessRule(BusinessException e, HttpServletResponse response) {
        return page(response, HttpStatus.BAD_REQUEST, "error", e.getMessage());
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ModelAndView uploadTooLarge(HttpServletResponse response) {
        return page(response, HttpStatus.PAYLOAD_TOO_LARGE, "error", "Tệp tải lên vượt quá dung lượng cho phép (5 MB).");
    }

    @ExceptionHandler({MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class})
    public ModelAndView badRequest(Exception e, HttpServletRequest request, HttpServletResponse response) {
        if (e instanceof MethodArgumentTypeMismatchException m && m.getParameter().hasParameterAnnotation(PathVariable.class)) {
            // /users/abc or /profile/id-verification: such a page does not exist
            return page(response, HttpStatus.NOT_FOUND, "error/404", null);
        }
        log.debug("400 {} {}: {}", request.getMethod(), request.getRequestURI(), e.getMessage());
        return page(response, HttpStatus.BAD_REQUEST, "error", "Yêu cầu không hợp lệ. Vui lòng kiểm tra lại dữ liệu.");
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ModelAndView methodNotAllowed(HttpServletResponse response) {
        return page(response, HttpStatus.METHOD_NOT_ALLOWED, "error", "Thao tác này không được hỗ trợ.");
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ModelAndView withStatus(ResponseStatusException e, HttpServletResponse response) {
        HttpStatus status = HttpStatus.resolve(e.getStatusCode().value());
        if (status == null) {
            status = HttpStatus.INTERNAL_SERVER_ERROR;
        }
        String view = switch (status) {
            case NOT_FOUND -> "error/404";
            case FORBIDDEN -> "error/403";
            case INTERNAL_SERVER_ERROR -> "error/500";
            default -> "error";
        };
        return page(response, status, view, status.is4xxClientError() ? e.getReason() : null);
    }

    @ExceptionHandler(Exception.class)
    public ModelAndView unexpected(Exception e, HttpServletRequest request, HttpServletResponse response) {
        log.error("500 {} {} user={}", request.getMethod(), request.getRequestURI(), request.getRemoteUser(), e);
        return page(response, HttpStatus.INTERNAL_SERVER_ERROR, "error/500", null);
    }

    private static ModelAndView page(HttpServletResponse response, HttpStatus status, String view, String message) {
        response.setStatus(status.value());
        ModelAndView mav = new ModelAndView(view);
        mav.setStatus(status);
        mav.addObject("status", status.value());
        if (message != null) {
            mav.addObject("message", message);
        }
        return mav;
    }
}
