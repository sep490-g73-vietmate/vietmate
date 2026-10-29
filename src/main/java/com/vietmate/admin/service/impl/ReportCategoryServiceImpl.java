package com.vietmate.admin.service.impl;

import com.vietmate.admin.dto.AdminViews;
import com.vietmate.admin.dto.CategoryForm;
import com.vietmate.admin.entity.ReportCategory;
import com.vietmate.admin.repository.ReportCategoryRepository;
import com.vietmate.admin.repository.ViolationReportRepository;
import com.vietmate.admin.service.AdminRuleException;
import com.vietmate.admin.service.ReportCategoryService;
import com.vietmate.common.exception.NotFoundException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class ReportCategoryServiceImpl implements ReportCategoryService {

    private final ReportCategoryRepository categoryRepository;
    private final ViolationReportRepository reportRepository;

    public ReportCategoryServiceImpl(ReportCategoryRepository categoryRepository, ViolationReportRepository reportRepository) {
        this.categoryRepository = categoryRepository;
        this.reportRepository = reportRepository;
    }

    @Override
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public List<AdminViews.Category> list() {
        Map<Long, Long> usage = new HashMap<>();
        for (Object[] row : reportRepository.countPerCategory()) {
            usage.put((Long) row[0], (Long) row[1]);
        }
        return categoryRepository.findAllByOrderByVisibleDescNameAsc().stream()
                .map(c -> view(c, usage.getOrDefault(c.getId(), 0L))).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<AdminViews.Category> active() {
        return categoryRepository.findByVisibleTrueOrderByNameAsc().stream().map(c -> view(c, 0)).toList();
    }

    @Override
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public CategoryForm form(Long categoryId) {
        ReportCategory c = find(categoryId);
        return new CategoryForm(c.getName(), c.getDescription());
    }

    @Override
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public Long create(CategoryForm form) {
        String name = name(form);
        if (categoryRepository.existsByNameIgnoreCase(name)) {
            throw new AdminRuleException("Đã có danh mục tên \"" + name + "\".");
        }
        return categoryRepository.save(new ReportCategory(name, description(form))).getId();
    }

    @Override
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public void update(Long categoryId, CategoryForm form) {
        ReportCategory c = find(categoryId);
        String name = name(form);
        if (categoryRepository.existsByNameIgnoreCaseAndIdNot(name, categoryId)) {
            throw new AdminRuleException("Đã có danh mục tên \"" + name + "\".");
        }
        c.setName(name);
        c.setDescription(description(form));
        categoryRepository.save(c);
    }

    @Override
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public void setVisible(Long categoryId, boolean visible) {
        ReportCategory c = find(categoryId);
        c.setVisible(visible);
        categoryRepository.save(c);
    }

    @Override
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public void delete(Long categoryId) {
        ReportCategory c = find(categoryId);
        if (reportRepository.countByCategory_Id(categoryId) > 0) {
            throw new AdminRuleException("Danh mục đã được dùng trong báo cáo nên không thể xóa. Hãy ẩn danh mục thay vì xóa.");
        }
        categoryRepository.delete(c);
    }

    private ReportCategory find(Long id) {
        return categoryRepository.findById(id).orElseThrow(() -> new NotFoundException("Category " + id));
    }

    private static String name(CategoryForm form) {
        String name = form.getName() == null ? "" : form.getName().trim().replaceAll("\\s+", " ");
        if (name.isEmpty() || name.length() > 100) {
            throw new AdminRuleException("Tên danh mục phải dài từ 1 đến 100 ký tự.");
        }
        return name;
    }

    private static String description(CategoryForm form) {
        String d = form.getDescription() == null ? null : form.getDescription().trim();
        if (d != null && d.length() > 300) {
            throw new AdminRuleException("Mô tả tối đa 300 ký tự.");
        }
        return d == null || d.isEmpty() ? null : d;
    }

    private static AdminViews.Category view(ReportCategory c, long usage) {
        return new AdminViews.Category(c.getId(), c.getName(), c.getDescription(), c.isVisible(), usage);
    }
}
