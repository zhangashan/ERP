package com.smarterp.enhancement.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("erp_sales_quotes")
public class ErpSalesQuote {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private String quoteNo;
    private Integer customerId;
    private String customerName;
    private Integer warehouseId;
    private LocalDate validUntil;
    private BigDecimal totalAmount;
    private BigDecimal totalCost;
    private BigDecimal grossProfit;
    private BigDecimal grossMarginPct;
    private String status;
    private Integer convertedOrderId;
    private String convertedOrderNo;
    private String remark;
    private Integer createdBy;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
