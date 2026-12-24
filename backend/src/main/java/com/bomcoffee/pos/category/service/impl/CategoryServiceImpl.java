package com.bomcoffee.pos.category.service.impl;

import com.bomcoffee.pos.category.entity.Category;
import com.bomcoffee.pos.category.repository.CategoryRepository;
import com.bomcoffee.pos.category.service.CategoryService;
import com.bomcoffee.pos.common.exception.BusinessException;
import com.bomcoffee.pos.common.exception.ResourceNotFoundException;
import com.bomcoffee.pos.product.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional
public class CategoryServiceImpl implements CategoryService {

    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;

    @Override
    public List<Category> getAllCategories(boolean includeInactive) {
        return includeInactive
                ? categoryRepository.findAllByOrderBySortOrderAsc()
                : categoryRepository.findByActiveTrueOrderBySortOrderAsc();
    }

    @Override
    public Category createCategory(Category category) {
        return categoryRepository.save(category);
    }

    @Override
    public Category updateCategory(Long id, Category body) {
        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category", id));
        category.setName(body.getName());
        category.setSortOrder(body.getSortOrder());
        category.setActive(body.isActive());
        return categoryRepository.save(category);
    }

    @Override
    public void deleteCategory(Long id) {
        setActive(id, false);
    }

    @Override
    public void setActive(Long id, boolean active) {
        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category", id));
        category.setActive(active);
        categoryRepository.save(category);
    }

    @Override
    public void deleteCategoryPermanently(Long id) {
        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Danh mục", id));
        if (productRepository.existsByCategoryId(id)) throw categoryInUse();
        try {
            categoryRepository.delete(category);
            categoryRepository.flush();
        } catch (DataIntegrityViolationException ex) {
            throw categoryInUse();
        }
    }

    private BusinessException categoryInUse() {
        return new BusinessException("Danh mục còn chứa món. Hãy chuyển các món sang danh mục khác trước khi xóa.", "CATALOG_ENTRY_IN_USE");
    }
}
