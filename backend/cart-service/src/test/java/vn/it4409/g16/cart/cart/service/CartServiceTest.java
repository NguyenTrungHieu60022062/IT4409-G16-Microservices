
package vn.it4409.g16.cart.cart.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import vn.it4409.g16.cart.cart.dto.AddCartItemRequest;
import vn.it4409.g16.cart.cart.dto.UpdateCartItemRequest;
import vn.it4409.g16.cart.cart.entity.Cart;
import vn.it4409.g16.cart.cart.entity.CartItem;
import vn.it4409.g16.cart.cart.entity.CartStatus;
import vn.it4409.g16.cart.cart.repository.CartItemRepository;
import vn.it4409.g16.cart.cart.repository.CartRepository;
import vn.it4409.g16.cart.web.ApiException;

@ExtendWith(MockitoExtension.class)
class CartServiceTest {

    @Mock
    private CartRepository cartRepository;

    @Mock
    private CartItemRepository cartItemRepository;

    @Mock
    private ProductClient productClient;

    @InjectMocks
    private CartService cartService;

    private UUID userId;
    private UUID productId;
    private Cart cart;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        productId = UUID.randomUUID();
        cart = new Cart(userId);
    }

    private void mockActiveCart() {
        when(cartRepository.findByUserIdAndStatus(
                userId, CartStatus.ACTIVE
        )).thenReturn(Optional.of(cart));
    }

    @Test
    void getCart_shouldReturnActiveCart() {
        mockActiveCart();

        var result = cartService.getCart(userId);

        assertEquals(userId, result.userId());
        assertEquals(CartStatus.ACTIVE, result.status());
    }

    @Test
    void addItem_shouldAddNewProduct() {
        mockActiveCart();

        when(productClient.getProduct(productId))
                .thenReturn(new ProductClient.ProductDetails(
                        productId, "ACTIVE"
                ));

        when(cartItemRepository.findByCartIdAndProductId(
                isNull(), eq(productId)
        )).thenReturn(Optional.empty());

        cartService.addItem(
                userId,
                new AddCartItemRequest(productId, 2)
        );

        assertEquals(1, cart.getItems().size());
        assertEquals(2, cart.getItems().get(0).getQuantity());
    }

    @Test
    void addItem_shouldIncreaseExistingProductQuantity() {
        mockActiveCart();

        CartItem item = new CartItem(productId, 2);
        cart.addItem(item);

        when(productClient.getProduct(productId))
                .thenReturn(new ProductClient.ProductDetails(
                        productId, "ACTIVE"
                ));

        when(cartItemRepository.findByCartIdAndProductId(
                isNull(), eq(productId)
        )).thenReturn(Optional.of(item));

        cartService.addItem(
                userId,
                new AddCartItemRequest(productId, 3)
        );

        assertEquals(5, item.getQuantity());
    }

    @Test
    void addItem_shouldRejectInactiveProduct() {
        when(productClient.getProduct(productId))
                .thenReturn(new ProductClient.ProductDetails(
                        productId, "INACTIVE"
                ));

        assertThrows(
                ApiException.class,
                () -> cartService.addItem(
                        userId,
                        new AddCartItemRequest(productId, 1)
                )
        );

        verify(cartRepository, never()).save(any(Cart.class));
    }

    @Test
    void updateItem_shouldUpdateQuantity() {
        mockActiveCart();

        CartItem item = new CartItem(productId, 2);
        cart.addItem(item);

        UUID itemId = UUID.randomUUID();

        when(cartItemRepository.findByIdAndCartId(
                eq(itemId), isNull()
        )).thenReturn(Optional.of(item));

        cartService.updateItem(
                userId,
                itemId,
                new UpdateCartItemRequest(5)
        );

        assertEquals(5, item.getQuantity());
    }

    @Test
    void updateItem_shouldThrowWhenItemNotFound() {
        mockActiveCart();

        UUID itemId = UUID.randomUUID();

        when(cartItemRepository.findByIdAndCartId(
                eq(itemId), isNull()
        )).thenReturn(Optional.empty());

        assertThrows(
                ApiException.class,
                () -> cartService.updateItem(
                        userId,
                        itemId,
                        new UpdateCartItemRequest(5)
                )
        );
    }

    @Test
    void removeItem_shouldRemoveProduct() {
        mockActiveCart();

        CartItem item = new CartItem(productId, 2);
        cart.addItem(item);

        UUID itemId = UUID.randomUUID();

        when(cartItemRepository.findByIdAndCartId(
                eq(itemId), isNull()
        )).thenReturn(Optional.of(item));

        cartService.removeItem(userId, itemId);

        assertEquals(0, cart.getItems().size());
    }

    @Test
    void clearCart_shouldRemoveAllProducts() {
        mockActiveCart();

        cart.addItem(new CartItem(productId, 2));
        cart.addItem(new CartItem(UUID.randomUUID(), 1));

        cartService.clearCart(userId);

        assertEquals(0, cart.getItems().size());
        assertEquals(CartStatus.ACTIVE, cart.getStatus());
    }

    @Test
    void getCart_shouldAttachProductInfoAndTotals() {
        mockActiveCart();

        UUID goneProductId = UUID.randomUUID();
        cart.addItem(new CartItem(productId, 2));
        cart.addItem(new CartItem(goneProductId, 1));

        when(productClient.getProducts(anyCollection()))
                .thenReturn(Map.of(productId, new ProductClient.ProductSummary(
                        productId, "Ban phim", "KB-001",
                        new BigDecimal("500000"), null, 5
                )));

        var result = cartService.getCart(userId);

        var line = result.items().get(0);
        assertEquals("Ban phim", line.name());
        assertEquals(0, new BigDecimal("1000000").compareTo(line.lineTotal()));
        assertTrue(line.available());
        assertTrue(line.inStock());
        assertFalse(line.exceedsStock());

        var gone = result.items().get(1);
        assertFalse(gone.available());
        assertNull(gone.name());
        assertNull(gone.lineTotal());

        assertEquals(3, result.totalQuantity());
        assertEquals(0, new BigDecimal("1000000").compareTo(result.subtotal()));
        assertTrue(result.hasIssues());
    }

    @Test
    void getCart_shouldFlagQuantityAboveStock() {
        mockActiveCart();

        cart.addItem(new CartItem(productId, 3));

        when(productClient.getProducts(anyCollection()))
                .thenReturn(Map.of(productId, new ProductClient.ProductSummary(
                        productId, "Ban phim", "KB-001",
                        new BigDecimal("500000"), null, 2
                )));

        var result = cartService.getCart(userId);

        assertTrue(result.items().get(0).exceedsStock());
        assertTrue(result.hasIssues());
    }

    @Test
    void getCart_shouldNotCallProductServiceForEmptyCart() {
        mockActiveCart();

        var result = cartService.getCart(userId);

        assertEquals(List.of(), result.items());
        assertEquals(0, result.totalQuantity());
        assertEquals(0, BigDecimal.ZERO.compareTo(result.subtotal()));
        assertFalse(result.hasIssues());
        verify(productClient, never()).getProducts(anyCollection());
    }
}
