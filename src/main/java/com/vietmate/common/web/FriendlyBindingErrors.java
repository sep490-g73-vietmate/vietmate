package com.vietmate.common.web;

import org.springframework.beans.PropertyAccessException;
import org.springframework.beans.TypeMismatchException;
import org.springframework.util.ObjectUtils;
import org.springframework.util.StringUtils;
import org.springframework.validation.BindingResult;
import org.springframework.validation.DefaultBindingErrorProcessor;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.InitBinder;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * DEF-116: a value that cannot be converted (letters in a number, time or list field, sent without the browser check)
 * keeps its message codes, so {@code th:errors} still reads messages/common.properties, but its default message is
 * now Vietnamese instead of Spring's English "Failed to convert property value …". Controllers that show
 * {@code getDefaultMessage()} of the first error (add activity, AI form, history, ads …) therefore show Vietnamese too.
 * Nothing about what is accepted changes: the value is still refused and nothing is saved.
 */
@ControllerAdvice
public class FriendlyBindingErrors {

    static final String NUMBER = "Giá trị số không hợp lệ.";
    static final String DATE = "Ngày không hợp lệ. Vui lòng kiểm tra lại định dạng ngày.";
    static final String DATE_TIME = "Ngày giờ không hợp lệ. Vui lòng kiểm tra lại.";
    static final String TIME = "Giờ không hợp lệ. Vui lòng kiểm tra lại.";
    static final String OTHER = "Giá trị không hợp lệ.";

    @InitBinder
    public void useFriendlyMessages(WebDataBinder binder) {
        binder.setBindingErrorProcessor(new Processor());
    }

    /** Same as Spring's processor, only the default message differs. */
    static final class Processor extends DefaultBindingErrorProcessor {
        @Override
        public void processPropertyAccessException(PropertyAccessException ex, BindingResult bindingResult) {
            String field = ex.getPropertyName();
            if (field == null) {
                super.processPropertyAccessException(ex, bindingResult);
                return;
            }
            String[] codes = bindingResult.resolveMessageCodes(ex.getErrorCode(), field);
            Object[] arguments = getArgumentsForBindError(bindingResult.getObjectName(), field);
            Object rejected = ex.getValue();
            if (ObjectUtils.isArray(rejected)) {
                rejected = StringUtils.arrayToCommaDelimitedString(ObjectUtils.toObjectArray(rejected));
            }
            FieldError error = new FieldError(bindingResult.getObjectName(), field, rejected, true, codes, arguments,
                    messageFor(ex));
            error.wrap(ex);
            bindingResult.addError(error);
        }
    }

    static String messageFor(PropertyAccessException ex) {
        Class<?> type = ex instanceof TypeMismatchException tme ? tme.getRequiredType() : null;
        if (type == null) {
            return OTHER;
        }
        if (Number.class.isAssignableFrom(type) || (type.isPrimitive() && type != boolean.class && type != char.class)) {
            return NUMBER;
        }
        if (type == LocalDate.class) {
            return DATE;
        }
        if (type == LocalDateTime.class) {
            return DATE_TIME;
        }
        if (type == LocalTime.class) {
            return TIME;
        }
        return OTHER;   // lists (e.g. the people who share an expense), enums and anything else
    }
}
