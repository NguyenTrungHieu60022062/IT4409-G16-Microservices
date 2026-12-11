package vn.it4409.g16.product.category.service;

import java.util.Locale;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import vn.it4409.g16.product.category.dto.CategoryDtos.CategoryRequest;
import vn.it4409.g16.product.category.dto.CategoryDtos.CategoryResponse;
import vn.it4409.g16.product.category.entity.Category;
import vn.it4409.g16.product.category.entity.CategoryStatus;
import vn.it4409.g16.product.category.repository.CategoryRepository;
import vn.it4409.g16.product.web.ApiException;
import vn.it4409.g16.product.web.ProductDtos.PageResponse;

@Service
public class CategoryService {

    private final CategoryRepository categoryRepository;

    public CategoryService(CategoryRepository categoryRepository) {
        this.categoryRepository = categoryRepository;
    }

    @Transactional(readOnly = true)
    public PageResponse<CategoryResponse> getActiveCategories(int page, int size) {
        Page<Category> categories = categoryRepository.findByStatus(
                CategoryStatus.ACTIVE,
                PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "name"))
        );

        return new PageResponse<>(
                categories.getContent().stream()
                        .map(CategoryResponse::from)
                        .toList(),
                categories.getNumber(),
                categories.getSize(),
                categories.getTotalElements()
        );
    }

    @Transactional(readOnly = true)
    public CategoryResponse getActiveCategory(UUID id) {
        Category category = categoryRepository
                .findByIdAndStatus(id, CategoryStatus.ACTIVE)
                .orElseThrow(() -> ApiException.notFound(
                        "CATEGORY_NOT_FOUND",
                        "Category not found"
                ));

        return CategoryResponse.from(category);
    }

    @Transactional
    public CategoryResponse createCategory(CategoryRequest request) {
        String name = normalizeDisplayName(request.name());
        String normalizedName = normalizeName(name);

        if (categoryRepository.existsByNameNormalized(normalizedName)) {
            throw ApiException.conflict(
                    "CATEGORY_NAME_EXISTS",
                    "A category with this name already exists"
            );
        }

        Category category = new Category(
                name,
                normalizedName,
                normalizeDescription(request.description())
        );

        return CategoryResponse.from(categoryRepository.save(category));
    }

    @Transactional
    public CategoryResponse updateCategory(UUID id, CategoryRequest request) {
        Category category = findCategory(id);

        String name = normalizeDisplayName(request.name());
        String normalizedName = normalizeName(name);

        categoryRepository.findByNameNormalized(normalizedName)
                .filter(existing -> !existing.getId().equals(id))
                .ifPresent(existing -> {
                    throw ApiException.conflict(
                            "CATEGORY_NAME_EXISTS",
                            "A category with this name already exists"
                    );
                });

        category.update(
                name,
                normalizedName,
                normalizeDescription(request.description())
        );

        return CategoryResponse.from(categoryRepository.save(category));
    }

    @Transactional
    public CategoryResponse changeCategoryStatus(UUID id, CategoryStatus status) {
        Category category = findCategory(id);
        category.changeStatus(status);

        return CategoryResponse.from(categoryRepository.save(category));
    }

    private Category findCategory(UUID id) {
        return categoryRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound(
                        "CATEGORY_NOT_FOUND",
                        "Category not found"
                ));
    }

    private String normalizeDisplayName(String name) {
        return name.trim().replaceAll("\\s+", " ");
    }

    private String normalizeName(String name) {
        return normalizeDisplayName(name).toLowerCase(Locale.ROOT);
    }

    private String normalizeDescription(String description) {
        if (description == null || description.isBlank()) {
            return null;
        }

        return description.trim();
    }
}