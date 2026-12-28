package com.smarterp.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("inventory_logs")
public class InventoryLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Integer warehouseId;
    private Integer productId;
    private BigDecimal changeQty;
    private BigDecimal beforeStock;
    private BigDecimal afterStock;
    private String bizType;
    private String refOrderNo;
    private String remark;
    private Integer operatorId;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
