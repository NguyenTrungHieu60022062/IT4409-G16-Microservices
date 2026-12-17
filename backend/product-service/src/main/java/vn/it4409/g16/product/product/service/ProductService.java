
package vn.it4409.g16.product.product.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import jakarta.persistence.criteria.Predicate;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import vn.it4409.g16.product.category.entity.Category;
import vn.it4409.g16.product.category.entity.CategoryStatus;
import vn.it4409.g16.product.category.repository.CategoryRepository;
import vn.it4409.g16.product.inventory.entity.Inventory;
import vn.it4409.g16.product.inventory.repository.InventoryRepository;
import vn.it4409.g16.product.product.dto.ProductDtos.CreateProductRequest;
import vn.it4409.g16.product.product.dto.ProductDtos.ProductBatchItem;
import vn.it4409.g16.product.product.dto.ProductDtos.ProductResponse;
import vn.it4409.g16.product.product.dto.ProductDtos.UpdateProductRequest;
import vn.it4409.g16.product.product.entity.Product;
import vn.it4409.g16.product.product.entity.ProductStatus;
import vn.it4409.g16.product.product.repository.ProductRepository;
import vn.it4409.g16.product.web.ApiException;
import vn.it4409.g16.product.web.ProductDtos.PageResponse;

@Service
@Transactional(readOnly = true)
public class ProductService {

