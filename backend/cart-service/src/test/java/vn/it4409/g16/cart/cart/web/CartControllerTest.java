
package vn.it4409.g16.cart.cart.web;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.ObjectMapper;

import vn.it4409.g16.cart.cart.dto.AddCartItemRequest;
import vn.it4409.g16.cart.cart.dto.CartResponse;
import vn.it4409.g16.cart.cart.dto.UpdateCartItemRequest;
import vn.it4409.g16.cart.cart.entity.CartStatus;
import vn.it4409.g16.cart.cart.service.CartService;
import vn.it4409.g16.cart.config.SecurityConfig;

@WebMvcTest(CartController.class)
@Import(SecurityConfig.class)
class CartControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private CartService cartService;

    private UUID userId;
    private UUID cartId;
    private UUID itemId;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        cartId = UUID.randomUUID();
        itemId = UUID.randomUUID();
    }

    private CartResponse emptyCart() {
        return new CartResponse(
                cartId,
                userId,
                CartStatus.ACTIVE,
                List.of(),
                0,
                BigDecimal.ZERO,
                false,
                null,
                null
        );
    }

    @Test
    void getCart_shouldReturnOk() throws Exception {
        when(cartService.getCart(userId)).thenReturn(emptyCart());

        mockMvc.perform(get("/api/cart")
                .with(jwt().jwt(jwt -> jwt.subject(userId.toString()))))
                .andExpect(status().isOk());

        verify(cartService).getCart(userId);
    }

    @Test
    void addItem_shouldReturnCreated() throws Exception {
        when(cartService.addItem(
                org.mockito.ArgumentMatchers.eq(userId),
                org.mockito.ArgumentMatchers.any(AddCartItemRequest.class)
        )).thenReturn(emptyCart());

        AddCartItemRequest request =
                new AddCartItemRequest(UUID.randomUUID(), 2);

        mockMvc.perform(post("/api/cart/items")
                .with(jwt().jwt(jwt -> jwt.subject(userId.toString())))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated());

        verify(cartService).addItem(userId, request);
    }

    @Test
    void updateItem_shouldReturnOk() throws Exception {
        when(cartService.updateItem(
                userId,
                itemId,
                new UpdateCartItemRequest(5)
        )).thenReturn(emptyCart());

        mockMvc.perform(patch("/api/cart/items/{itemId}", itemId)
                .with(jwt().jwt(jwt -> jwt.subject(userId.toString())))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"quantity": 5}
                        """))
                .andExpect(status().isOk());

        verify(cartService).updateItem(
                userId,
                itemId,
                new UpdateCartItemRequest(5)
        );
    }

    @Test
    void removeItem_shouldReturnOk() throws Exception {
        when(cartService.removeItem(userId, itemId))
                .thenReturn(emptyCart());

        mockMvc.perform(delete("/api/cart/items/{itemId}", itemId)
                .with(jwt().jwt(jwt -> jwt.subject(userId.toString()))))
                .andExpect(status().isOk());

        verify(cartService).removeItem(userId, itemId);
    }

    @Test
    void clearCart_shouldReturnOk() throws Exception {
        when(cartService.clearCart(userId)).thenReturn(emptyCart());

        mockMvc.perform(delete("/api/cart/items")
                .with(jwt().jwt(jwt -> jwt.subject(userId.toString()))))
                .andExpect(status().isOk());

        verify(cartService).clearCart(userId);
    }

    @Test
    void addItem_shouldRejectInvalidQuantity() throws Exception {
        mockMvc.perform(post("/api/cart/items")
                .with(jwt().jwt(jwt -> jwt.subject(userId.toString())))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {
                            "productId": "%s",
                            "quantity": 0
                        }
                        """.formatted(UUID.randomUUID())))
                .andExpect(status().isBadRequest());
    }
}
