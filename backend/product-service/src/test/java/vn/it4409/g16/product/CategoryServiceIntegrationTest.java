
package vn.it4409.g16.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import vn.it4409.g16.product.category.dto.CategoryDtos.CategoryRequest;
import vn.it4409.g16.product.category.entity.CategoryStatus;
import vn.it4409.g16.product.category.service.CategoryService;
import vn.it4409.g16.product.web.ApiException;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class CategoryServiceIntegrationTest {

    @Autowired
    private CategoryService categoryService;

    @Test
    void shouldCreateCategory() {
        var response = categoryService.createCategory(
                new CategoryRequest("Electronics", "Electronic products")
        );

        assertThat(response.id()).isNotNull();
        assertThat(response.name()).isEqualTo("Electronics");
        assertThat(response.description()).isEqualTo("Electronic products");
        assertThat(response.status()).isEqualTo(CategoryStatus.ACTIVE);
        assertThat(response.createdAt()).isNotNull();
        assertThat(response.updatedAt()).isNotNull();
    }

    @Test
    void shouldNormalizeCategoryNameAndRejectDuplicate() {
        categoryService.createCategory(
                new CategoryRequest("  Electronics  ", "First category")
        );

        assertThatThrownBy(() -> categoryService.createCategory(
                new CategoryRequest("electronics", "Duplicate category")
        ))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;
                    assertThat(apiException.status().value()).isEqualTo(409);
                    assertThat(apiException.code()).isEqualTo("CATEGORY_NAME_EXISTS");
                });
    }

    @Test
    void shouldUpdateCategory() {
        var created = categoryService.createCategory(
                new CategoryRequest("Electronics", "Old description")
        );

        var updated = categoryService.updateCategory(
                created.id(),
                new CategoryRequest("Computer Accessories", "New description")
        );

        assertThat(updated.id()).isEqualTo(created.id());
        assertThat(updated.name()).isEqualTo("Computer Accessories");
        assertThat(updated.description()).isEqualTo("New description");
    }

    @Test
    void shouldRejectDuplicateNameWhenUpdating() {
        categoryService.createCategory(
                new CategoryRequest("Electronics", null)
        );

        var second = categoryService.createCategory(
                new CategoryRequest("Furniture", null)
        );

        assertThatThrownBy(() -> categoryService.updateCategory(
                second.id(),
                new CategoryRequest("electronics", null)
        ))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;
                    assertThat(apiException.status().value()).isEqualTo(409);
                    assertThat(apiException.code()).isEqualTo("CATEGORY_NAME_EXISTS");
                });
    }

    @Test
    void shouldChangeCategoryStatusAndHideInactiveCategory() {
        var created = categoryService.createCategory(
                new CategoryRequest("Electronics", null)
        );

        var updated = categoryService.changeCategoryStatus(
                created.id(),
                CategoryStatus.INACTIVE
        );

        assertThat(updated.status()).isEqualTo(CategoryStatus.INACTIVE);

        assertThat(categoryService.getActiveCategories(0, 20).items())
                .noneMatch(category -> category.id().equals(created.id()));

        assertThatThrownBy(() -> categoryService.getActiveCategory(created.id()))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;
                    assertThat(apiException.status().value()).isEqualTo(404);
                    assertThat(apiException.code()).isEqualTo("CATEGORY_NOT_FOUND");
                });
    }

    @Test
    void shouldReturnNotFoundForUnknownCategory() {
        assertThatThrownBy(() -> categoryService.getActiveCategory(
                java.util.UUID.randomUUID()
        ))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;
                    assertThat(apiException.status().value()).isEqualTo(404);
                });
    }

    @Test
    void shouldReturnOnlyActiveCategoriesWithPagination() {
        long seeded = categoryService.getActiveCategories(0, 1).total();

        categoryService.createCategory(
                new CategoryRequest("Electronics", null)
        );

        categoryService.createCategory(
                new CategoryRequest("Furniture", null)
        );

        var page = categoryService.getActiveCategories(0, 1);

        assertThat(page.items()).hasSize(1);
        assertThat(page.page()).isZero();
        assertThat(page.size()).isEqualTo(1);
        assertThat(page.total()).isEqualTo(seeded + 2);
    }
}
