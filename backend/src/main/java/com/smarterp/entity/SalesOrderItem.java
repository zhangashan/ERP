package com.smarterp.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("sales_order_items")
public class SalesOrderItem {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private Integer salesOrderId;
    private Integer productId;
    private BigDecimal quantity;
    private BigDecimal unitPrice;
    private BigDecimal subtotal;
}
