package com.vietmate.expense.dto;

import com.vietmate.expense.entity.ExpenseCategory;
import com.vietmate.expense.entity.SplitType;
import jakarta.validation.constraints.*;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Add / edit expense form (SCR-31). With CUSTOM, {@code customAmounts} holds the part of each chosen member. */
public class ExpenseForm {

    @NotBlank(message = "Vui lòng nhập nội dung khoản chi.")
    @Size(max = 255, message = "Nội dung tối đa 255 ký tự.")
    private String description;

    @NotNull(message = "Vui lòng nhập số tiền.")
    @DecimalMin(value = "1", message = "Số tiền phải lớn hơn 0.")
    @DecimalMax(value = "999999999999", message = "Số tiền quá lớn.")
    @Digits(integer = 12, fraction = 0, message = "Số tiền phải là số nguyên (đồng).")
    private BigDecimal amount;

    @NotNull(message = "Vui lòng chọn hạng mục.")
    private ExpenseCategory category = ExpenseCategory.OTHER;

    @NotNull(message = "Vui lòng chọn ngày chi.")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate expenseDate;

    @NotNull(message = "Vui lòng chọn người trả tiền.")
    private Long payerId;

    @NotNull
    private SplitType splitType = SplitType.EQUAL;

    @NotEmpty(message = "Chọn ít nhất một người cùng chịu khoản chi.")
    private List<Long> participantIds = new ArrayList<>();

    private Map<Long, BigDecimal> customAmounts = new HashMap<>();

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public ExpenseCategory getCategory() { return category; }
    public void setCategory(ExpenseCategory category) { this.category = category; }
    public LocalDate getExpenseDate() { return expenseDate; }
    public void setExpenseDate(LocalDate expenseDate) { this.expenseDate = expenseDate; }
    public Long getPayerId() { return payerId; }
    public void setPayerId(Long payerId) { this.payerId = payerId; }
    public SplitType getSplitType() { return splitType; }
    public void setSplitType(SplitType splitType) { this.splitType = splitType; }
    public List<Long> getParticipantIds() { return participantIds; }
    public void setParticipantIds(List<Long> participantIds) { this.participantIds = participantIds; }
    public Map<Long, BigDecimal> getCustomAmounts() { return customAmounts; }
    public void setCustomAmounts(Map<Long, BigDecimal> customAmounts) { this.customAmounts = customAmounts; }
}
