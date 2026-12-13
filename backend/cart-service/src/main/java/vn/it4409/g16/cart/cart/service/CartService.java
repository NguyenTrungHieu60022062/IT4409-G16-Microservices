
package vn.it4409.g16.cart.cart.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import vn.it4409.g16.cart.cart.dto.AddCartItemRequest;
import vn.it4409.g16.cart.cart.dto.CartItemResponse;
import vn.it4409.g16.cart.cart.dto.CartResponse;
import vn.it4409.g16.cart.cart.entity.Cart;
import vn.it4409.g16.cart.cart.entity.CartItem;
import vn.it4409.g16.cart.cart.entity.CartStatus;
import vn.it4409.g16.cart.cart.repository.CartItemRepository;
import vn.it4409.g16.cart.cart.repository.CartRepository;
import vn.it4409.g16.cart.web.ApiException;
import vn.it4409.g16.cart.cart.dto.UpdateCartItemRequest;

@Service
@Transactional
public class CartService {

    /** Giới hạn số lượng mỗi dòng giỏ hàng (khớp @Max trong DTO). */
    private static final int MAX_ITEM_QUANTITY = 999;

    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final ProductClient productClient;

    public CartService(
            CartRepository cartRepository,
            CartItemRepository cartItemRepository,
            ProductClient productClient
    ) {
        this.cartRepository = cartRepository;
        this.cartItemRepository = cartItemRepository;
        this.productClient = productClient;
    }

    public CartResponse getCart(UUID userId) {
        Cart cart = cartRepository
                .findByUserIdAndStatus(userId, CartStatus.ACTIVE)
                .orElseGet(() -> cartRepository.save(new Cart(userId)));

        return toCartResponse(cart);
    }

    public CartResponse addItem(UUID userId, AddCartItemRequest request) {
        ProductClient.ProductDetails product =
                productClient.getProduct(request.productId());

        if (!"ACTIVE".equals(product.status())) {
            throw ApiException.conflict(
                    "PRODUCT_NOT_AVAILABLE",
                    "Sản phẩm hiện không khả dụng."
            );
        }

        Cart cart = cartRepository
                .findByUserIdAndStatus(userId, CartStatus.ACTIVE)
                .orElseGet(() -> cartRepository.save(new Cart(userId)));

        CartItem item = cartItemRepository
                .findByCartIdAndProductId(cart.getId(), request.productId())
                .orElse(null);

        if (item == null) {
            item = new CartItem(
                    request.productId(),
                    request.quantity()
            );
            cart.addItem(item);
        } else {
            long total = (long) item.getQuantity() + request.quantity();

            if (total > MAX_ITEM_QUANTITY) {
                throw ApiException.conflict(
                        "QUANTITY_LIMIT_EXCEEDED",
                        "Số lượng tối đa cho mỗi sản phẩm là " + MAX_ITEM_QUANTITY + "."
                );
            }

            item.setQuantity((int) total);
        }

        cartRepository.save(cart);

        return getCart(userId);
    }

    public CartResponse updateItem(
            UUID userId,
            UUID itemId,
            UpdateCartItemRequest request
    ) {
        Cart cart = cartRepository
                .findByUserIdAndStatus(userId, CartStatus.ACTIVE)
                .orElseThrow(() -> ApiException.notFound(
                        "CART_NOT_FOUND",
                        "Không tìm thấy giỏ hàng."
                ));

        CartItem item = cartItemRepository
                .findByIdAndCartId(itemId, cart.getId())
                .orElseThrow(() -> ApiException.notFound(
                        "CART_ITEM_NOT_FOUND",
                        "Không tìm thấy sản phẩm trong giỏ hàng."
                ));

        item.setQuantity(request.quantity());

        cartItemRepository.save(item);

        return getCart(userId);
    }
    public CartResponse removeItem(UUID userId, UUID itemId) {
        Cart cart = cartRepository
                .findByUserIdAndStatus(userId, CartStatus.ACTIVE)
                .orElseThrow(() -> ApiException.notFound(
                        "CART_NOT_FOUND",
                        "Không tìm thấy giỏ hàng."
                ));

        CartItem item = cartItemRepository
                .findByIdAndCartId(itemId, cart.getId())
                .orElseThrow(() -> ApiException.notFound(
                        "CART_ITEM_NOT_FOUND",
                        "Không tìm thấy sản phẩm trong giỏ hàng."
                ));

        cart.removeItem(item);

        cartRepository.save(cart);

        return getCart(userId);
    }

    public CartResponse clearCart(UUID userId) {
        Cart cart = cartRepository
                .findByUserIdAndStatus(userId, CartStatus.ACTIVE)
                .orElseThrow(() -> ApiException.notFound(
                        "CART_NOT_FOUND",
                        "Không tìm thấy giỏ hàng."
                ));

        cart.clearItems();

        cartRepository.save(cart);

        return getCart(userId);
    }
    private CartResponse toCartResponse(Cart cart) {
        List<CartItem> cartItems = cart.getItems();

        Map<UUID, ProductClient.ProductSummary> products = cartItems.isEmpty()
                ? Map.of()
                : productClient.getProducts(
                        cartItems.stream().map(CartItem::getProductId).toList());

        List<CartItemResponse> items = cartItems.stream()
                .map(item -> toItemResponse(item, products.get(item.getProductId())))
                .toList();

        int totalQuantity = items.stream().mapToInt(CartItemResponse::quantity).sum();

        BigDecimal subtotal = items.stream()
                .filter(CartItemResponse::available)
                .map(CartItemResponse::lineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        boolean hasIssues = items.stream()
                .anyMatch(item -> !item.available() || item.exceedsStock());

        return new CartResponse(
                cart.getId(),
                cart.getUserId(),
                cart.getStatus(),
                items,
                totalQuantity,
                subtotal,
                hasIssues,
                cart.getCreatedAt(),
                cart.getUpdatedAt()
        );
    }

    private CartItemResponse toItemResponse(
            CartItem item,
            ProductClient.ProductSummary product
    ) {
        if (product == null) {
            // Sản phẩm đã ngừng bán/không còn tồn tại: giữ dòng để khách thấy và tự xoá.
            return new CartItemResponse(
                    item.getId(),
                    item.getProductId(),
                    item.getQuantity(),
                    null,
                    null,
                    null,
                    null,
                    null,
                    false,
                    0,
                    false,
                    false,
                    item.getCreatedAt(),
                    item.getUpdatedAt()
            );
        }

        int availableQuantity = Math.max(0, product.availableQuantity());

        return new CartItemResponse(
                item.getId(),
                item.getProductId(),
                item.getQuantity(),
                product.name(),
                product.sku(),
                product.price(),
                product.originalPrice(),
                product.price().multiply(BigDecimal.valueOf(item.getQuantity())),
                true,
                availableQuantity,
                availableQuantity > 0,
                item.getQuantity() > availableQuantity,
                item.getCreatedAt(),
                item.getUpdatedAt()
        );
    }
}
