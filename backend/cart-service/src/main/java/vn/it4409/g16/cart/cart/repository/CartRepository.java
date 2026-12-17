package vn.it4409.g16.cart.cart.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import vn.it4409.g16.cart.cart.entity.Cart;
import vn.it4409.g16.cart.cart.entity.CartStatus;

public interface CartRepository extends JpaRepository<Cart, UUID> {

    Optional<Cart> findByUserIdAndStatus(UUID userId, CartStatus status);
}
