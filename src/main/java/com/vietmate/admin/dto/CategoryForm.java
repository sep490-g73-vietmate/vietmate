package com.vietmate.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Add / edit a violation category (SCR-42). */
public class CategoryForm {

    @NotBlank(message = "Vui lòng nhập tên danh mục.")
    @Size(max = 100, message = "Tên danh mục tối đa 100 ký tự.")
    private String name;

    @Size(max = 300, message = "Mô tả tối đa 300 ký tự.")
    private String description;

    public CategoryForm() {
    }

    public CategoryForm(String name, String description) {
        this.name = name;
        this.description = description;
    }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
}
