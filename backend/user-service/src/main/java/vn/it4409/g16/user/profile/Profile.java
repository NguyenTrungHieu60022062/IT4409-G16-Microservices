package vn.it4409.g16.user.profile;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import vn.it4409.g16.user.crypto.PiiCipher.EncryptedStringConverter;

@Entity
@Table(name = "profiles")
public class Profile {

    public enum Gender { MALE, FEMALE, OTHER }

    /** = "sub" trong JWT. Không tự sinh: hồ sơ gắn 1-1 với tài khoản bên Auth Service. */
    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "full_name", length = 100)
    private String fullName;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "phone_enc")
    private String phone;

    private LocalDate dob;

    @Column(name = "birth_year")
    private Integer birthYear;

    @Enumerated(EnumType.STRING)
    @Column(name = "gender", length = 10)
    private Gender gender;

    @Column(name = "address", length = 255)
    private String address;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private Long version;

    protected Profile() {}

    static Profile empty(UUID userId, Instant now) {
        Profile p = new Profile();
        p.userId = userId;
        p.createdAt = now;
        p.updatedAt = now;
        return p;
    }

    /** Chỉ những trường này được sửa — userId, createdAt, version không bao giờ lấy từ client. */
    void update(String fullName, String phone, LocalDate dob, Integer birthYear,
                Gender gender, String address, Instant now) {
        this.fullName = fullName;
        this.phone = phone;
        this.dob = dob;
        this.birthYear = birthYear != null ? birthYear : (dob != null ? dob.getYear() : null);
        this.gender = gender;
        this.address = address;
        this.updatedAt = now;
    }

    public UUID getUserId() { return userId; }
    public String getFullName() { return fullName; }
    public String getPhone() { return phone; }
    public LocalDate getDob() { return dob; }
    public Integer getBirthYear() { return birthYear; }
    public Gender getGender() { return gender; }
    public String getAddress() { return address; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Long getVersion() { return version; }
}
