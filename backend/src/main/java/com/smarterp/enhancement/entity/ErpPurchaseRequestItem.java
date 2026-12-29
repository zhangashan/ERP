package com.smarterp.enhancement.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;

@Data
@TableName("erp_purchase_request_items")
public class ErpPurchaseRequestItem {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private Integer requestId;
    private Integer productId;
    private BigDecimal currentStock;
    private BigDecimal safetyStock;
    private BigDecimal suggestedQty;
    private BigDecimal requestQty;
    private BigDecimal estimatedPrice;
    private BigDecimal subtotal;
}
