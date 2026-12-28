package com.smarterp;

import com.smarterp.security.CryptoService;
import com.smarterp.security.TotpService;
import com.smarterp.service.AssemblyService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class CoreLogicTest {
    @Test
    void assemblyQtyRoundsUpToThreeDecimals() {
        assertEquals(new BigDecimal("0.167"), AssemblyService.requiredQty(new BigDecimal("0.333"), new BigDecimal("0.500")));
        assertEquals(new BigDecimal("10.000"), AssemblyService.requiredQty(new BigDecimal("1.000"), new BigDecimal("10.000")));
    }

    @Test
    void aesGcmRoundTrip() {
        CryptoService c = new CryptoService("0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef");
        String a = c.encrypt("sk-abcdef123456"), b = c.encrypt("sk-abcdef123456");
        assertNotEquals(a, b);
        assertEquals("sk-abcdef123456", c.decrypt(a));
        assertEquals("sk-****3456", CryptoService.mask("sk-abcdef123456"));
    }

    @Test
    void totpMatchesRfc6238Vector() {
        byte[] key = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);
        assertEquals("287082", TotpService.generate(key, 59 / 30));
        assertArrayEquals(key, TotpService.decode(TotpService.encode(key)));
    }
}
