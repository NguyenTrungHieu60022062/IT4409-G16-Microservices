package vn.it4409.g16.user.crypto;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;
import vn.it4409.g16.user.config.UserProperties;

/**
 * Mã hoá dữ liệu cá nhân (PII) bằng AES-256-GCM trước khi ghi xuống DB ("v1:" + base64(iv|ct|tag)).
 */
@Component
public class PiiCipher {

    private static final String PREFIX = "v1:";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SecretKey key;

    public PiiCipher(UserProperties props) {
        if (props.piiKey() == null || props.piiKey().isBlank()) {
            throw new IllegalStateException("Thiếu USER_PII_KEY (base64 của 32 byte). Tạo bằng: openssl rand -base64 32");
        }
        byte[] raw = Base64.getDecoder().decode(props.piiKey().trim());
        if (raw.length != 32) {
            throw new IllegalStateException("USER_PII_KEY phải là 32 byte (AES-256), hiện là " + raw.length);
        }
        this.key = new SecretKeySpec(raw, "AES");
    }

    public String encrypt(String plain) {
        if (plain == null) return null;
        try {
            byte[] iv = new byte[IV_BYTES];
            RANDOM.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(ct, 0, out, iv.length, ct.length);
            return PREFIX + Base64.getEncoder().encodeToString(out);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Không mã hoá được dữ liệu", e);
        }
    }

    public String decrypt(String stored) {
        if (stored == null) return null;
        if (!stored.startsWith(PREFIX)) throw new IllegalStateException("Định dạng dữ liệu mã hoá không hợp lệ");
        try {
            byte[] in = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, in, 0, IV_BYTES));
            return new String(c.doFinal(in, IV_BYTES, in.length - IV_BYTES), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("Không giải mã được dữ liệu (sai khoá hoặc dữ liệu bị sửa đổi)", e);
        }
    }

    @Component
    @Converter
    public static class EncryptedStringConverter implements AttributeConverter<String, String> {
        private final PiiCipher cipher;

        public EncryptedStringConverter(PiiCipher cipher) {
            this.cipher = cipher;
        }

        @Override
        public String convertToDatabaseColumn(String attribute) {
            return cipher.encrypt(attribute);
        }

        @Override
        public String convertToEntityAttribute(String dbData) {
            return cipher.decrypt(dbData);
        }
    }
}
