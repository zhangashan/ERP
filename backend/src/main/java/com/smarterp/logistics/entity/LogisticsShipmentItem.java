package com.smarterp.logistics.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("logistics_shipment_items")
public class LogisticsShipmentItem {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private Integer shipmentId;
    private Integer salesOrderItemId;
    private Integer productId;
    private String sku;
    private String productName;
    private String productNameEn;
    private String hsCode;
    private BigDecimal quantity;
    private String unit;
    private BigDecimal unitPrice;
    private BigDecimal totalAmount;
    private String currency;
    private String cartonNo;
    private Integer packageCount;
    private BigDecimal unitWeightKg;
    private BigDecimal grossWeightKg;
    private BigDecimal netWeightKg;
    private BigDecimal volumeCbm;
    private String originCountry;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
