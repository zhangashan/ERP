package com.smarterp.service;

import com.smarterp.common.*;
import com.smarterp.dto.Dtos.*;
import com.smarterp.entity.SysUser;
import com.smarterp.mapper.SysUserMapper;
import com.smarterp.security.*;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
@RequiredArgsConstructor
public class AuthService {
    private final SysUserMapper userMapper;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final UserLoader loader;
    private final TotpService totp;
    private final CryptoService crypto;
    private final MenuService menuService;
    private final SettingService settings;
    private final Db db;
    private final AuditLogService auditLogs;
    private final Map<Integer, long[]> failures = new ConcurrentHashMap<>();
    private final LoginAttemptService loginAttempts;

    private volatile String dummy;

    public Map<String, Object> login(LoginReq r) {
        V.req(r, "请求体");
        String username = V.req(r.username(), "用户名", 64);
        if (r.password() == null || r.password().isEmpty()) throw BizException.bad("密码不能为空");
        // HIGH-02：按「用户名 + 客户端 IP」限流，锁定期间直接拒绝
        String attemptKey = LoginAttemptService.key(username, ClientIpResolver.current());
        loginAttempts.checkLocked(attemptKey);
        SysUser u = userMapper.selectOne(new QueryWrapper<SysUser>().eq("username", username));
        if (u == null) {
            if (dummy == null) dummy = encoder.encode("dummy-password");
            encoder.matches(r.password(), dummy);
            loginAttempts.recordFailure(attemptKey);
            loginAttempts.checkLocked(attemptKey);
            throw BizException.of(ErrorCode.BAD_CREDENTIALS);
        }
        if (!encoder.matches(r.password(), u.getPasswordHash())) {
            loginAttempts.recordFailure(attemptKey);
            loginAttempts.checkLocked(attemptKey);
            throw BizException.of(ErrorCode.BAD_CREDENTIALS);
        }
        loginAttempts.recordSuccess(attemptKey);
        if (!"ENABLED".equals(u.getStatus())) throw BizException.of(ErrorCode.ACCOUNT_DISABLED);
        if (Boolean.TRUE.equals(u.getTotpEnabled())) {
            return M.of("requires2fa", true, "tempToken", jwt.issueTemp(u.getId(), u.getUsername(), tokenVersion(u)), "expiresIn", JwtService.TEMP_TTL_MS / 1000);
        }
        return issue(u);
    }

    private Map<String, Object> issue(SysUser u) {
        db.update("UPDATE sys_users SET last_login_at = NOW(3) WHERE id = ?", u.getId());
        LoginUser lu = loader.build(u, null, 0);
        return M.of("requires2fa", false, "accessToken", jwt.issueAccess(u.getId(), u.getUsername(), tokenVersion(u)), "expiresIn", jwt.expiresInSeconds(),
                "user", M.of("id", lu.id(), "username", lu.username(), "displayName", lu.displayName(), "roleCode", lu.roleCode(),
                        "roleName", lu.roleName(), "totpEnabled", lu.totpEnabled(),
                        "warehouseIds", lu.isAdmin() ? List.of() : new ArrayList<>(lu.warehouseIds())));
    }

    private static int tokenVersion(SysUser u) { return u.getTokenVersion() == null ? 1 : u.getTokenVersion(); }

    private void throttle(Integer uid) {
        long[] f = failures.get(uid);
        if (f != null && f[0] >= 5 && System.currentTimeMillis() - f[1] < 300_000)
            throw BizException.of(ErrorCode.INVALID_2FA, "动态码错误次数过多，请 5 分钟后再试");
    }

    private void checkCode(Integer uid, String encSecret, String code, boolean antiReplay) {
        throttle(uid);
        String secret = encSecret == null ? null : crypto.decrypt(encSecret);
        boolean ok = antiReplay ? totp.verify(uid, secret, code) : totp.verify(secret, code);
        if (!ok) {
            failures.compute(uid, (k, f) -> {
                long now = System.currentTimeMillis();
                if (f == null || now - f[1] > 300_000) return new long[]{1, now};
                return new long[]{f[0] + 1, now};
            });
            throw BizException.of(ErrorCode.INVALID_2FA, "2FA 动态码错误");
        }
        failures.remove(uid);
    }

    public Map<String, Object> verify2fa(Verify2faReq r) {
        V.req(r, "请求体");
        Claims c = jwt.parse(r.tempToken(), JwtService.TEMP_2FA);
        if (c == null) throw BizException.of(ErrorCode.INVALID_2FA, "临时令牌已失效，请重新登录");
        SysUser u = userMapper.selectById(Integer.valueOf(c.getSubject()));
        if (u == null || !Boolean.TRUE.equals(u.getTotpEnabled())) throw BizException.of(ErrorCode.INVALID_2FA, "临时令牌已失效，请重新登录");
        if (JwtService.tokenVersion(c) != tokenVersion(u)) throw BizException.of(ErrorCode.INVALID_2FA, "临时令牌已失效，请重新登录");
        if (!"ENABLED".equals(u.getStatus())) throw BizException.of(ErrorCode.ACCOUNT_DISABLED);
        checkCode(u.getId(), u.getTotpSecret(), V.req(r.code(), "动态码", 6), true);
        if (!jwt.revoke(c.getId(), c.getExpiration().getTime())) throw BizException.of(ErrorCode.INVALID_2FA, "临时令牌已使用");
        return issue(u);
    }

