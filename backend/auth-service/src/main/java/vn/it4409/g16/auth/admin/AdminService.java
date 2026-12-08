package vn.it4409.g16.auth.admin;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.it4409.g16.auth.AuthService;
import vn.it4409.g16.auth.audit.AuditService;
import vn.it4409.g16.auth.config.AuthProperties;
import vn.it4409.g16.auth.rbac.Role;
import vn.it4409.g16.auth.rbac.RoleRepository;
import vn.it4409.g16.auth.security.ClientInfo;
import vn.it4409.g16.auth.token.RefreshTokenService;
import vn.it4409.g16.auth.user.UserAccount;
import vn.it4409.g16.auth.user.UserAccount.Status;
import vn.it4409.g16.auth.user.UserRepository;
import vn.it4409.g16.auth.web.ApiException;

/**
 * Quản trị tài khoản & phân quyền (kiểm tra lớp 3 theo DB + quy tắc không tự đổi chính mình, không
 * để hệ thống còn 0 ADMIN hoạt động, thu hồi phiên ngay khi đổi quyền) và khởi tạo ADMIN đầu tiên.
 */
@Service
public class AdminService {

    static final int MAX_PAGE_SIZE = 50;

    private final AuthService auth;
    private final UserRepository users;
    private final RoleRepository roles;
    private final RefreshTokenService refreshTokens;
    private final AuditService audit;
    private final Clock clock;

    public AdminService(AuthService auth, UserRepository users, RoleRepository roles,
                        RefreshTokenService refreshTokens, AuditService audit, Clock clock) {
        this.auth = auth;
        this.users = users;
        this.roles = roles;
        this.refreshTokens = refreshTokens;
        this.audit = audit;
        this.clock = clock;
    }

    public List<Role> listRoles(Jwt actorJwt) {
        requireActor(actorJwt, "role:read");
        return roles.findAll().stream().sorted((a, b) -> a.getCode().compareTo(b.getCode())).toList();
    }

    public Page<UserAccount> listAccounts(Jwt actorJwt, int page, int size) {
        requireActor(actorJwt, "account:read");
        int p = Math.max(page, 0);
        int s = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        return users.findAllByOrderByCreatedAtDesc(PageRequest.of(p, s));
    }

    public UserAccount getAccount(Jwt actorJwt, UUID id) {
        requireActor(actorJwt, "account:read");
        return users.findById(id).orElseThrow(AdminService::notFound);
    }

    @Transactional
    public UserAccount changeRole(Jwt actorJwt, UUID targetId, String roleCode, ClientInfo client) {
        List<UserAccount> activeAdmins = lockActiveAdmins();
        UserAccount actor = requireActor(actorJwt, "role:assign");
        if (actor.getId().equals(targetId)) {
            throw ApiException.badRequest("CANNOT_CHANGE_SELF", "Không thể tự đổi role của chính mình.", List.of());
        }
        Role role = roles.findById(roleCode).orElseThrow(() ->
                ApiException.badRequest("UNKNOWN_ROLE", "Role không tồn tại.", List.of()));

        UserAccount target = users.findById(targetId).orElseThrow(AdminService::notFound);
        String oldRole = target.getRole();
        if (oldRole.equals(role.getCode())) return target;

        if (Role.ADMIN.equals(oldRole) && target.isActive()) ensureNotLastAdmin(activeAdmins);

        target.assignRole(role.getCode(), clock.instant());
        users.save(target);
        refreshTokens.revokeAllOfUser(target.getId(), "ROLE_CHANGED");
        audit.record("ROLE_CHANGED", target.getId(),
                "by=" + actor.getId() + " " + oldRole + "->" + role.getCode(), client, true);
        return target;
    }

