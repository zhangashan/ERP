package com.smarterp.enhancement.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("erp_purchase_requests")
public class ErpPurchaseRequest {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private String requestNo;
    private Integer warehouseId;
    private Integer supplierId;
    private String supplierName;
    private String sourceType;
    private String urgency;
    private BigDecimal totalAmount;
    private String status;
    private Integer convertedPoId;
    private String convertedPoNo;
    private String remark;
    private Integer createdBy;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
