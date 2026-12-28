package com.smarterp.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("products")
public class Product {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private String sku;
    private String name;
    private String type;
    private Integer categoryId;
    private String unit;
    private String imageUrl;
    private String defaultSupplier;
    private BigDecimal defaultPurchasePrice;
    private BigDecimal lowStockThreshold;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
