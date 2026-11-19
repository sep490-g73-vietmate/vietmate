package com.vietmate.advertising.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;

/** UC142 Submit Payment: the bank transfer the partner made for one statement (W11-4.4). The receipt is a file part. */
public class PaymentForm {

    @NotNull(message = "Hãy nhập số tiền đã chuyển.")
    @DecimalMin(value = "1", message = "Số tiền phải lớn hơn 0.")
    private BigDecimal amount;

    @NotBlank(message = "Hãy nhập mã giao dịch ngân hàng.")
    @Size(max = 50, message = "Mã giao dịch tối đa 50 ký tự.")
    private String bankReference;

    @NotNull(message = "Hãy chọn ngày chuyển khoản.")
    @PastOrPresent(message = "Ngày chuyển khoản không được ở tương lai.")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate transferredOn;

    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public String getBankReference() { return bankReference; }
    public void setBankReference(String bankReference) { this.bankReference = bankReference; }
    public LocalDate getTransferredOn() { return transferredOn; }
    public void setTransferredOn(LocalDate transferredOn) { this.transferredOn = transferredOn; }
}
