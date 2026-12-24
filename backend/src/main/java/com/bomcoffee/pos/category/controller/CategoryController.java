package com.bomcoffee.pos.category.controller;

import com.bomcoffee.pos.category.entity.Category;
import com.bomcoffee.pos.category.service.CategoryService;
import com.bomcoffee.pos.common.dto.ActiveStatusRequest;
import com.bomcoffee.pos.common.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/categories")
@RequiredArgsConstructor
public class CategoryController {

    private final CategoryService categoryService;

    @GetMapping
    public ResponseEntity<ApiResponse<List<Category>>> getAll(
            @RequestParam(defaultValue = "false") boolean includeInactive) {
        return ResponseEntity.ok(ApiResponse.success(categoryService.getAllCategories(includeInactive)));
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<Category>> create(@RequestBody Category category) {
        return ResponseEntity.ok(ApiResponse.success(categoryService.createCategory(category)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<Category>> update(@PathVariable Long id, @RequestBody Category body) {
        return ResponseEntity.ok(ApiResponse.success(categoryService.updateCategory(id, body)));
    }

    @PatchMapping("/{id}/active")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<Void>> setActive(@PathVariable Long id, @Valid @RequestBody ActiveStatusRequest request) {
        categoryService.setActive(id, request.active());
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable Long id) {
        categoryService.deleteCategory(id);
        return ResponseEntity.ok(ApiResponse.success(null, "Đã ẩn danh mục"));
    }

    @DeleteMapping("/{id}/permanent")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<Void>> deletePermanently(@PathVariable Long id) {
        categoryService.deleteCategoryPermanently(id);
        return ResponseEntity.ok(ApiResponse.success(null, "Đã xóa vĩnh viễn danh mục"));
    }
}
