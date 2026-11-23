package com.vietmate.advertising.dto;

import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.service.AdRules;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Partner profile (UC133 register, UC134 update); the business licence file is a separate request part (BR-34). */
public class PartnerForm {

    @NotBlank(message = "Hãy nhập tên doanh nghiệp.")
    @Size(max = 150, message = "Tên doanh nghiệp tối đa 150 ký tự.")
    private String businessName;

    @NotNull(message = "Hãy chọn loại hình kinh doanh.")
    private AdEnums.BusinessType businessType;

    @NotBlank(message = "Hãy nhập mã số thuế.")
    @Pattern(regexp = AdRules.TAX_CODE_PATTERN, message = AdRules.MSG114)
    private String taxCode;

    @Size(max = 300, message = "Địa chỉ tối đa 300 ký tự.")
    private String address;

    @NotBlank(message = "Hãy nhập số điện thoại liên hệ.")
    @Pattern(regexp = "^0[0-9]{9,10}$", message = "Số điện thoại gồm 10 – 11 chữ số, bắt đầu bằng 0.")
    private String phoneNumber;

    @NotBlank(message = "Hãy nhập email liên hệ.")
    @Email(regexp = "^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$", message = "Email không hợp lệ.")
    @Size(max = 100, message = "Email tối đa 100 ký tự.")
    private String contactEmail;

    public String getBusinessName() { return businessName; }
    public void setBusinessName(String businessName) { this.businessName = businessName; }
    public AdEnums.BusinessType getBusinessType() { return businessType; }
    public void setBusinessType(AdEnums.BusinessType businessType) { this.businessType = businessType; }
    public String getTaxCode() { return taxCode; }
    public void setTaxCode(String taxCode) { this.taxCode = taxCode; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getPhoneNumber() { return phoneNumber; }
    public void setPhoneNumber(String phoneNumber) { this.phoneNumber = phoneNumber; }
    public String getContactEmail() { return contactEmail; }
    public void setContactEmail(String contactEmail) { this.contactEmail = contactEmail; }
}
