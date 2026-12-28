package com.smarterp.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("sales_orders")
public class SalesOrder {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private String orderNo;
    private Integer warehouseId;
    private Integer customerId;
    private String customerName;
    private BigDecimal totalAmount;
    private String status;
    private String remark;
    private String carrier;
    private String trackingNo;
    private Integer createdBy;
    private LocalDateTime paidAt;
    private LocalDateTime shippedAt;
    private LocalDateTime cancelledAt;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
