package vn.it4409.g16.user.web;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.it4409.g16.user.address.AddressService;
import vn.it4409.g16.user.profile.Profile;
import vn.it4409.g16.user.profile.ProfileService;
import vn.it4409.g16.user.web.UserDtos.AddressRequest;
import vn.it4409.g16.user.web.UserDtos.AddressResponse;
import vn.it4409.g16.user.web.UserDtos.AdminUserResponse;
import vn.it4409.g16.user.web.UserDtos.PageResponse;
import vn.it4409.g16.user.web.UserDtos.ProfileRequest;
import vn.it4409.g16.user.web.UserDtos.ProfileResponse;

/**
 * Mọi đường dẫn người dùng đều là /api/users/me/... (userId luôn rút từ claim "sub" của JWT, chống IDOR).
 */
@RestController
public class UserController {

    private final ProfileService profiles;
    private final AddressService addresses;

    public UserController(ProfileService profiles, AddressService addresses) {
        this.profiles = profiles;
        this.addresses = addresses;
    }

    private static UUID userId(Jwt jwt) {
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw ApiException.unauthorized("INVALID_TOKEN", "Phiên đăng nhập không hợp lệ.");
        }
    }

    @GetMapping("/api/users/me")
    public ProfileResponse getProfile(@AuthenticationPrincipal Jwt jwt) {
        return ProfileResponse.of(profiles.getOrCreate(userId(jwt)));
    }

    @PutMapping(path = "/api/users/me", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ProfileResponse updateProfile(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ProfileRequest body) {
        return ProfileResponse.of(profiles.update(
                userId(jwt), body.fullName(), body.phone(), body.dob(),
                body.birthYear(), body.gender(), body.address()));
    }

    @GetMapping("/api/users/me/addresses")
    public List<AddressResponse> listAddresses(@AuthenticationPrincipal Jwt jwt) {
        return addresses.list(userId(jwt)).stream().map(AddressResponse::of).toList();
    }

    @PostMapping(path = "/api/users/me/addresses", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<AddressResponse> createAddress(@AuthenticationPrincipal Jwt jwt,
                                                         @Valid @RequestBody AddressRequest body) {
        UUID uid = userId(jwt);
        profiles.getOrCreate(uid);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(AddressResponse.of(addresses.create(uid, body.toData(), body.isDefault())));
    }

    @PutMapping(path = "/api/users/me/addresses/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public AddressResponse updateAddress(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                         @Valid @RequestBody AddressRequest body) {
        return AddressResponse.of(addresses.update(userId(jwt), id, body.toData(), body.isDefault()));
    }

    @PatchMapping("/api/users/me/addresses/{id}/default")
    public AddressResponse setDefault(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return AddressResponse.of(addresses.setDefault(userId(jwt), id));
    }

    @DeleteMapping("/api/users/me/addresses/{id}")
    public ResponseEntity<Void> deleteAddress(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        addresses.delete(userId(jwt), id);
        return ResponseEntity.noContent().build();
    }

    @PreAuthorize("hasAuthority('profile:read:any')")
    @GetMapping("/api/admin/users")
    public PageResponse<AdminUserResponse> adminList(@RequestParam(defaultValue = "0") int page,
                                                     @RequestParam(defaultValue = "20") int size) {
        Page<Profile> p = profiles.list(page, size);
        return new PageResponse<>(p.map(AdminUserResponse::of).getContent(), p.getNumber(), p.getSize(), p.getTotalElements());
    }
}
