package com.smarterp.security;

import com.smarterp.common.BizException;
import com.smarterp.common.ErrorCode;

import java.nio.charset.StandardCharsets;

/** 强密码策略（HIGH-02）：长度 8~64 且至少包含大写字母、小写字母、数字、特殊字符中的三类。仅用于设置/修改/重置密码，不影响已有账号登录。 */
public final class PasswordPolicy {
    private PasswordPolicy() {}

    /** 8~64 位，且大写字母、小写字母、数字、特殊字符四类中至少包含三类。 */
    public static boolean isStrong(String pwd) {
        if (pwd == null || pwd.length() < 8 || pwd.length() > 64) return false;
        boolean upper = false, lower = false, digit = false, special = false;
        for (int i = 0; i < pwd.length(); i++) {
            char c = pwd.charAt(i);
            if (c >= 'A' && c <= 'Z') upper = true;
            else if (c >= 'a' && c <= 'z') lower = true;
            else if (c >= '0' && c <= '9') digit = true;
            else special = true;
        }
        int kinds = (upper ? 1 : 0) + (lower ? 1 : 0) + (digit ? 1 : 0) + (special ? 1 : 0);
        return kinds >= 3 && pwd.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    public static void validate(String pwd, ErrorCode code) {
        if (pwd == null || pwd.isEmpty()) throw BizException.of(code, "密码不能为空");
        if (!isStrong(pwd)) throw BizException.of(code, "密码长度须为 8~64 位，且至少包含大写字母、小写字母、数字、特殊字符中的三类");
    }
}
