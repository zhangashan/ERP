package com.smarterp;

import com.smarterp.ai.LlmClient;
import com.smarterp.common.Db;
import com.smarterp.common.PageQuery;
import com.smarterp.common.PageResult;
import com.smarterp.enhancement.dto.EnhancementDtos;
import com.smarterp.enhancement.entity.ErpInvoice;
import com.smarterp.enhancement.mapper.ErpInvoiceMapper;
import com.smarterp.enhancement.service.InvoiceAgingService;
import com.smarterp.security.LoginUser;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import com.smarterp.common.BizException;
import com.smarterp.common.FileMagicValidator;
import com.smarterp.config.UploadsGuardFilter;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PrePushSecurityFixesTest {

    @Test
    void magicValidatorAcceptsValidAndRejectsSpoofedFiles() {
        byte[] pdf = "%PDF-1.7\nhello".getBytes(StandardCharsets.UTF_8);
        byte[] png = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00};
        byte[] zip = new byte[]{0x50, 0x4B, 0x03, 0x04, 0x14, 0x00};
        byte[] txt = "invoice_no,amount\nINV001,100.00\n".getBytes(StandardCharsets.UTF_8);
        byte[] fakePdf = "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8);
        byte[] fakeTxt = new byte[]{0x7F, 'E', 'L', 'F', 0x00, 0x01, 0x02};

        assertDoesNotThrow(() -> FileMagicValidator.validate("pdf", pdf));
        assertDoesNotThrow(() -> FileMagicValidator.validate("png", png));
        assertDoesNotThrow(() -> FileMagicValidator.validate("docx", zip));
        assertDoesNotThrow(() -> FileMagicValidator.validate("csv", txt));

        assertThrows(BizException.class, () -> FileMagicValidator.validate("pdf", fakePdf));
        assertThrows(BizException.class, () -> FileMagicValidator.validate("png", pdf));
        assertThrows(BizException.class, () -> FileMagicValidator.validate("txt", fakeTxt));
    }

    @Test
    void uploadsGuardBlocksPrivatePmpAndCustomsSubpaths() throws Exception {
        UploadsGuardFilter filter = new UploadsGuardFilter();

        for (String blocked : new String[]{
                "/uploads/pmp/20261229_abc.png",
                "/uploads/logistics-customs/2026/12/a.png",
                "/uploads/private/pmp/a.png",
                "/uploads/private/customs/a.jpg",
                "/uploads/site/shell.html"
        }) {
            MockHttpServletRequest req = new MockHttpServletRequest("GET", blocked);
            MockHttpServletResponse resp = new MockHttpServletResponse();
            FilterChain chain = mock(FilterChain.class);
            filter.doFilter(req, resp, chain);
            assertEquals(404, resp.getStatus(), "Expected 404 for " + blocked);
            verify(chain, never()).doFilter(any(), any());
        }

        for (String allowed : new String[]{
                "/uploads/site/logo.png",
                "/uploads/product/20261229_item.webp"
        }) {
            MockHttpServletRequest req = new MockHttpServletRequest("GET", allowed);
            MockHttpServletResponse resp = new MockHttpServletResponse();
            FilterChain chain = mock(FilterChain.class);
            filter.doFilter(req, resp, chain);
            verify(chain, times(1)).doFilter(req, resp);
        }
    }

    @Test
    void llmClientBoundedReadRejectsOversizedPayload() throws Exception {
        byte[] ok = "hello world".getBytes(StandardCharsets.UTF_8);
        assertEquals("hello world", LlmClient.readBounded(new ByteArrayInputStream(ok), 64));

        byte[] huge = new byte[128];
        assertThrows(IOException.class, () -> LlmClient.readBounded(new ByteArrayInputStream(huge), 64));
    }

    private static void invoiceLogin(String role, Set<String> perms, Set<Integer> warehouses) {
        LoginUser u = new LoginUser(3, "tester", "测试用户", 2, role, role, false, perms, warehouses, "test", 0L);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(u, null, List.of()));
    }

    private static EnhancementDtos.InvoiceReq invoiceReq(String type, Integer billId) {
        return new EnhancementDtos.InvoiceReq("INV-TEST-001", type, billId, null, "测试往来单位", null,
                new BigDecimal("113.00"), new BigDecimal("13"), LocalDate.of(2026, 12, 29), "ISSUED", null);
    }

    private static void assertInvoiceError(int status, org.junit.jupiter.api.function.Executable action) {
        BizException e = assertThrows(BizException.class, action);
        assertEquals(status, e.getErrorCode().getHttpStatus());
    }

    @Test
    void invoiceListsAndSummariesRespectReceivablePayablePermissions() {
        ErpInvoiceMapper mapper = mock(ErpInvoiceMapper.class);
        Db db = mock(Db.class);
        InvoiceAgingService service = new InvoiceAgingService(mapper, db);
        List<String> queries = new ArrayList<>();
        doAnswer(inv -> {
            queries.add(inv.<Db.Where>getArgument(2).sql());
            return PageResult.of(List.<Map<String, Object>>of(), 0, inv.<PageQuery>getArgument(4));
        }).when(db).page(anyString(), anyString(), any(Db.Where.class), anyString(), any(PageQuery.class));
        doAnswer(inv -> {
            queries.add(inv.getArgument(0));
            return BigDecimal.ZERO;
        }).when(db).decimal(anyString(), any(Object[].class));
        try {
            invoiceLogin("sales", Set.of("finance:ar:list"), Set.of(1));
            assertInvoiceError(403, () -> service.listInvoices("INPUT", null, null, new PageQuery()));
            service.listInvoices(null, null, null, new PageQuery());
            assertEquals(3, queries.size());
            for (String sql : queries) {
                assertTrue(sql.contains("i.invoice_type = 'OUTPUT'"), sql);
                assertTrue(sql.contains("ib.bill_type = 'RECEIVABLE'"), sql);
                assertFalse(sql.contains("'PAYABLE'"), sql);
            }

            queries.clear();
            invoiceLogin("purchase", Set.of("finance:ap:list"), Set.of(1));
            assertInvoiceError(403, () -> service.listInvoices("OUTPUT", null, null, new PageQuery()));
            service.listInvoices(null, null, null, new PageQuery());
            assertEquals(3, queries.size());
            for (String sql : queries) {
                assertTrue(sql.contains("i.invoice_type = 'INPUT'"), sql);
                assertTrue(sql.contains("ib.bill_type = 'PAYABLE'"), sql);
                assertFalse(sql.contains("'RECEIVABLE'"), sql);
            }

            invoiceLogin("none", Set.of(), Set.of(1));
            assertInvoiceError(403, () -> service.listInvoices(null, null, null, new PageQuery()));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void invoiceWritesRequireMatchingPermissionsTypesAndWarehouses() {
        ErpInvoiceMapper mapper = mock(ErpInvoiceMapper.class);
        Db db = mock(Db.class);
        InvoiceAgingService service = new InvoiceAgingService(mapper, db);
        String sql = "SELECT b.id, b.bill_no, b.bill_type, " + com.smarterp.service.FinanceService.BILL_WAREHOUSE_EXPR
                + " AS warehouse_id FROM finance_bills b WHERE b.id = ?";
        when(db.one(sql, 1)).thenReturn(Map.of("id", 1, "billNo", "AP-1", "billType", "PAYABLE", "warehouseId", 1));
        when(db.one(sql, 2)).thenReturn(Map.of("id", 2, "billNo", "AR-2", "billType", "RECEIVABLE", "warehouseId", 1));
        when(db.one(sql, 3)).thenReturn(Map.of("id", 3, "billNo", "AR-3", "billType", "RECEIVABLE", "warehouseId", 2));
        when(db.one("SELECT id, bill_no FROM finance_bills WHERE id = ?", 2)).thenReturn(Map.of("id", 2, "billNo", "AR-2"));

        ErpInvoice payable = new ErpInvoice();
        payable.setId(10);
        payable.setInvoiceType("INPUT");
        payable.setBillId(1);
        payable.setStatus("ISSUED");
        ErpInvoice receivable = new ErpInvoice();
        receivable.setId(11);
        receivable.setInvoiceType("OUTPUT");
        receivable.setBillId(2);
        receivable.setStatus("ISSUED");
        when(mapper.selectById(Integer.valueOf(10))).thenReturn(payable);
        when(mapper.selectById(Integer.valueOf(11))).thenReturn(receivable);

        try {
            invoiceLogin("sales", Set.of("finance:ar:list"), Set.of(1));
            assertInvoiceError(403, () -> service.createInvoice(invoiceReq("INPUT", 1)));
            assertInvoiceError(403, () -> service.createInvoice(invoiceReq("INPUT", null)));
            assertInvoiceError(403, () -> service.createInvoice(invoiceReq("OUTPUT", 1)));
            assertInvoiceError(403, () -> service.createInvoice(invoiceReq("OUTPUT", 3)));
            assertInvoiceError(403, () -> service.updateInvoice(10, invoiceReq("OUTPUT", 2)));
            assertInvoiceError(403, () -> service.updateInvoice(11, invoiceReq("INPUT", null)));
            assertInvoiceError(403, () -> service.updateInvoice(11, invoiceReq("OUTPUT", 1)));
            assertInvoiceError(403, () -> service.voidInvoice(10));
            assertInvoiceError(403, () -> service.deleteInvoice(10));

            invoiceLogin("purchase", Set.of("finance:ap:list"), Set.of(1));
            assertInvoiceError(403, () -> service.createInvoice(invoiceReq("OUTPUT", 2)));

            invoiceLogin("admin", Set.of(), Set.of());
            assertInvoiceError(400, () -> service.createInvoice(invoiceReq("OUTPUT", 1)));
            assertInvoiceError(400, () -> service.updateInvoice(11, invoiceReq("INPUT", 2)));
            verify(mapper, never()).insert(any(ErpInvoice.class));
            verify(mapper, never()).updateById(any(ErpInvoice.class));
            verify(mapper, never()).deleteById(any(java.io.Serializable.class));

            invoiceLogin("sales", Set.of("finance:ar:list"), Set.of(1));
            ErpInvoice created = service.createInvoice(invoiceReq("OUTPUT", 2));
            assertEquals("AR-2", created.getBillNo());
            verify(mapper).insert(created);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
