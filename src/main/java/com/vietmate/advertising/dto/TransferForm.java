package com.vietmate.advertising.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

/** UC142 Report Bank Transfer. The receipt image is the request part "receipt" (optional). */
public class TransferForm {

    @NotBlank(message = "Hãy nhập mã giao dịch ngân hàng.")
    @Size(max = 50, message = "Mã giao dịch tối đa 50 ký tự.")
    @Pattern(regexp = "^[A-Za-z0-9._-]+$", message = "Mã giao dịch chỉ gồm chữ, số và . _ -")
    private String bankReference;

    @NotNull(message = "Hãy nhập thời điểm chuyển khoản.")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private LocalDateTime transferredAt;

    public String getBankReference() { return bankReference; }
    public void setBankReference(String bankReference) { this.bankReference = bankReference; }
    public LocalDateTime getTransferredAt() { return transferredAt; }
    public void setTransferredAt(LocalDateTime transferredAt) { this.transferredAt = transferredAt; }
}
