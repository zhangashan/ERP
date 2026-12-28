package com.smarterp.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("product_boms")
public class ProductBom {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private Integer finishedProductId;
    private Integer partProductId;
    private BigDecimal quantity;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
