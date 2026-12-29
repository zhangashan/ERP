package com.smarterp.enhancement.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * ERP 实用性增强模块请求 DTO 定义。
 */
public final class EnhancementDtos {
    private EnhancementDtos() {}

    // 1. 销售报价单
    public record QuoteItemReq(
            @NotNull(message = "商品不能为空") Integer productId,
            @NotNull(message = "数量不能为空") @DecimalMin(value = "0", inclusive = false, message = "数量必须大于0") BigDecimal quantity,
            @NotNull(message = "报价单价不能为空") @DecimalMin(value = "0", message = "报价单价不能为负") BigDecimal unitPrice,
            @DecimalMin(value = "0", message = "成本单价不能为负") BigDecimal costPrice
    ) {}

    public record SalesQuoteReq(
            Integer customerId,
            @Size(max = 128, message = "客户名称长度不能超过128") String customerName,
            @NotNull(message = "默认出库仓库不能为空") Integer warehouseId,
            @NotNull(message = "有效期不能为空") LocalDate validUntil,
            @Size(max = 500, message = "备注长度不能超过500") String remark,
            @NotEmpty(message = "报价明细不能为空") List<@Valid QuoteItemReq> items
    ) {}

    public record QuoteStatusReq(
            @NotBlank(message = "目标状态不能为空") String status
    ) {}

    // 2. 采购申请与库存预警补货
    public record PurchaseRequestItemReq(
            @NotNull(message = "商品不能为空") Integer productId,
            BigDecimal currentStock,
            BigDecimal safetyStock,
            BigDecimal suggestedQty,
            @NotNull(message = "申请数量不能为空") @DecimalMin(value = "0", inclusive = false, message = "申请数量必须大于0") BigDecimal requestQty,
            @DecimalMin(value = "0", message = "预估单价不能为负") BigDecimal estimatedPrice
    ) {}

    public record PurchaseRequestReq(
            @NotNull(message = "目标仓库不能为空") Integer warehouseId,
            Integer supplierId,
            @Size(max = 128) String supplierName,
            String sourceType,
            String urgency,
            @Size(max = 500) String remark,
            @NotEmpty(message = "补货明细不能为空") List<@Valid PurchaseRequestItemReq> items
    ) {}

    public record DirectPoFromAlertReq(
            @NotNull(message = "目标仓库不能为空") Integer warehouseId,
            Integer supplierId,
            @Size(max = 128) String supplierName,
            @Size(max = 500) String remark,
            @NotEmpty(message = "补货明细不能为空") List<@Valid PurchaseRequestItemReq> items
    ) {}

    // 3. 通用单据审批中心
    public record ApprovalSubmitReq(
            @NotBlank(message = "单据类型不能为空") String bizType,
            Integer bizId,
            @NotBlank(message = "单据编号不能为空") @Size(max = 64) String bizNo,
            @NotBlank(message = "审批标题不能为空") @Size(max = 160) String title,
            @DecimalMin(value = "0", message = "金额不能为负") BigDecimal amount,
            @Size(max = 500) String applyReason
    ) {}

    public record ApprovalReviewReq(
            @Size(max = 500, message = "审批意见不能超过500字") String comment
    ) {}

    // 4. 发票台账
    public record InvoiceReq(
            @NotBlank(message = "发票号码不能为空") @Size(max = 64) String invoiceNo,
            @NotBlank(message = "发票类型不能为空") String invoiceType,
            Integer billId,
            @Size(max = 64) String billNo,
            @NotBlank(message = "往来单位不能为空") @Size(max = 128) String counterpartyName,
            @Size(max = 64) String taxNo,
            @NotNull(message = "开票金额不能为空") @DecimalMin(value = "0", inclusive = false, message = "开票金额必须大于0") BigDecimal totalAmount,
            @NotNull(message = "税率不能为空") @DecimalMin(value = "0") @DecimalMax(value = "100") BigDecimal taxRate,
            @NotNull(message = "开票日期不能为空") LocalDate issueDate,
            String status,
            @Size(max = 500) String remark
    ) {}
}
