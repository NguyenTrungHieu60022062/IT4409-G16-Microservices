
package vn.it4409.g16.cart.cart.web;

import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import vn.it4409.g16.cart.cart.dto.AddCartItemRequest;
import vn.it4409.g16.cart.cart.dto.CartResponse;
import vn.it4409.g16.cart.cart.dto.UpdateCartItemRequest;
import vn.it4409.g16.cart.cart.service.CartService;

@RestController
@RequestMapping("/api/cart")
public class CartController {

    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    @GetMapping
    public CartResponse getCart(Authentication authentication) {
        return cartService.getCart(getUserId(authentication));
    }

    @PostMapping("/items")
    @ResponseStatus(HttpStatus.CREATED)
    public CartResponse addItem(
            Authentication authentication,
            @Valid @RequestBody AddCartItemRequest request
    ) {
        return cartService.addItem(
                getUserId(authentication),
                request
        );
    }

    @PatchMapping("/items/{itemId}")
    public CartResponse updateItem(
            Authentication authentication,
            @PathVariable UUID itemId,
            @Valid @RequestBody UpdateCartItemRequest request
    ) {
        return cartService.updateItem(
                getUserId(authentication),
                itemId,
                request
        );
    }

    @DeleteMapping("/items/{itemId}")
    public CartResponse removeItem(
            Authentication authentication,
            @PathVariable UUID itemId
    ) {
        return cartService.removeItem(
                getUserId(authentication),
                itemId
        );
    }

    @DeleteMapping("/items")
    public CartResponse clearCart(Authentication authentication) {
        return cartService.clearCart(getUserId(authentication));
    }

    private UUID getUserId(Authentication authentication) {
        JwtAuthenticationToken jwtAuthentication =
                (JwtAuthenticationToken) authentication;

        return UUID.fromString(
                jwtAuthentication.getToken().getSubject()
        );
    }
}
