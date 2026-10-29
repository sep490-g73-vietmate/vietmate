package com.vietmate.admin.service;

import com.vietmate.admin.dto.AdminViews;
import com.vietmate.admin.dto.CategoryForm;

import java.util.List;

/**
 * Violation categories (UC129 – UC132). Admin only, except {@link #active()} which the report form uses.
 * A category that was used by a report is hidden, never deleted (DR-39).
 */
public interface ReportCategoryService {

    List<AdminViews.Category> list();

    /** Categories a user can choose when reporting. */
    List<AdminViews.Category> active();

    CategoryForm form(Long categoryId);

    Long create(CategoryForm form);

    void update(Long categoryId, CategoryForm form);

    /** UC132: hide or show the category in the report form. */
    void setVisible(Long categoryId, boolean visible);

    /** @throws AdminRuleException when a report already uses the category (hide it instead) */
    void delete(Long categoryId);
}
