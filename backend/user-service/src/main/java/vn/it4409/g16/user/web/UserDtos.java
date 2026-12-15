package vn.it4409.g16.user.web;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import vn.it4409.g16.user.address.Address;
import vn.it4409.g16.user.profile.Profile;

/**
 * Toàn bộ DTO request/response và bộ chuẩn hoá đầu vào (allowlist) của User Service.
 */
public final class UserDtos {
    private UserDtos() {}

    public static final String NAME_REGEX = "^[\\p{L}\\p{M}][\\p{L}\\p{M} .'\\-]*$";
    public static final String PHONE_VN_REGEX = "^0[35789][0-9]{8}$";
    public static final String ADDRESS_REGEX = "^[\\p{L}\\p{M}\\p{N} ,./#()'\\-]+$";

    public static String clean(String s) {
        if (s == null) return null;
        String t = s.strip().replaceAll("\\s+", " ");
        return t.isEmpty() ? null : t;
    }

    public static String normalizePhone(String s) {
        String t = clean(s);
        if (t == null) return null;
        t = t.replaceAll("[\\s.\\-()]", "");
        if (t.startsWith("+84")) t = "0" + t.substring(3);
        else if (t.startsWith("84") && t.length() == 11) t = "0" + t.substring(2);
        return t;
    }

    public static String maskPhone(String p) {
        if (p == null) return null;
        if (p.length() < 7) return "****";
        return p.substring(0, 3) + "****" + p.substring(p.length() - 3);
    }

    public record AddressData(String receiver, String phone, String line1, String ward, String district, String province) {}

    public record ProfileRequest(
            @Size(max = 100, message = "Họ tên tối đa 100 ký tự.")
            @Pattern(regexp = NAME_REGEX, message = "Họ tên chỉ gồm chữ cái, khoảng trắng và dấu . ' -")
            String fullName,
            @Pattern(regexp = PHONE_VN_REGEX, message = "Số điện thoại không hợp lệ (VD: 0912345678).")
            String phone,
            @Past(message = "Ngày sinh phải ở quá khứ.")
            LocalDate dob,
            Integer birthYear,
            Profile.Gender gender,
            @Size(max = 255, message = "Địa chỉ tối đa 255 ký tự.")
            @Pattern(regexp = ADDRESS_REGEX, message = "Địa chỉ chứa ký tự không hợp lệ.")
            String address) {
        public ProfileRequest {
            fullName = clean(fullName);
            phone = normalizePhone(phone);
            address = clean(address);
        }
    }

    public record ProfileResponse(
            String fullName,
            String phone,
            LocalDate dob,
            Integer birthYear,
            Profile.Gender gender,
            String address,
            Instant updatedAt) {
        public static ProfileResponse of(Profile p) {
            Integer year = p.getBirthYear() != null ? p.getBirthYear() : (p.getDob() != null ? p.getDob().getYear() : null);
            return new ProfileResponse(p.getFullName(), p.getPhone(), p.getDob(), year,
                    p.getGender(), p.getAddress(), p.getUpdatedAt());
        }
    }

    public record AddressRequest(
            @NotBlank(message = "Vui lòng nhập người nhận.")
            @Size(max = 100, message = "Tên người nhận tối đa 100 ký tự.")
            @Pattern(regexp = NAME_REGEX, message = "Tên người nhận chỉ gồm chữ cái, khoảng trắng và dấu . ' -")
            String receiver,
            @NotBlank(message = "Vui lòng nhập số điện thoại.")
            @Pattern(regexp = PHONE_VN_REGEX, message = "Số điện thoại không hợp lệ (VD: 0912345678).")
            String phone,
            @NotBlank(message = "Vui lòng nhập địa chỉ cụ thể.")
            @Size(max = 200, message = "Địa chỉ cụ thể tối đa 200 ký tự.")
            @Pattern(regexp = ADDRESS_REGEX, message = "Địa chỉ chứa ký tự không hợp lệ.")
            String line1,
            @NotBlank(message = "Vui lòng nhập phường/xã.")
            @Size(max = 100, message = "Phường/xã tối đa 100 ký tự.")
            @Pattern(regexp = ADDRESS_REGEX, message = "Phường/xã chứa ký tự không hợp lệ.")
            String ward,
            @NotBlank(message = "Vui lòng nhập quận/huyện.")
            @Size(max = 100, message = "Quận/huyện tối đa 100 ký tự.")
            @Pattern(regexp = ADDRESS_REGEX, message = "Quận/huyện chứa ký tự không hợp lệ.")
            String district,
            @NotBlank(message = "Vui lòng nhập tỉnh/thành phố.")
            @Size(max = 100, message = "Tỉnh/thành phố tối đa 100 ký tự.")
            @Pattern(regexp = ADDRESS_REGEX, message = "Tỉnh/thành phố chứa ký tự không hợp lệ.")
            String province,
            @JsonProperty("isDefault")
            boolean isDefault) {
        public AddressRequest {
            receiver = clean(receiver);
            phone = normalizePhone(phone);
            line1 = clean(line1);
            ward = clean(ward);
            district = clean(district);
            province = clean(province);
        }

        public AddressData toData() {
            return new AddressData(receiver, phone, line1, ward, district, province);
        }
    }

    public record AddressResponse(
            UUID id,
            String receiver,
            String phone,
            String line1,
            String ward,
            String district,
            String province,
            @JsonProperty("isDefault") boolean isDefault) {
        public static AddressResponse of(Address a) {
            return new AddressResponse(a.getId(), a.getReceiver(), a.getPhone(), a.getLine1(),
                    a.getWard(), a.getDistrict(), a.getProvince(), a.isDefault());
        }
    }

    public record AdminUserResponse(UUID userId, String fullName, String phoneMasked, Instant createdAt) {
        public static AdminUserResponse of(Profile p) {
            return new AdminUserResponse(p.getUserId(), p.getFullName(), maskPhone(p.getPhone()), p.getCreatedAt());
        }
    }

    public record PageResponse<T>(List<T> items, int page, int size, long total) {}

    public record ErrorResponse(String code, String message, List<String> details) {}
}