    @Transactional
    public UserAccount changeStatus(Jwt actorJwt, UUID targetId, Status status, ClientInfo client) {
        List<UserAccount> activeAdmins = lockActiveAdmins();
        UserAccount actor = requireActor(actorJwt, "account:lock");
        if (actor.getId().equals(targetId)) {
            throw ApiException.badRequest("CANNOT_CHANGE_SELF", "Không thể tự khoá / mở khoá chính mình.", List.of());
        }
        UserAccount target = users.findById(targetId).orElseThrow(AdminService::notFound);
        if (target.getStatus() == status) return target;

        if (status == Status.DISABLED && Role.ADMIN.equals(target.getRole())) ensureNotLastAdmin(activeAdmins);

        target.changeStatus(status, clock.instant());
        users.save(target);
        if (status == Status.DISABLED) refreshTokens.revokeAllOfUser(target.getId(), "ACCOUNT_DISABLED");
        audit.record(status == Status.DISABLED ? "ACCOUNT_DISABLED" : "ACCOUNT_ENABLED", target.getId(),
                "by=" + actor.getId() + " " + ClientInfo.maskEmail(target.getEmail()), client, true);
        return target;
    }

    private UserAccount requireActor(Jwt actorJwt, String permission) {
        UserAccount actor = auth.me(actorJwt);
        boolean allowed = roles.findById(actor.getRole()).map(r -> r.hasPermission(permission)).orElse(false);
        if (!allowed) {
            throw ApiException.of(HttpStatus.FORBIDDEN, "FORBIDDEN", "Bạn không có quyền thực hiện thao tác này.");
        }
        return actor;
    }

    private List<UserAccount> lockActiveAdmins() {
        return users.findByRoleAndStatus(Role.ADMIN, Status.ACTIVE);
    }

    private static void ensureNotLastAdmin(List<UserAccount> activeAdmins) {
        if (activeAdmins.size() <= 1) {
            throw ApiException.of(HttpStatus.CONFLICT, "LAST_ADMIN",
                    "Không thể thực hiện: hệ thống phải còn ít nhất một quản trị viên đang hoạt động.");
        }
    }

    private static ApiException notFound() {
        return ApiException.of(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND", "Không tìm thấy tài khoản.");
    }

    /** Tạo ADMIN đầu tiên qua AUTH_BOOTSTRAP_ADMIN_EMAIL (chỉ có tác dụng khi chưa có ADMIN nào). */
    @Component
    public static class AdminBootstrap implements ApplicationRunner {
        private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

        private final AuthProperties props;
        private final UserRepository users;
        private final RefreshTokenService refreshTokens;
        private final AuditService audit;
        private final Clock clock;

        public AdminBootstrap(AuthProperties props, UserRepository users, RefreshTokenService refreshTokens,
                              AuditService audit, Clock clock) {
            this.props = props;
            this.users = users;
            this.refreshTokens = refreshTokens;
            this.audit = audit;
            this.clock = clock;
        }

        @Override
        @Transactional
        public void run(ApplicationArguments args) {
            String raw = props.bootstrapAdminEmail();
            if (raw == null || raw.isBlank()) return;
            if (users.countByRole(Role.ADMIN) > 0) {
                log.info("Đã có ADMIN -> bỏ qua AUTH_BOOTSTRAP_ADMIN_EMAIL (nên xoá biến này).");
                return;
            }
            String email = ClientInfo.normalizeEmail(raw);
            users.findByEmail(email).ifPresentOrElse(u -> {
                u.assignRole(Role.ADMIN, clock.instant());
                users.save(u);
                refreshTokens.revokeAllOfUser(u.getId(), "ROLE_CHANGED");
                audit.record("ADMIN_BOOTSTRAP", u.getId(), ClientInfo.maskEmail(email), null, true);
                log.warn("Đã nâng {} lên ADMIN. Hãy XOÁ AUTH_BOOTSTRAP_ADMIN_EMAIL khỏi cấu hình.",
                        ClientInfo.maskEmail(email));
            }, () -> log.warn("AUTH_BOOTSTRAP_ADMIN_EMAIL: chưa có tài khoản {} — đăng ký trước rồi khởi động lại.",
                    ClientInfo.maskEmail(email)));
        }
    }
}
