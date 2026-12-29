package com.smarterp.enhancement.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("erp_invoices")
public class ErpInvoice {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private String invoiceNo;
    private String invoiceType;
    private Integer billId;
    private String billNo;
    private String counterpartyName;
    private String taxNo;
    private BigDecimal amountExclTax;
    private BigDecimal taxRate;
    private BigDecimal taxAmount;
    private BigDecimal totalAmount;
    private LocalDate issueDate;
    private String status;
    private String remark;
    private Integer createdBy;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
