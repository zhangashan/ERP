package com.smarterp.logistics.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("customs_declaration_items")
public class CustomsDeclarationItem {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private Integer declarationId;
    private Integer productId;
    private String sku;
    private String productName;
    private String hsCode;
    private String declarationElements;
    private BigDecimal quantity;
    private String unit;
    private BigDecimal unitPrice;
    private BigDecimal declaredValue;
    private String currency;
    private BigDecimal dutyRate;
    private BigDecimal dutyAmount;
    private String originCountry;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
