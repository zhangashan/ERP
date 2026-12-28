package com.smarterp.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("return_order_items")
public class ReturnOrderItem {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private Integer returnOrderId;
    private Integer salesOrderItemId;
    private Integer productId;
    private BigDecimal quantity;
}
