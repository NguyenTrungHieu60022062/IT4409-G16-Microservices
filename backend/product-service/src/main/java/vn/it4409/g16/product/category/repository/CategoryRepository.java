package vn.it4409.g16.product.category.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import vn.it4409.g16.product.category.entity.Category;
import vn.it4409.g16.product.category.entity.CategoryStatus;

public interface CategoryRepository extends JpaRepository<Category, UUID> {

    Optional<Category> findByNameNormalized(String nameNormalized);

    boolean existsByNameNormalized(String nameNormalized);

    Optional<Category> findByIdAndStatus(
            UUID id,
            CategoryStatus status
    );

    Page<Category> findByStatus(
            CategoryStatus status,
            Pageable pageable
    );
}