    public List<Map<String, Object>> accessibleWarehouses() {
        Db.Where w = CurrentUser.scope(new Db.Where(), "id", null);
        return db.all("SELECT id, name", "FROM warehouses", w, " ORDER BY id");
    }

    public Map<String, Object> me() {
        LoginUser u = CurrentUser.get();
        return M.of("user", M.of("id", u.id(), "username", u.username(), "displayName", u.displayName(), "roleId", u.roleId(),
                        "roleCode", u.roleCode(), "roleName", u.roleName(), "totpEnabled", u.totpEnabled(),
                        "allWarehouses", u.isAdmin(), "warehouses", accessibleWarehouses()),
                "permissions", new ArrayList<>(u.permissions()),
                "menus", menuService.navTree(u.roleId(), u.isAdmin()),
                "aiEnabled", settings.aiEnabled());
    }

    public void logout() {
        LoginUser u = CurrentUser.get();
        jwt.revoke(u.tokenId(), u.tokenExp());
        // MED-01：登出时递增 token_version 并持久化，重启或多实例下已登出的 Token 也永久失效
        db.update("UPDATE sys_users SET token_version = COALESCE(token_version, 1) + 1 WHERE id = ?", u.id());
    }

    public Map<String, Object> status() { return M.of("totpEnabled", CurrentUser.get().totpEnabled()); }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> setup() {
        SysUser u = userMapper.lockById(CurrentUser.id());
        if (Boolean.TRUE.equals(u.getTotpEnabled())) throw BizException.state("两步验证已开启");
        String secret = totp.newSecret();
        db.update("UPDATE sys_users SET totp_pending_secret = ? WHERE id = ?", crypto.encrypt(secret), u.getId());
        String url = totp.otpauthUrl(u.getUsername(), secret);
        return M.of("secret", secret, "otpauthUrl", url, "qrCodeDataUrl", totp.qrDataUrl(url));
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> enable(CodeReq r) {
        String code = V.req(V.req(r, "请求体").code(), "动态码", 6);
        SysUser u = userMapper.lockById(CurrentUser.id());
        if (Boolean.TRUE.equals(u.getTotpEnabled())) throw BizException.state("两步验证已开启");
        if (u.getTotpPendingSecret() == null) throw BizException.state("请先生成两步验证密钥");
        checkCode(u.getId(), u.getTotpPendingSecret(), code, false);
        db.update("UPDATE sys_users SET totp_secret = totp_pending_secret, totp_pending_secret = NULL, totp_enabled = 1 WHERE id = ?", u.getId());
        totp.reset(u.getId());
        return M.of("totpEnabled", true);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> disable(CodeReq r) {
        String code = V.req(V.req(r, "请求体").code(), "动态码", 6);
        SysUser u = userMapper.lockById(CurrentUser.id());
        if (!Boolean.TRUE.equals(u.getTotpEnabled())) throw BizException.state("两步验证未开启");
        // LOW-03：关闭 2FA 需复核当前登录密码（请求字段 password）
        if (r.password() == null || r.password().isEmpty()) throw BizException.of(ErrorCode.BAD_PASSWORD, "关闭两步验证需输入当前登录密码");
        if (!encoder.matches(r.password(), u.getPasswordHash())) throw BizException.of(ErrorCode.BAD_PASSWORD, "当前登录密码错误");
        checkCode(u.getId(), u.getTotpSecret(), code, false);
        clear2fa(u.getId());
        return M.of("totpEnabled", false);
    }

    public void clear2fa(Integer userId) {
        db.update("UPDATE sys_users SET totp_enabled = 0, totp_secret = NULL, totp_pending_secret = NULL WHERE id = ?", userId);
        totp.reset(userId);
        failures.remove(userId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void changePassword(ChangePasswordReq r) {
        V.req(r, "请求体");
        if (r.oldPassword() == null || r.oldPassword().isEmpty()) throw BizException.of(ErrorCode.BAD_PASSWORD, "原密码不能为空");
        PasswordPolicy.validate(r.newPassword(), ErrorCode.BAD_PASSWORD);
        if (r.newPassword().equals(r.oldPassword())) throw BizException.of(ErrorCode.BAD_PASSWORD, "新密码不能与原密码相同");
        Integer uid = CurrentUser.id();
        SysUser u = userMapper.selectById(uid);
        if (u == null) throw BizException.notFound("用户不存在");
        if (!encoder.matches(r.oldPassword(), u.getPasswordHash())) {
            throw BizException.of(ErrorCode.BAD_PASSWORD, "原密码错误");
        }
        // MED-01：改密后递增 token_version，使此前签发的所有 JWT 立即失效
        db.update("UPDATE sys_users SET password_hash = ?, token_version = COALESCE(token_version, 1) + 1, updated_at = NOW(3) WHERE id = ?", encoder.encode(r.newPassword()), uid);
        auditLogs.record("AUTH", "CHANGE_PASSWORD", String.valueOf(uid), "用户修改个人密码");
    }
}
