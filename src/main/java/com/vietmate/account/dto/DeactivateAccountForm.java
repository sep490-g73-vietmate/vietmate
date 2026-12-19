package com.vietmate.account.dto;

import jakarta.validation.constraints.NotBlank;

public class DeactivateAccountForm {

    @NotBlank(message = "Vui lòng nhập mật khẩu xác nhận.")
    private String password;

    public DeactivateAccountForm() {
    }

    public DeactivateAccountForm(String password) {
        this.password = password;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }
}

