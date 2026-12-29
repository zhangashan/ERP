package com.smarterp.enhancement.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;

@Data
@TableName("erp_sales_quote_items")
public class ErpSalesQuoteItem {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private Integer quoteId;
    private Integer productId;
    private BigDecimal quantity;
    private BigDecimal unitPrice;
    private BigDecimal costPrice;
    private BigDecimal subtotal;
    private BigDecimal costSubtotal;
    private BigDecimal grossProfit;
}
