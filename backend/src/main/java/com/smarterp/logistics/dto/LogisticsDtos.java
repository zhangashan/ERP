package com.smarterp.logistics.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 物流与报关模块请求与响应 DTO 定义。
 */
public final class LogisticsDtos {
    private LogisticsDtos() {}

    public record ShipmentItemReq(
            Integer salesOrderItemId,
            Integer productId,
            @Size(max = 64) String sku,
            @NotBlank(message = "商品名称不能为空") @Size(max = 150) String productName,
            @Size(max = 150) String productNameEn,
            @Size(max = 32) String hsCode,
            @NotNull(message = "数量不能为空") @DecimalMin(value = "0.001", message = "数量必须大于 0") BigDecimal quantity,
            @Size(max = 20) String unit,
            @DecimalMin(value = "0", message = "单价不能为负") BigDecimal unitPrice,
            @Size(max = 10) String currency,
            @Size(max = 40) String cartonNo,
            @Min(value = 0, message = "件数不能为负") Integer packageCount,
            @DecimalMin(value = "0", message = "单箱重量不能为负") BigDecimal unitWeightKg,
            @DecimalMin(value = "0", message = "毛重不能为负") BigDecimal grossWeightKg,
            @DecimalMin(value = "0", message = "净重不能为负") BigDecimal netWeightKg,
            @DecimalMin(value = "0", message = "体积不能为负") BigDecimal volumeCbm,
            @Size(max = 64) String originCountry
    ) {}

    public record ShipmentReq(
            Integer salesOrderId,
            @NotNull(message = "发货仓库不能为空") Integer warehouseId,
            Integer customerId,
            @Size(max = 100) String customerName,
            @Size(max = 20) String shipmentType,
            @Size(max = 20) String transportMode,
            @Size(max = 10) String incoterm,
            @Size(max = 100) String originPort,
            @Size(max = 100) String destinationPort,
            @Size(max = 80) String destinationCountry,
            @Size(max = 100) String carrierName,
            @Size(max = 100) String trackingNo,
            @Size(max = 60) String containerNo,
            @Size(max = 80) String vesselFlightNo,
            @Size(max = 100) String consigneeName,
            @Size(max = 50) String consigneePhone,
            @Size(max = 300) String consigneeAddress,
            Integer totalPackages,
            BigDecimal grossWeightKg,
            BigDecimal netWeightKg,
            BigDecimal volumeCbm,
            BigDecimal freightCost,
            BigDecimal insuranceCost,
            @Size(max = 10) String currency,
            LocalDateTime etd,
            LocalDateTime eta,
            @Size(max = 500) String remark,
            Boolean autoShipSalesOrder,
            @Valid List<ShipmentItemReq> items
    ) {}

    public record ShipmentFromSalesReq(
            @NotNull(message = "销售单ID不能为空") Integer salesOrderId,
            @Size(max = 20) String shipmentType,
            @Size(max = 20) String transportMode,
            @Size(max = 10) String incoterm,
            @Size(max = 100) String originPort,
            @Size(max = 100) String destinationPort,
            @Size(max = 80) String destinationCountry,
            @Size(max = 100) String carrierName,
            @Size(max = 100) String trackingNo,
            @Size(max = 60) String containerNo,
            @Size(max = 80) String vesselFlightNo,
            @Size(max = 100) String consigneeName,
            @Size(max = 50) String consigneePhone,
            @Size(max = 300) String consigneeAddress,
            @Size(max = 10) String currency,
            BigDecimal freightCost,
            BigDecimal insuranceCost,
            LocalDateTime etd,
            LocalDateTime eta,
            @Size(max = 500) String remark,
            Boolean autoShipSalesOrder
    ) {}

    public record ShipmentStatusReq(
            @NotBlank(message = "目标状态不能为空") String status,
            @Size(max = 120) String location,
            @Size(max = 500) String remark
    ) {}

    public record TrackingEventReq(
            LocalDateTime eventTime,
            @Size(max = 120) String location,
            @NotBlank(message = "状态码不能为空") @Size(max = 32) String statusCode,
            @NotBlank(message = "轨迹描述不能为空") @Size(max = 500) String description,
            Boolean syncShipmentStatus
    ) {}

    public record CustomsItemReq(
            Integer productId,
            @Size(max = 64) String sku,
            @NotBlank(message = "商品名称不能为空") @Size(max = 150) String productName,
            @NotBlank(message = "HS编码不能为空") @Size(max = 32) String hsCode,
            @Size(max = 500) String declarationElements,
            @NotNull(message = "数量不能为空") @DecimalMin(value = "0.001", message = "数量必须大于 0") BigDecimal quantity,
            @Size(max = 20) String unit,
            @NotNull(message = "单价不能为空") @DecimalMin(value = "0", message = "单价不能为负") BigDecimal unitPrice,
            @Size(max = 10) String currency,
            @DecimalMin(value = "0", message = "关税税率不能为负") @DecimalMax(value = "5", message = "关税税率超出合理范围") BigDecimal dutyRate,
            @Size(max = 64) String originCountry
    ) {}

    public record CustomsReq(
            @NotNull(message = "关联发货单不能为空") Integer shipmentId,
            @Size(max = 20) String declarationType,
            @Size(max = 50) String tradeMode,
            @Size(max = 100) String customsPort,
            @Size(max = 100) String brokerName,
            @Size(max = 10) String incoterm,
            @Size(max = 64) String originCountry,
            @Size(max = 64) String destinationCountry,
            @Size(max = 10) String currency,
            @DecimalMin(value = "0", message = "增值税额不能为负") BigDecimal vatAmount,
            @Size(max = 500) String remark,
            @Valid List<CustomsItemReq> items
    ) {}

    public record CustomsFromShipmentReq(
            @NotNull(message = "关联发货单不能为空") Integer shipmentId,
            @Size(max = 20) String declarationType,
            @Size(max = 50) String tradeMode,
            @Size(max = 100) String customsPort,
            @Size(max = 100) String brokerName,
            @Size(max = 500) String remark
    ) {}

    public record CustomsStatusReq(
            @NotBlank(message = "目标清关状态不能为空") String status,
            @Size(max = 500) String statusRemark,
            @Size(max = 120) String location
    ) {}

    public record IncotermOption(
            String code,
            String zhName,
            String enName,
            String transportMode,
            String riskTransfer,
            String costResponsibility
    ) {}
}
