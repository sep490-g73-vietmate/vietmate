package com.vietmate.advertising.dto;

import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.entity.Partner;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** SCR-47 Partner Profile form: register (UC133) and update (UC134). Columns of table partners. */
public class PartnerForm {

    @NotBlank(message = "Hãy nhập tên đơn vị.")
    @Size(max = 150, message = "Tên đơn vị tối đa 150 ký tự.")
    private String businessName;

    @NotNull(message = "Hãy chọn loại hình kinh doanh.")
    private AdEnums.BusinessType businessType;

    @Size(max = 300, message = "Địa chỉ tối đa 300 ký tự.")
    private String address;

    /** Vietnamese phone: 0 or +84 followed by 9 digits; spaces and dots are removed before checking. */
    @NotBlank(message = "Hãy nhập số điện thoại liên hệ.")
    @Pattern(regexp = "^\\s*(\\+84|0)[\\d .]{9,13}\\s*$", message = "Số điện thoại không hợp lệ.")
    private String phoneNumber;

    @NotBlank(message = "Hãy nhập email liên hệ.")
    @Email(message = "Email liên hệ không hợp lệ.")
    @Size(max = 100, message = "Email tối đa 100 ký tự.")
    private String contactEmail;

    /** The form filled with a saved profile (UC134). */
    public static PartnerForm of(Partner p) {
        PartnerForm f = new PartnerForm();
        f.businessName = p.getBusinessName();
        f.businessType = p.getBusinessType();
        f.address = p.getAddress();
        f.phoneNumber = p.getPhoneNumber();
        f.contactEmail = p.getContactEmail();
        return f;
    }

    public String getBusinessName() { return businessName; }
    public void setBusinessName(String businessName) { this.businessName = businessName; }
    public AdEnums.BusinessType getBusinessType() { return businessType; }
    public void setBusinessType(AdEnums.BusinessType businessType) { this.businessType = businessType; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getPhoneNumber() { return phoneNumber; }
    public void setPhoneNumber(String phoneNumber) { this.phoneNumber = phoneNumber; }
    public String getContactEmail() { return contactEmail; }
    public void setContactEmail(String contactEmail) { this.contactEmail = contactEmail; }
}
