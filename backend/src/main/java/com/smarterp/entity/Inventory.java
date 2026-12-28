package com.smarterp.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("inventories")
public class Inventory {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private Integer warehouseId;
    private Integer productId;
    private BigDecimal totalStock;
    private BigDecimal lockedStock;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
