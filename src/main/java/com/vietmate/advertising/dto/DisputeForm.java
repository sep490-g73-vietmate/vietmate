package com.vietmate.advertising.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/** UC153 Dispute Click Charges. */
public class DisputeForm {

    @NotNull(message = "Hãy chọn ngày bắt đầu.")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate fromDate;

    @NotNull(message = "Hãy chọn ngày kết thúc.")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate toDate;

    @NotBlank(message = "Hãy mô tả vì sao phí click bị sai.")
    @Size(max = 1000, message = "Nội dung tối đa 1.000 ký tự.")
    private String content;

    public LocalDate getFromDate() { return fromDate; }
    public void setFromDate(LocalDate fromDate) { this.fromDate = fromDate; }
    public LocalDate getToDate() { return toDate; }
    public void setToDate(LocalDate toDate) { this.toDate = toDate; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
}
