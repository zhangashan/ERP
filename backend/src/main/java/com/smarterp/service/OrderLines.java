package com.smarterp.service;

import com.smarterp.common.*;
import com.smarterp.dto.Dtos.OrderItemReq;
import com.smarterp.entity.Product;
import com.smarterp.mapper.ProductMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.*;

@Component
@RequiredArgsConstructor
public class OrderLines {
    private final ProductMapper productMapper;

    public record Line(Product product, BigDecimal quantity, BigDecimal unitPrice, BigDecimal subtotal) {}

    public List<Line> build(List<OrderItemReq> items) {
        if (items == null || items.isEmpty()) throw BizException.bad("明细至少需要 1 行");
        if (items.size() > 500) throw BizException.bad("明细行数过多");
        List<Line> out = new ArrayList<>();
        for (OrderItemReq it : items) {
            V.req(it, "明细");
            Product p = productMapper.selectById(V.req(it.productId(), "商品"));
            if (p == null) throw BizException.notFound("商品不存在：" + it.productId());
            BigDecimal q = V.qty(it.quantity(), "数量");
            BigDecimal price = V.money(it.unitPrice(), "单价");
            out.add(new Line(p, q, price, V.subtotal(q, price)));
        }
        return out;
    }

    public static BigDecimal total(List<Line> lines) {
        BigDecimal t = lines.stream().map(Line::subtotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (t.compareTo(new BigDecimal("999999999999.99")) > 0) throw BizException.bad("总金额超出允许范围");
        return V.m2(t);
    }

    public static Map<Integer, BigDecimal> sumByProduct(List<Map<String, Object>> rows) {
        Map<Integer, BigDecimal> m = new TreeMap<>();
        for (Map<String, Object> r : rows) m.merge(Db.i(r.get("productId")), Db.d(r.get("quantity")), BigDecimal::add);
        return m;
    }
}
