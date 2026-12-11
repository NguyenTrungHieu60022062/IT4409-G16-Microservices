
package vn.it4409.g16.product.category.web;

import java.util.UUID;

import jakarta.validation.Valid;
import java.util.List;

import vn.it4409.g16.product.web.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import vn.it4409.g16.product.category.dto.CategoryDtos.CategoryRequest;
import vn.it4409.g16.product.category.dto.CategoryDtos.CategoryResponse;
import vn.it4409.g16.product.category.dto.CategoryDtos.CategoryStatusRequest;
import vn.it4409.g16.product.category.service.CategoryService;
import vn.it4409.g16.product.web.ProductDtos.PageResponse;

@RestController
@RequestMapping("/api/categories")
public class CategoryController {

    private final CategoryService categoryService;

    public CategoryController(CategoryService categoryService) {
        this.categoryService = categoryService;
    }

    @GetMapping
    public PageResponse<CategoryResponse> getCategories(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        if (page < 0 || size < 1 || size > 50) {
    throw ApiException.badRequest(
            "INVALID_PAGINATION",
            "Page must be non-negative and size must be between 1 and 50",
            List.of()
    );
}

        return categoryService.getActiveCategories(page, size);
    }

    @GetMapping("/{id}")
    public CategoryResponse getCategory(@PathVariable UUID id) {
        return categoryService.getActiveCategory(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CategoryResponse createCategory(
            @Valid @RequestBody CategoryRequest request
    ) {
        return categoryService.createCategory(request);
    }

    @PutMapping("/{id}")
    public CategoryResponse updateCategory(
            @PathVariable UUID id,
            @Valid @RequestBody CategoryRequest request
    ) {
        return categoryService.updateCategory(id, request);
    }

    @PatchMapping("/{id}/status")
    public CategoryResponse changeCategoryStatus(
            @PathVariable UUID id,
            @Valid @RequestBody CategoryStatusRequest request
    ) {
        return categoryService.changeCategoryStatus(id, request.status());
    }
}
