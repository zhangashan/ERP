package com.smarterp.logistics.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("logistics_shipments")
public class LogisticsShipment {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private String shipmentNo;
    private Integer salesOrderId;
    private String salesOrderNo;
    private Integer warehouseId;
    private Integer customerId;
    private String customerName;
    private String shipmentType;
    private String transportMode;
    private String incoterm;
    private String originPort;
    private String destinationPort;
    private String destinationCountry;
    private String carrierName;
    private String trackingNo;
    private String containerNo;
    private String vesselFlightNo;
    private String consigneeName;
    private String consigneePhone;
    private String consigneeAddress;
    private Integer totalPackages;
    private BigDecimal grossWeightKg;
    private BigDecimal netWeightKg;
    private BigDecimal volumeCbm;
    private BigDecimal freightCost;
    private BigDecimal insuranceCost;
    private String currency;
    private String status;
    private String inventoryDeductionSource;
    private LocalDateTime inventorySyncedAt;
    private LocalDateTime etd;
    private LocalDateTime atd;
    private LocalDateTime eta;
    private LocalDateTime ata;
    private String remark;
    private Integer createdBy;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
