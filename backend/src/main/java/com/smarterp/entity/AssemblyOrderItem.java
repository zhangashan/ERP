package com.smarterp.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("assembly_order_items")
public class AssemblyOrderItem {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private Integer assemblyOrderId;
    private Integer partProductId;
    private BigDecimal unitQty;
    private BigDecimal consumedQty;
}
