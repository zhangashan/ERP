package com.smarterp.security;

import com.smarterp.common.BizException;
import com.smarterp.common.ErrorCode;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * 登录防暴力破解（HIGH-02）：按「用户名（小写）+ 客户端 IP」统计失败次数，
 * 15 分钟窗口内连续失败 5 次锁定 15 分钟；登录成功清零。
 */
@Component
public class LoginAttemptService {
    public static final int MAX_FAILURES = 5;
    public static final long WINDOW_MS = 15 * 60_000L;
    public static final long LOCK_MS = 15 * 60_000L;
    /** HIGH-02：账号维度（跨 IP）失败阈值。 */
    public static final int ACCOUNT_MAX_FAILURES = 10;

    private static final class Entry {
        int count;
        long firstFailAt;
        long lockedUntil;
    }

    private final Map<String, Entry> entries = new ConcurrentHashMap<>();
    private final Map<String, Entry> accountEntries = new ConcurrentHashMap<>();
    private LongSupplier clock = System::currentTimeMillis;

    public void setClock(LongSupplier clock) { this.clock = clock; }

    public static String accountKey(String username) {
        return username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
    }

    public static String key(String username, String ip) {
        String u = username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
        return u + "|" + (ip == null ? "unknown" : ip.trim());
    }

    /** 锁定期间直接拒绝。 */
    public void checkLocked(String key) {
        checkLocked(entries, key);
        int sep = key.indexOf('|');
        checkLocked(accountEntries, sep < 0 ? key : key.substring(0, sep));
    }

    private void checkLocked(Map<String, Entry> map, String key) {
        long now = clock.getAsLong();
        Entry e = map.get(key);
        if (e == null) return;
        synchronized (e) {
            if (e.lockedUntil > now) {
                long mins = Math.max(1, (e.lockedUntil - now + 59_999) / 60_000);
                throw BizException.of(ErrorCode.BAD_CREDENTIALS, "登录失败次数过多，账号已临时锁定，请 " + mins + " 分钟后再试");
            }
            if (e.lockedUntil > 0 || now - e.firstFailAt > WINDOW_MS) map.remove(key, e);
        }
    }

    /** 记录一次失败，返回是否因此触发锁定。 */
    public boolean recordFailure(String key) {
        boolean ipLocked = recordFailure(entries, key, MAX_FAILURES);
        int sep = key.indexOf('|');
        boolean acctLocked = recordFailure(accountEntries, sep < 0 ? key : key.substring(0, sep), ACCOUNT_MAX_FAILURES);
        return ipLocked || acctLocked;
    }

    private boolean recordFailure(Map<String, Entry> map, String key, int max) {
        long now = clock.getAsLong();
        Entry e = map.computeIfAbsent(key, k -> new Entry());
        synchronized (e) {
            if (e.lockedUntil > now) return true;
            if (e.count == 0 || e.lockedUntil > 0 || now - e.firstFailAt > WINDOW_MS) {
                e.count = 0;
                e.firstFailAt = now;
                e.lockedUntil = 0;
            }
            e.count++;
            if (e.count >= max) {
                e.lockedUntil = now + LOCK_MS;
                return true;
            }
        }
        if (entries.size() > 100_000) cleanup(now);
        return false;
    }

    public void recordSuccess(String key) {
        entries.remove(key);
        int sep = key.indexOf('|');
        accountEntries.remove(sep < 0 ? key : key.substring(0, sep));
    }

    public boolean isLocked(String key) {
        if (locked(entries, key)) return true;
        int sep = key.indexOf('|');
        return locked(accountEntries, sep < 0 ? key : key.substring(0, sep));
    }

    private boolean locked(Map<String, Entry> map, String key) {
        Entry e = map.get(key);
        if (e == null) return false;
        synchronized (e) { return e.lockedUntil > clock.getAsLong(); }
    }

    private void cleanup(long now) {
        clean(accountEntries, now);
        clean(entries, now);
    }

    private void clean(Map<String, Entry> target, long now) {
        target.entrySet().removeIf(en -> {
            Entry e = en.getValue();
            synchronized (e) {
                return e.lockedUntil <= now && now - e.firstFailAt > WINDOW_MS;
            }
        });
    }
}
