package com.smarterp;

import com.smarterp.common.BizException;
import com.smarterp.common.Db;
import com.smarterp.common.Excel;
import com.smarterp.config.SecurityStartupCheck;
import com.smarterp.dto.Dtos.ModelsReq;
import com.smarterp.security.*;
import com.smarterp.service.*;
import com.smarterp.ai.CardEngine;
import com.smarterp.service.RoleService;
import com.smarterp.service.SettingService;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SecurityHardeningTest {

    @AfterEach
    void clear() { SecurityContextHolder.clearContext(); }

    private static void login(LoginUser u) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(u, null, List.of()));
    }

    private static LoginUser user(int id, int roleId, String roleCode, Set<Integer> wh) {
        return new LoginUser(id, "u" + id, "用户" + id, roleId, roleCode, roleCode, false, Set.of(), wh, "jti", 0L);
    }

    private static BizException expectBiz(org.junit.jupiter.api.function.Executable e) {
        return assertThrows(BizException.class, e);
    }

    // ---------------- CRIT-02 ----------------
    @Test
    void prodStartupFailsFastWithoutSecrets() {
        SecurityStartupCheck check = new SecurityStartupCheck();
        MockEnvironment prod = new MockEnvironment();
        prod.setActiveProfiles("prod");
        assertThrows(IllegalStateException.class, () -> check.postProcessEnvironment(prod, null));

        MockEnvironment weak = new MockEnvironment();
        weak.setActiveProfiles("prod");
        weak.setProperty("app.jwt.secret", SecurityStartupCheck.DEV_JWT_SECRET);
        weak.setProperty("app.security.encryption-key", SecurityStartupCheck.DEV_ENCRYPTION_KEY);
        weak.setProperty("spring.datasource.password", SecurityStartupCheck.DEV_DB_PASSWORD);
        assertThrows(IllegalStateException.class, () -> check.postProcessEnvironment(weak, null));

        MockEnvironment ok = new MockEnvironment();
        ok.setActiveProfiles("prod");
        ok.setProperty("app.jwt.secret", "Zx9!kP2vQ7mR4tY8wL1nB6cD3fG5hJ0sA");
        ok.setProperty("app.security.encryption-key", "9f8e7d6c5b4a39281706f5e4d3c2b1a09f8e7d6c5b4a39281706f5e4d3c2b1a0");
        ok.setProperty("spring.datasource.password", "S0me-Strong-Db-Pwd");
        assertDoesNotThrow(() -> check.postProcessEnvironment(ok, null));

        MockEnvironment dev = new MockEnvironment();
        dev.setActiveProfiles("dev");
        assertDoesNotThrow(() -> check.postProcessEnvironment(dev, null));
    }

    // ---------------- HIGH-01 ----------------
    @Test
    void ssrfGuardBlocksPrivateAndDangerousUrls() {
        UrlGuard g = new UrlGuard(false);
        for (String u : List.of("http://127.0.0.1/v1", "http://127.0.0.1:11434", "http://169.254.169.254/latest/meta-data",
                "http://10.0.0.1", "https://192.168.1.1/v1", "http://172.16.0.1", "http://172.31.255.255", "http://[::1]/v1",
                "http://0.0.0.0", "http://[::ffff:127.0.0.1]/v1", "http://[::ffff:169.254.169.254]", "http://[fd00::1]/v1",
                "http://localhost:11434/v1", "file:///etc/passwd", "gopher://example.com/", "ftp://example.com/",
                "http://user:pass@example.com/v1", "http://2130706433/")) {
            BizException e = expectBiz(() -> g.check(u));
            assertEquals(400, e.getErrorCode().getHttpStatus(), u);
        }
        assertEquals("https://api.openai.com/v1", g.check("https://api.openai.com/v1/"));
    }

    @Test
    void ssrfGuardAllowsPrivateWhenExplicitlyEnabled() {
        UrlGuard g = new UrlGuard(true);
        assertEquals("http://127.0.0.1:11434/v1", g.check("http://127.0.0.1:11434/v1"));
        assertEquals("http://localhost:11434", g.check("http://localhost:11434/"));
        expectBiz(() -> g.check("file:///etc/passwd"));
    }

    @Test
    void changingAiBaseUrlWithoutApiKeyIsRejected() {
        Db db = mock(Db.class);
        CryptoService crypto = mock(CryptoService.class);
        when(db.list("SELECT setting_key, setting_value FROM system_settings")).thenReturn(List.of(
                Map.of("settingKey", "ai_base_url", "settingValue", "https://api.openai.com/v1/"),
                Map.of("settingKey", "ai_api_key", "settingValue", "enc")));
        when(crypto.decrypt("enc")).thenReturn("sk-stored-secret");
        SettingService s = new SettingService(db, crypto, "", new UrlGuard(false));

        BizException e = expectBiz(() -> s.resolveModelsTarget(new ModelsReq("https://api.deepseek.com/v1", "")));
        assertEquals(400, e.getErrorCode().getHttpStatus());
        assertTrue(e.getMessage().contains("更换 AI 接口地址时必须重新填写 API Key"));
        expectBiz(() -> s.resolveModelsTarget(new ModelsReq("https://api.deepseek.com", null)));

        // 同一地址（仅尾部斜杠差异）可复用已保存 Key
        SettingService.ModelsTarget same = s.resolveModelsTarget(new ModelsReq("https://api.openai.com/v1", ""));
        assertEquals("sk-stored-secret", same.apiKey());
        SettingService.ModelsTarget none = s.resolveModelsTarget(null);
        assertEquals("https://api.openai.com/v1", none.baseUrl());
        assertEquals("sk-stored-secret", none.apiKey());
        // 换址但重新填写 Key 放行
        SettingService.ModelsTarget changed = s.resolveModelsTarget(new ModelsReq("https://api.deepseek.com/v1", "sk-new"));
        assertEquals("sk-new", changed.apiKey());
        // 拉取模型时同样拦截内网地址
        expectBiz(() -> s.resolveModelsTarget(new ModelsReq("http://169.254.169.254", "sk-x")));
    }

    // ---------------- HIGH-02 ----------------
    @Test
    void loginLocksAfterFiveFailuresAndResetsOnSuccess() {
        LoginAttemptService s = new LoginAttemptService();
        AtomicLong now = new AtomicLong(1_000_000L);
        s.setClock(now::get);
        String key = LoginAttemptService.key("Admin", "1.2.3.4");
        assertEquals(LoginAttemptService.key("admin", "1.2.3.4"), key);
        for (int i = 0; i < 4; i++) {
            s.checkLocked(key);
            assertFalse(s.recordFailure(key));
        }
        s.checkLocked(key);
        assertTrue(s.recordFailure(key));
        BizException e = expectBiz(() -> s.checkLocked(key));
        assertTrue(e.getMessage().contains("锁定"));
        // 其他 IP 不受影响
        assertDoesNotThrow(() -> s.checkLocked(LoginAttemptService.key("admin", "5.6.7.8")));
        now.addAndGet(LoginAttemptService.LOCK_MS + 1);
        assertDoesNotThrow(() -> s.checkLocked(key));

        String k2 = LoginAttemptService.key("sales01", "1.1.1.1");
        for (int i = 0; i < 4; i++) s.recordFailure(k2);
        s.recordSuccess(k2);
        for (int i = 0; i < 4; i++) assertFalse(s.recordFailure(k2));
        assertDoesNotThrow(() -> s.checkLocked(k2));
    }

    @Test
    void passwordPolicyRequiresLengthLettersAndDigits() {
        assertFalse(PasswordPolicy.isStrong("12345678"));
        assertFalse(PasswordPolicy.isStrong("abcdefgh"));
        assertFalse(PasswordPolicy.isStrong("abc123"));
        assertFalse(PasswordPolicy.isStrong("a1b2c3d"));
        assertFalse(PasswordPolicy.isStrong("abcd1234"));
        assertTrue(PasswordPolicy.isStrong("Admin@2026"));
        BizException e = expectBiz(() -> PasswordPolicy.validate("12345678", com.smarterp.common.ErrorCode.BAD_REQUEST));
        assertEquals(400, e.getErrorCode().getHttpStatus());
    }

    // ---------------- HIGH-04 ----------------
    @Test
    void roleGrantPreventsPrivilegeEscalation() {
        Db db = mock(Db.class);
        RoleService roles = new RoleService(null, db);
        login(user(9, 5, "sub_admin", Set.of()));
        when(db.ints("SELECT menu_id FROM sys_role_menus WHERE role_id = ?", 5)).thenReturn(List.of(1, 2, 3));

        BizException own = expectBiz(() -> roles.checkGrantScope(5, new LinkedHashSet<>(List.of(1))));
        assertEquals(403, own.getErrorCode().getHttpStatus());

        when(db.ints("SELECT menu_id FROM sys_role_menus WHERE role_id = ?", 6)).thenReturn(List.of(1));
        BizException beyond = expectBiz(() -> roles.checkGrantScope(6, new LinkedHashSet<>(List.of(1, 2, 99))));
        assertEquals(403, beyond.getErrorCode().getHttpStatus());

        assertDoesNotThrow(() -> roles.checkGrantScope(6, new LinkedHashSet<>(List.of(1, 2, 3))));

        login(user(1, 1, "admin", Set.of()));
        assertDoesNotThrow(() -> roles.checkGrantScope(1, new LinkedHashSet<>(List.of(1, 99))));
    }

    // ---------------- HIGH-06 ----------------
    @Test
    void excelFormulaInjectionIsNeutralized() {
        for (String s : List.of("=CMD(...)", "+1+1", "-2+3", "@SUM(...)", "  =1+1", "\t=1+1", "\r=1+1")) {
            assertEquals("'" + s, Excel.sanitizeCell(s), s);
        }
        assertEquals("机器狗", Excel.sanitizeCell("机器狗"));
        assertEquals("PET-001", Excel.sanitizeCell("PET-001"));
        assertEquals("abc=1", Excel.sanitizeCell("abc=1"));
        BigDecimal n = new BigDecimal("-12.50");
        assertSame(n, Excel.sanitizeCell(n));
        assertEquals(Integer.valueOf(-3), Excel.sanitizeCell(-3));
    }

    @Test
    void xlsxMagicNumberIsChecked() {
        assertTrue(ProductService.isXlsxMagic(new byte[]{0x50, 0x4B, 0x03, 0x04, 0x14, 0x00}));
        assertFalse(ProductService.isXlsxMagic(new byte[]{(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0}));
        assertFalse(ProductService.isXlsxMagic("<htm".getBytes()));
        assertFalse(ProductService.isXlsxMagic(new byte[]{0x50, 0x4B}));
        assertEquals(5000, ProductService.MAX_IMPORT_ROWS);
    }

    // ---------------- MED-01 ----------------
    @Test
    void jwtCarriesTokenVersion() {
        JwtService jwt = new JwtService("unit-test-secret-unit-test-secret-0123456789", 60_000);
        Claims c = jwt.parse(jwt.issueAccess(7, "admin", 3), JwtService.ACCESS);
        assertNotNull(c);
        assertEquals(3, JwtService.tokenVersion(c));
        assertEquals(3, ((Number) c.get("ver")).intValue());
        Claims legacy = jwt.parse(jwt.issueAccess(7, "admin"), JwtService.ACCESS);
        assertEquals(1, JwtService.tokenVersion(legacy));
        Claims t = jwt.parse(jwt.issueTemp(7, "admin", 4), JwtService.TEMP_2FA);
        assertEquals(4, JwtService.tokenVersion(t));
    }

    // ---------------- MED-03 ----------------
    @Test
    void uploadsGuardBlocksNonImageFiles() throws Exception {
        var filter = new com.smarterp.config.UploadsGuardFilter();
        var req = new org.springframework.mock.web.MockHttpServletRequest("GET", "/uploads/product/a.html");
        var resp = new org.springframework.mock.web.MockHttpServletResponse();
        boolean[] called = {false};
        filter.doFilter(req, resp, (a, b) -> called[0] = true);
        assertEquals(404, resp.getStatus());
        assertFalse(called[0]);

        var req2 = new org.springframework.mock.web.MockHttpServletRequest("GET", "/uploads/product/a.png");
        var resp2 = new org.springframework.mock.web.MockHttpServletResponse();
        filter.doFilter(req2, resp2, (a, b) -> called[0] = true);
        assertTrue(called[0]);
        assertEquals("nosniff", resp2.getHeader("X-Content-Type-Options"));
        assertTrue(resp2.getHeader("Content-Security-Policy").contains("sandbox"));
    }

    // ---------------- MED-04 ----------------
    @Test
    void exportRowLimitIsBounded() {
        assertEquals(20000, Excel.MAX_EXPORT_ROWS);
    }

    // ---------------- MED-05 ----------------
    @Test
    void financeScopeSqlUsesOrderWarehouse() {
        assertTrue(com.smarterp.service.FinanceService.BILL_WAREHOUSE_EXPR.contains("sales_orders"));
        assertTrue(com.smarterp.service.FinanceService.BILL_WAREHOUSE_EXPR.contains("purchase_orders"));
    }

    // ---------------- LOW-01 ----------------
    @Test
    void forwardedForOnlyTrustedFromProxies() {
        ClientIpResolver r = new ClientIpResolver("127.0.0.1,::1,0:0:0:0:0:0:0:1");
        var direct = new org.springframework.mock.web.MockHttpServletRequest();
        direct.setRemoteAddr("203.0.113.9");
        direct.addHeader("X-Forwarded-For", "8.8.8.8");
        assertEquals("203.0.113.9", r.resolve(direct));

        var proxied = new org.springframework.mock.web.MockHttpServletRequest();
        proxied.setRemoteAddr("127.0.0.1");
        proxied.addHeader("X-Forwarded-For", "198.51.100.7, 127.0.0.1");
        assertEquals("198.51.100.7", r.resolve(proxied));
    }

    // ---------------- LOW-03 ----------------
    @Test
    void totpReplayFallsBackToMemoryWithoutDatabase() {
        TotpService totp = new TotpService("SmartERP");
        String secret = totp.newSecret();
        long step = System.currentTimeMillis() / 1000 / 30;
        String code = TotpService.generate(TotpService.decode(secret), step);
        assertTrue(totp.verify(42, secret, code));
        assertFalse(totp.verify(42, secret, code));
    }

    // ---------------- MED-08 ----------------
    @Test
    void coreDtosCarryValidationAnnotations() throws Exception {
        var f = com.smarterp.dto.Dtos.LoginReq.class.getMethod("username");
        assertTrue(f.isAnnotationPresent(jakarta.validation.constraints.NotBlank.class));
        var p = com.smarterp.dto.Dtos.UserCreateReq.class.getMethod("password");
        assertTrue(p.isAnnotationPresent(jakarta.validation.constraints.Size.class));
    }

    // ================= 二轮补修 =================

    private static LoginUser permUser(int id, int roleId, String roleCode, Set<String> perms, Set<Integer> wh) {
        return new LoginUser(id, "u" + id, "用户" + id, roleId, roleCode, roleCode, false, perms, wh, "jti-" + id, 0L);
    }

    @Test
    void defaultProfileIsProdAndSpringdocDisabledEverywhere() throws Exception {
        var yml = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/application.yml"));
        assertTrue(yml.contains("default: prod"), "application.yml 应设置 spring.profiles.default: prod");
        assertFalse(yml.contains("SPRING_PROFILES_ACTIVE:dev"), "不应再默认激活 dev");
        assertTrue(java.nio.file.Files.exists(java.nio.file.Path.of("src/main/resources/application-prod.yml")));
        for (String f : List.of("application.yml", "application-dev.yml", "application-prod.yml")) {
            String s = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/" + f));
            int i = s.indexOf("springdoc:");
            assertTrue(i >= 0, f);
            String block = s.substring(i, Math.min(s.length(), i + 160));
            assertEquals(2, block.split("\\$\\{SPRINGDOC_ENABLED:false\\}", -1).length - 1, f + " springdoc 应默认关闭");
            assertFalse(block.contains("enabled: true"), f);
        }
        // 未指定 profile 时按默认 profile 判定：默认 prod 时缺少密钥必须 fail-fast
        MockEnvironment none = new MockEnvironment();
        none.setDefaultProfiles("prod");
        assertThrows(IllegalStateException.class, () -> new SecurityStartupCheck().postProcessEnvironment(none, null));
    }

    @Test
    void saveAiRejectsBaseUrlChangeWithoutNewKey() {
        Db db = mock(Db.class);
        CryptoService crypto = mock(CryptoService.class);
        when(db.one("SELECT setting_value FROM system_settings WHERE setting_key = ?", "ai_base_url")).thenReturn(Map.of("settingValue", "https://api.openai.com/v1"));
        when(db.one("SELECT setting_value FROM system_settings WHERE setting_key = ?", "ai_api_key")).thenReturn(Map.of("settingValue", "enc"));
        SettingService s = new SettingService(db, crypto, "", new UrlGuard(false));
        var changed = new com.smarterp.dto.Dtos.AiSettingReq(true, "chat_completions", "https://api.deepseek.com/v1", "m", 30000, "", false);
        BizException e = expectBiz(() -> s.saveAi(changed));
        assertEquals(400, e.getErrorCode().getHttpStatus());
        assertTrue(e.getMessage().contains("更换 AI 接口地址时必须重新填写 API Key"));
        verify(db, never()).update(startsWith("INSERT INTO system_settings"), any(), any(), any(), any());
        // 显式清空旧 Key 时允许换址
        var clear = new com.smarterp.dto.Dtos.AiSettingReq(true, "chat_completions", "https://api.deepseek.com/v1", "m", 30000, "", true);
        login(permUser(1, 1, "admin", Set.of(), Set.of()));
        assertDoesNotThrow(() -> s.saveAi(clear));
    }

    @Test
    void allowedPrivateHostsPermitsOnlyListedHosts() {
        UrlGuard g = new UrlGuard(false, "127.0.0.1, localhost");
        assertEquals("http://127.0.0.1:11434/v1", g.check("http://127.0.0.1:11434/v1"));
        assertEquals("http://localhost:11434", g.check("http://localhost:11434/"));
        expectBiz(() -> g.check("http://169.254.169.254/latest"));
        expectBiz(() -> g.check("http://10.0.0.8:8080/v1"));
        expectBiz(() -> g.check("file:///etc/passwd"));
        UrlGuard none = new UrlGuard(false, "");
        expectBiz(() -> none.check("http://127.0.0.1:11434/v1"));
    }

    @Test
    void accountLocksAfterTenFailuresAcrossIps() {
        LoginAttemptService s = new LoginAttemptService();
        AtomicLong now = new AtomicLong(5_000_000L);
        s.setClock(now::get);
        for (int i = 0; i < 9; i++) {
            String k = LoginAttemptService.key("victim", "10.0.0." + i);
            s.checkLocked(k);
            assertFalse(s.recordFailure(k));
        }
        String tenth = LoginAttemptService.key("VICTIM", "10.0.0.99");
        assertTrue(s.recordFailure(tenth));
        BizException e = expectBiz(() -> s.checkLocked(LoginAttemptService.key("victim", "10.0.0.200")));
        assertTrue(e.getMessage().contains("锁定"));
        // 其他账号不受影响
        assertDoesNotThrow(() -> s.checkLocked(LoginAttemptService.key("other", "10.0.0.200")));
        now.addAndGet(LoginAttemptService.LOCK_MS + 1);
        assertDoesNotThrow(() -> s.checkLocked(LoginAttemptService.key("victim", "10.0.0.200")));

        // 登录成功同时清零账号维度
        for (int i = 0; i < 6; i++) s.recordFailure(LoginAttemptService.key("bob", "10.1.0." + i));
        s.recordSuccess(LoginAttemptService.key("bob", "10.1.0.0"));
        for (int i = 0; i < 9; i++) assertFalse(s.recordFailure(LoginAttemptService.key("bob", "10.2.0." + i)));
    }

    @Test
    void passwordPolicyRequiresThreeOfFourClasses() {
        assertFalse(PasswordPolicy.isStrong("abcd1234"));
        assertFalse(PasswordPolicy.isStrong("ABCD1234"));
        assertFalse(PasswordPolicy.isStrong("abcdefgh"));
        assertTrue(PasswordPolicy.isStrong("Abcd1234"));
        assertTrue(PasswordPolicy.isStrong("abcd123!"));
        assertTrue(PasswordPolicy.isStrong("ABCD123!"));
        assertTrue(PasswordPolicy.isStrong("Admin@2026"));
        assertFalse(PasswordPolicy.isStrong("Ab1!"));
    }

    @Test
    void forwardedForIsParsedRightToLeft() {
        ClientIpResolver r = new ClientIpResolver("127.0.0.1,::1,10.0.0.1");
        var req = new org.springframework.mock.web.MockHttpServletRequest();
        req.setRemoteAddr("127.0.0.1");
        req.addHeader("X-Forwarded-For", "8.8.8.8, 198.51.100.7, 10.0.0.1");
        assertEquals("198.51.100.7", r.resolve(req));
    }

    @Test
    void nonAdminCannotGrantStrongerRoleOrChangeOwnRole() {
        Db db = mock(Db.class);
        var roleMapper = mock(com.smarterp.mapper.SysRoleMapper.class);
        var userMapper = mock(com.smarterp.mapper.SysUserMapper.class);
        UserService users = new UserService(userMapper, roleMapper, mock(org.springframework.security.crypto.password.PasswordEncoder.class), null, db);
        com.smarterp.entity.SysUser selfUser = new com.smarterp.entity.SysUser();
        selfUser.setId(9); selfUser.setRoleId(5);
        when(userMapper.lockById(9)).thenReturn(selfUser);
        login(permUser(9, 5, "sub_admin", Set.of(), Set.of()));
        com.smarterp.entity.SysRole strong = new com.smarterp.entity.SysRole();
        strong.setId(6); strong.setCode("manager");
        when(roleMapper.selectById(any())).thenReturn(strong);
        when(db.ints("SELECT menu_id FROM sys_role_menus WHERE role_id = ?", 5)).thenReturn(List.of(1, 2));
        when(db.ints("SELECT menu_id FROM sys_role_menus WHERE role_id = ?", 6)).thenReturn(List.of(1, 2, 3));
                BizException c = expectBiz(() -> users.create(new com.smarterp.dto.Dtos.UserCreateReq("n1", "Abcd1234!", "新人", "ENABLED", 6, List.of())));
        assertEquals(403, c.getErrorCode().getHttpStatus(), c.getMessage());
        BizException self = expectBiz(() -> users.assign(9, new com.smarterp.dto.Dtos.UserAssignReq(6, List.of())));
        assertEquals(403, self.getErrorCode().getHttpStatus());
    }

    @Test
    void nonAdminCannotRenameRoleCodeToAdmin() {
        Db db = mock(Db.class);
        var mapper = mock(com.smarterp.mapper.SysRoleMapper.class);
        RoleService roles = new RoleService(mapper, db);
        login(permUser(9, 5, "sub_admin", Set.of(), Set.of()));
        com.smarterp.entity.SysRole r = new com.smarterp.entity.SysRole();
        r.setId(6); r.setCode("clerk"); r.setIsBuiltin(false);
        when(mapper.lockById(6)).thenReturn(r);
        BizException e = expectBiz(() -> roles.update(6, new com.smarterp.dto.Dtos.RoleReq("文员", "ADMIN", null)));
        assertEquals(403, e.getErrorCode().getHttpStatus());
        BizException c = expectBiz(() -> roles.create(new com.smarterp.dto.Dtos.RoleReq("伪管理", "Admin", null)));
        assertEquals(403, c.getErrorCode().getHttpStatus(), c.getMessage());

        com.smarterp.entity.SysRole admin = new com.smarterp.entity.SysRole();
        admin.setId(1); admin.setCode("admin"); admin.setIsBuiltin(false);
        when(mapper.lockById(1)).thenReturn(admin);
        login(permUser(1, 1, "admin", Set.of(), Set.of()));
        expectBiz(() -> roles.update(1, new com.smarterp.dto.Dtos.RoleReq("超级管理员", "root", null)));
    }

    @Test
    void importStopsAfterFiveThousandRowsAndRejectsZipBomb() throws Exception {
        var bos = new java.io.ByteArrayOutputStream();
        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of("SKU", "名称"));
        for (int i = 0; i < 5001; i++) rows.add(List.of("S" + i, "商品" + i));
        com.alibaba.excel.EasyExcel.write(bos).sheet().doWrite(rows);
        var file = new org.springframework.mock.web.MockMultipartFile("file", "p.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bos.toByteArray());
        ProductService ps = new ProductService(null, null, null);
        BizException e = expectBiz(() -> ps.importExcel(file));
        assertTrue(e.getMessage().contains("5000"), e.getMessage());

        var bomb = new java.io.ByteArrayOutputStream();
        try (var zos = new java.util.zip.ZipOutputStream(bomb)) {
            zos.putNextEntry(new java.util.zip.ZipEntry("xl/sharedStrings.xml"));
            byte[] chunk = new byte[1024 * 1024];
            for (int i = 0; i < 31; i++) zos.write(chunk);
            zos.closeEntry();
        }
        BizException z = expectBiz(() -> ProductService.checkZipBomb(new java.io.ByteArrayInputStream(bomb.toByteArray())));
        assertEquals(400, z.getErrorCode().getHttpStatus());
        assertTrue(z.getMessage().contains("30MB"));
    }

    @Test
    void logoutIncrementsTokenVersion() {
        Db db = mock(Db.class);
        JwtService jwt = mock(JwtService.class);
        AuthService auth = new AuthService(null, null, jwt, null, null, null, null, null, db, null, null);
        login(permUser(7, 2, "sales", Set.of(), Set.of()));
        auth.logout();
        verify(jwt).revoke("jti-7", 0L);
        verify(db).update(contains("token_version = COALESCE(token_version, 1) + 1"), eq(7));
    }

    @Test
    void uploadsRequireAuthentication() throws Exception {
        String src = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/java/com/smarterp/config/SecurityConfig.java"));
        assertFalse(src.contains("\"/uploads/**\").permitAll()"));
        assertTrue(src.contains("/uploads/**"));
    }

    @Test
    void lowStockIsDeliveredPerWarehouseAuthorizedUser() {
        Db db = mock(Db.class);
        NotificationService ns = new NotificationService(db);
        when(db.one(startsWith("SELECT w.name"), eq(3), eq(2))).thenReturn(Map.of("wname", "主仓", "sku", "PET-1", "pname", "机器狗", "unit", "台"));
        when(db.ints(contains("FROM sys_users u JOIN sys_roles r"), eq(2))).thenReturn(List.of(1, 4));
        when(db.exists(startsWith("SELECT COUNT(*) FROM notifications"), any(), any())).thenReturn(false);
        ns.notifyLowStock(2, 3, BigDecimal.ONE, BigDecimal.TEN);
        verify(db).update(startsWith("INSERT INTO notifications (user_id"), eq(1), any(), any(), any());
        verify(db).update(startsWith("INSERT INTO notifications (user_id"), eq(4), any(), any(), any());
        verify(db, never()).update(contains("VALUES (NULL"), any(), any(), any());
    }

    @Test
    void totpFailsClosedWhenDatabaseWriteFails() {
        Db db = mock(Db.class);
        when(db.list(startsWith("SELECT MAX(time_step)"), any())).thenThrow(new org.springframework.dao.DataAccessResourceFailureException("down"));
        TotpService totp = new TotpService("SmartERP");
        totp.setDb(db);
        String secret = totp.newSecret();
        long step = System.currentTimeMillis() / 1000 / 30;
        String code = TotpService.generate(TotpService.decode(secret), step);
        assertFalse(totp.verify(42, secret, code));
    }

    @Test
    void exportSqlCarriesLimitAndFinanceListIsWarehouseScoped() {
        Db db = mock(Db.class);
        when(db.all(anyString(), anyString(), any(), anyString())).thenReturn(List.of());
        FinanceService fs = new FinanceService(db);
        login(permUser(1, 1, "admin", Set.of(), Set.of()));
        fs.export("RECEIVABLE", null, null, null, null, null, null, new com.smarterp.common.PageQuery());
        var order = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(db).all(anyString(), anyString(), any(), order.capture());
        assertTrue(order.getValue().contains("LIMIT 20000"), order.getValue());

        Db db2 = mock(Db.class);
        when(db2.page(anyString(), anyString(), any(), anyString(), any())).thenReturn(new com.smarterp.common.PageResult<Map<String, Object>>(List.of(), 0, 1, 10, null));
        when(db2.one(anyString(), any(Object[].class))).thenReturn(Map.of());
        FinanceService fs2 = new FinanceService(db2);
        login(permUser(8, 3, "finance", Set.of("finance:ar:list"), Set.of(2)));
        fs2.list("RECEIVABLE", null, null, null, null, null, null, new com.smarterp.common.PageQuery());
        var where = org.mockito.ArgumentCaptor.forClass(Db.Where.class);
        verify(db2).page(anyString(), anyString(), where.capture(), anyString(), any());
        assertTrue(where.getValue().sql().contains("IN ("), where.getValue().sql());
        assertTrue(where.getValue().params().contains(2));

        Db db3 = mock(Db.class);
        when(db3.one(contains("FROM finance_bills b WHERE b.id = ?"), eq(11))).thenReturn(new HashMap<>(Map.of("id", 11, "billType", "RECEIVABLE")));
        when(db3.one(startsWith("SELECT " + FinanceService.BILL_WAREHOUSE_EXPR), eq(11))).thenReturn(Map.of("warehouseId", 9));
        FinanceService fs3 = new FinanceService(db3);
        login(permUser(8, 3, "finance", Set.of("finance:ar:list"), Set.of(2)));
        BizException e = expectBiz(() -> fs3.detail(11));
        assertEquals(403, e.getErrorCode().getHttpStatus());
    }


    // ================= 三轮补修 =================

    private static com.smarterp.entity.SysUser sysUser(int id, int roleId) {
        var u = new com.smarterp.entity.SysUser();
        u.setId(id); u.setRoleId(roleId); u.setUsername("user" + id); u.setStatus("ENABLED");
        return u;
    }

    private static com.smarterp.entity.SysRole sysRole(int id, String code) {
        var r = new com.smarterp.entity.SysRole();
        r.setId(id); r.setCode(code);
        return r;
    }

    @Test
    void subAdminCannotManageSelfOrStrongerAccounts() {
        var userMapper = mock(com.smarterp.mapper.SysUserMapper.class);
        var roleMapper = mock(com.smarterp.mapper.SysRoleMapper.class);
        Db db = mock(Db.class);
        UserService users = new UserService(userMapper, roleMapper, mock(org.springframework.security.crypto.password.PasswordEncoder.class), null, db);
        login(permUser(9, 5, "sub_admin", Set.of(), Set.of()));

        when(userMapper.lockById(9)).thenReturn(sysUser(9, 5));
        when(userMapper.lockById(3)).thenReturn(sysUser(3, 6));
        when(roleMapper.selectById(5)).thenReturn(sysRole(5, "sub_admin"));
        when(roleMapper.selectById(6)).thenReturn(sysRole(6, "manager"));
        when(db.ints("SELECT menu_id FROM sys_role_menus WHERE role_id = ?", 5)).thenReturn(List.of(1, 2));
        when(db.ints("SELECT menu_id FROM sys_role_menus WHERE role_id = ?", 6)).thenReturn(List.of(1, 2, 3));

        var reset = new com.smarterp.dto.Dtos.ResetPasswordReq("Abcd1234!");
        var upd = new com.smarterp.dto.Dtos.UserUpdateReq(null, "改名", "ENABLED");
        for (int target : new int[]{9, 3}) {
            assertEquals(403, expectBiz(() -> users.resetPassword(target, reset)).getErrorCode().getHttpStatus(), "reset " + target);
            assertEquals(403, expectBiz(() -> users.disable2fa(target)).getErrorCode().getHttpStatus(), "2fa " + target);
            assertEquals(403, expectBiz(() -> users.delete(target)).getErrorCode().getHttpStatus(), "delete " + target);
            assertEquals(403, expectBiz(() -> users.update(target, upd)).getErrorCode().getHttpStatus(), "update " + target);
        }
        verify(userMapper, never()).deleteById(any(java.io.Serializable.class));
        verify(db, never()).update(startsWith("UPDATE sys_users SET password_hash"), any(), any());

        // 权限不高于自身的其他账号可以操作
        when(userMapper.lockById(4)).thenReturn(sysUser(4, 7));
        when(roleMapper.selectById(7)).thenReturn(sysRole(7, "clerk"));
        when(db.ints("SELECT menu_id FROM sys_role_menus WHERE role_id = ?", 7)).thenReturn(List.of(1));
        assertDoesNotThrow(() -> users.resetPassword(4, reset));
    }

    @Test
    void aiPmpTaskCardRespectsProjectAccess() {
        Db db = mock(Db.class);
        var mapper = mock(com.smarterp.mapper.AiActionCardMapper.class);
        var guard = mock(com.smarterp.pmp.service.PmpAccessGuard.class);
        CardEngine engine = new CardEngine(mapper, db, new com.fasterxml.jackson.databind.ObjectMapper(),
                new org.springframework.transaction.PlatformTransactionManager() {
                    public org.springframework.transaction.TransactionStatus getTransaction(org.springframework.transaction.TransactionDefinition d) { return new org.springframework.transaction.support.SimpleTransactionStatus(); }
                    public void commit(org.springframework.transaction.TransactionStatus s) { }
                    public void rollback(org.springframework.transaction.TransactionStatus s) { }
                }, null, null, null, null, null)
                .withPmpAccessGuard(guard);
        login(permUser(8, 3, "pm_user", Set.of("pmp:task:add"), Set.of()));
        when(guard.accessibleProjectIds(any())).thenReturn(new LinkedHashSet<>(List.of(2)));

        // 生成阶段：只能看到可访问项目，SQL 带 id IN (2)
        when(db.one(contains("FROM pmp_projects WHERE id = ? AND id IN"), eq(2), eq(2))).thenReturn(Map.of("id", 2, "code", "P2", "name", "可见项目"));
        var visible = engine.create(1, 1L, "CREATE_PMP_TASK", new HashMap<>(Map.of("projectId", 2, "title", "任务", "wbsCode", "1.1")));
        assertTrue(visible.getPayload().contains("\"projectId\":2"), visible.getPayload());
        // 无权项目按 ID 查询不到，且不会退化为不带范围的查询
        var hidden = engine.create(1, 1L, "CREATE_PMP_TASK", new HashMap<>(Map.of("projectId", 5, "projectName", "秘密项目", "title", "任务", "wbsCode", "1.2")));
        assertTrue(hidden.getPayload().contains("\"projectName\":null"), hidden.getPayload());
        assertFalse(hidden.getPayload().contains("秘密项目"), hidden.getPayload());
        assertTrue(hidden.getMissingFields().contains("projectId"), hidden.getMissingFields());
        verify(db, never()).one(eq("SELECT id, code, name FROM pmp_projects WHERE id = ?"), any());

        // 执行阶段：authorize 调用 requireProjectWriteAccess，无写权限抛 403
        var card = new com.smarterp.entity.AiActionCard();
        card.setId(10L); card.setSessionId(1); card.setActionType("CREATE_PMP_TASK"); card.setStatus("PENDING");
        card.setPayload("{\"projectId\":5,\"title\":\"任务\",\"wbsCode\":\"1.2\"}");
        card.setMissingFields("[]");
        when(mapper.lockById(10L)).thenReturn(card);
        when(db.exists(startsWith("SELECT COUNT(*) FROM ai_sessions"), eq(1), eq(8))).thenReturn(true);
        doThrow(BizException.of(com.smarterp.common.ErrorCode.FORBIDDEN, "无权在该项目下执行写操作"))
                .when(guard).requireProjectWriteAccess(5);
        BizException e = expectBiz(() -> engine.confirm(10L, null));
        assertEquals(403, e.getErrorCode().getHttpStatus());
        verify(guard).requireProjectWriteAccess(5);
        verify(db, never()).insertId(startsWith("INSERT INTO pmp_tasks"), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void siteUploadsArePublicButOtherUploadsRequireLogin() throws Exception {
        String sec = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/java/com/smarterp/config/SecurityConfig.java"));
        assertTrue(sec.contains(".requestMatchers(HttpMethod.GET, \"/uploads/site/**\").permitAll()"));
        assertFalse(sec.contains("\"/uploads/**\").permitAll()"));

        var filter = new com.smarterp.config.UploadsGuardFilter();
        var req = new org.springframework.mock.web.MockHttpServletRequest("GET", "/uploads/site/logo.png");
        var resp = new org.springframework.mock.web.MockHttpServletResponse();
        boolean[] called = {false};
        filter.doFilter(req, resp, (a, b) -> called[0] = true);
        assertTrue(called[0]);
        assertEquals("nosniff", resp.getHeader("X-Content-Type-Options"));
        assertTrue(resp.getHeader("Content-Security-Policy").contains("sandbox"));

        var bad = new org.springframework.mock.web.MockHttpServletRequest("GET", "/uploads/site/logo.html");
        var badResp = new org.springframework.mock.web.MockHttpServletResponse();
        boolean[] called2 = {false};
        filter.doFilter(bad, badResp, (a, b) -> called2[0] = true);
        assertEquals(404, badResp.getStatus());
        assertFalse(called2[0]);

        var dir = java.nio.file.Files.createTempDirectory("erp-upload-test");
        FileService fs = new FileService(dir.toString());
        byte[] png = new byte[]{(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0, 0, 0, 13};
        var site = fs.upload(new org.springframework.mock.web.MockMultipartFile("file", "logo.png", "image/png", png), "site");
        assertTrue(String.valueOf(site.get("url")).startsWith("/uploads/site/"), String.valueOf(site.get("url")));
        var product = fs.upload(new org.springframework.mock.web.MockMultipartFile("file", "p.png", "image/png", png), null);
        assertTrue(String.valueOf(product.get("url")).startsWith("/uploads/product/"));
    }

}