    private static final int MAX_BATCH_SIZE = 50;

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "name", "price", "createdAt", "updatedAt"
    );

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final InventoryRepository inventoryRepository;

    public ProductService(
            ProductRepository productRepository,
            CategoryRepository categoryRepository,
            InventoryRepository inventoryRepository
    ) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.inventoryRepository = inventoryRepository;
    }

    public PageResponse<ProductResponse> getProducts(
            String keyword,
            UUID categoryId,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            int page,
            int size,
            String sortBy,
            String direction
    ) {
        validatePagination(page, size);
        validatePriceRange(minPrice, maxPrice);

        String normalizedKeyword = normalizeKeyword(keyword);
        String normalizedSortBy = normalizeSortField(sortBy);
        Sort.Direction sortDirection = parseDirection(direction);

        Pageable pageable = PageRequest.of(
                page,
                size,
                Sort.by(sortDirection, normalizedSortBy)
                        .and(Sort.by(Sort.Direction.ASC, "id")) // khoá phụ: phân trang ổn định khi giá trị bằng nhau
        );

        Specification<Product> specification = (root, query, criteriaBuilder) -> {
            List<Predicate> predicates = new ArrayList<>();

            predicates.add(
                    criteriaBuilder.equal(
                            root.get("status"),
                            ProductStatus.ACTIVE
                    )
            );

            if (categoryId != null) {
                predicates.add(
                        criteriaBuilder.equal(
                                root.get("category").get("id"),
                                categoryId
                        )
                );
            }

            if (minPrice != null) {
                predicates.add(
                        criteriaBuilder.greaterThanOrEqualTo(
                                root.get("price"),
                                minPrice
                        )
                );
            }

            if (maxPrice != null) {
                predicates.add(
                        criteriaBuilder.lessThanOrEqualTo(
                                root.get("price"),
                                maxPrice
                        )
                );
            }

            if (!normalizedKeyword.isBlank()) {
                String pattern = "%"
                        + escapeLike(normalizedKeyword.toLowerCase(Locale.ROOT))
                        + "%";

                predicates.add(
                        criteriaBuilder.or(
                                criteriaBuilder.like(
                                        criteriaBuilder.lower(root.get("name")),
                                        pattern,
                                        '\\'
                                ),
                                criteriaBuilder.like(
                                        criteriaBuilder.lower(root.get("sku")),
                                        pattern,
                                        '\\'
                                )
                        )
                );
            }

            return criteriaBuilder.and(
                    predicates.toArray(new Predicate[0])
            );
        };

        Page<ProductResponse> result = productRepository
                .findAll(specification, pageable)
                .map(ProductResponse::from);

        return new PageResponse<>(
                result.getContent(),
                result.getNumber(),
                result.getSize(),
                result.getTotalElements()
        );
    }

    public ProductResponse getProduct(UUID id) {
        Product product = productRepository.findById(id)
                .filter(item -> item.getStatus() == ProductStatus.ACTIVE)
                .orElseThrow(() -> ApiException.notFound(
                        "PRODUCT_NOT_FOUND",
                        "Product not found"
                ));

        return ProductResponse.from(product);
    }

    /**
     * Tra cứu nhiều sản phẩm một lần cho giỏ hàng/đơn hàng. Chỉ trả sản phẩm ACTIVE: id không tồn tại
     * hoặc đã ngừng bán sẽ bị bỏ qua (bên gọi tự hiểu là "không còn khả dụng"). Giữ thứ tự của danh sách đầu vào.
     */
    public List<ProductBatchItem> getProductsByIds(List<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            throw ApiException.badRequest(
                    "INVALID_IDS",
                    "At least one product id is required",
                    List.of()
            );
        }

        List<UUID> distinctIds = ids.stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        if (distinctIds.isEmpty() || distinctIds.size() > MAX_BATCH_SIZE) {
            throw ApiException.badRequest(
                    "INVALID_IDS",
                    "Between 1 and " + MAX_BATCH_SIZE + " product ids are allowed",
                    List.of()
            );
        }

        Map<UUID, Product> products = productRepository
                .findByIdInAndStatus(distinctIds, ProductStatus.ACTIVE)
                .stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));

        if (products.isEmpty()) {
            return List.of();
        }

        Map<UUID, Integer> available = inventoryRepository
                .findByProductIdIn(products.keySet())
                .stream()
                .collect(Collectors.toMap(
                        inventory -> inventory.getProduct().getId(),
                        inventory -> Math.max(0, inventory.getAvailableQuantity())
                ));

        return distinctIds.stream()
                .filter(products::containsKey)
                .map(id -> {
                    Product product = products.get(id);
                    int quantity = available.getOrDefault(id, 0);

                    return new ProductBatchItem(
                            product.getId(),
                            product.getName(),
                            product.getSku(),
                            product.getPrice(),
                            product.getOriginalPrice(),
                            quantity,
                            quantity > 0
                    );
                })
                .toList();
    }

    @Transactional
    public ProductResponse createProduct(CreateProductRequest request) {
        validatePriceRange(request.price(), request.originalPrice());

        Category category = getActiveCategory(request.categoryId());

        String sku = normalizeSku(request.sku());

        if (productRepository.existsBySku(sku)) {
            throw ApiException.conflict(
                    "SKU_ALREADY_EXISTS",
                    "A product with this SKU already exists"
            );
        }

        Product product = new Product(
                category,
                normalizeName(request.name()),
                normalizeDescription(request.description()),
                sku,
                request.price(),
                request.originalPrice()
        );

        Product savedProduct = productRepository.save(product);

        inventoryRepository.save(new Inventory(savedProduct));

        return ProductResponse.from(savedProduct);
    }

    @Transactional
    public ProductResponse updateProduct(
            UUID id,
            UpdateProductRequest request
    ) {
        validatePriceRange(request.price(), request.originalPrice());

        Product product = productRepository.findByIdForUpdate(id)
                .orElseThrow(() -> ApiException.notFound(
                        "PRODUCT_NOT_FOUND",
                        "Product not found"
                ));

        if (product.getStatus() == ProductStatus.ARCHIVED) {
            throw ApiException.conflict(
                    "PRODUCT_ARCHIVED",
                    "Archived products cannot be updated"
            );
        }

        Category category = getActiveCategory(request.categoryId());

        product.update(
                category,
                normalizeName(request.name()),
                normalizeDescription(request.description()),
                request.price(),
                request.originalPrice()
        );

        return ProductResponse.from(productRepository.save(product));
    }

    @Transactional
    public void archiveProduct(UUID id) {
        Product product = productRepository.findByIdForUpdate(id)
                .orElseThrow(() -> ApiException.notFound(
                        "PRODUCT_NOT_FOUND",
                        "Product not found"
                ));

        if (product.getStatus() == ProductStatus.ARCHIVED) {
            return;
        }

        product.changeStatus(ProductStatus.ARCHIVED);
        productRepository.save(product);
    }

    private Category getActiveCategory(UUID categoryId) {
        return categoryRepository.findByIdAndStatus(
                        categoryId,
                        CategoryStatus.ACTIVE
                )
                .orElseThrow(() -> ApiException.badRequest(
                        "CATEGORY_NOT_AVAILABLE",
                        "Category does not exist or is inactive",
                        List.of()
                ));
    }

    private void validatePagination(int page, int size) {
        if (page < 0 || size < 1 || size > 50) {
            throw ApiException.badRequest(
                    "INVALID_PAGINATION",
                    "Page must be non-negative and size must be between 1 and 50",
                    List.of()
            );
        }
    }

    private void validatePriceRange(
            BigDecimal minPrice,
            BigDecimal maxPrice
    ) {
        if (minPrice != null && minPrice.signum() < 0) {
            throw ApiException.badRequest(
                    "INVALID_PRICE_RANGE",
                    "Minimum price must not be negative",
                    List.of()
            );
        }

        if (maxPrice != null && maxPrice.signum() < 0) {
            throw ApiException.badRequest(
                    "INVALID_PRICE_RANGE",
                    "Maximum price must not be negative",
                    List.of()
            );
        }

        if (minPrice != null && maxPrice != null
                && minPrice.compareTo(maxPrice) > 0) {
            throw ApiException.badRequest(
                    "INVALID_PRICE_RANGE",
                    "Minimum price must not exceed maximum price",
                    List.of()
            );
        }
    }

    private String normalizeKeyword(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return "";
        }

        String trimmed = keyword.trim();

        if (trimmed.length() > 100) {
            throw ApiException.badRequest(
                    "INVALID_KEYWORD",
                    "Keyword must not exceed 100 characters",
                    List.of()
            );
        }

        return trimmed;
    }

    /** Vô hiệu hoá ký tự đại diện do người dùng nhập (% và _). */
    private static String escapeLike(String value) {
        return value
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }

    private String normalizeName(String name) {
        return name.trim().replaceAll("\\s+", " ");
    }

    private String normalizeSku(String sku) {
        return sku.trim().toUpperCase(Locale.ROOT);
    }

    private String normalizeDescription(String description) {
        if (description == null || description.isBlank()) {
            return null;
        }

        return description.trim();
    }

    private String normalizeSortField(String sortBy) {
        String field = (sortBy == null || sortBy.isBlank())
                ? "createdAt"
                : sortBy.trim();

        if (!ALLOWED_SORT_FIELDS.contains(field)) {
            throw ApiException.badRequest(
                    "INVALID_SORT_FIELD",
                    "Unsupported product sort field",
                    List.of()
            );
        }

        return field;
    }

    private Sort.Direction parseDirection(String direction) {
        if (direction == null || direction.isBlank()) {
            return Sort.Direction.DESC;
        }

        try {
            return Sort.Direction.fromString(direction.trim());
        } catch (IllegalArgumentException exception) {
            throw ApiException.badRequest(
                    "INVALID_SORT_DIRECTION",
                    "Sort direction must be ASC or DESC",
                    List.of()
            );
        }
    }
}
