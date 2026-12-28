package com.smarterp.ai;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarterp.common.*;
import com.smarterp.security.CurrentUser;
import com.smarterp.service.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
@RequiredArgsConstructor
public class AiTools {
    private final InventoryService inventory;
    private final ProductService products;
    private final PurchaseService purchases;
    private final SalesService sales;
    private final AssemblyService assembly;
    private final ReturnService returns;
    private final AuthService auth;
    private final DashboardService dashboard;
    private final Db db;
    private final ObjectMapper om;

    private static Map<String, Object> s(String d) { return M.of("type", "string", "description", d); }
    private static Map<String, Object> n(String d) { return M.of("type", "number", "description", d); }
    private static Map<String, Object> o(Object... kv) { return M.of("type", "object", "properties", M.of(kv)); }
    private static Map<String, Object> a(Map<String, Object> item, String d) { return M.of("type", "array", "description", d, "items", item); }
    private static LlmClient.Tool t(String name, String d, Map<String, Object> p) { return new LlmClient.Tool(name, d, p); }

    public static final Map<String, String> WRITE_TOOLS = Map.of("propose_purchase", "CREATE_PURCHASE", "propose_assembly", "EXECUTE_ASSEMBLY",
            "propose_products", "CREATE_PRODUCT", "propose_sales", "CREATE_SALES", "propose_return", "CREATE_RETURN", "propose_pmp_task", "CREATE_PMP_TASK");

    public List<LlmClient.Tool> definitions() {
        Map<String, Object> line = o("productId", n("商品ID"), "sku", s("SKU"), "productName", s("商品名称"), "quantity", n("数量"), "unitPrice", n("单价"));
        return List.of(
                t("list_warehouses", "列出当前用户可访问的仓库", o()),
                t("query_inventory", "查询实时库存", o("keyword", s("商品名称或SKU"), "warehouseId", n("仓库ID"))),
                t("query_products", "查询商品档案", o("keyword", s("名称或SKU"), "type", s("PART 或 FINISHED"))),
                t("query_bom", "查询成品 BOM", o("productId", n("成品ID"), "keyword", s("成品名称或SKU"))),
                t("query_orders", "查询业务单据", o("orderType", s("PURCHASE|SALES|ASSEMBLY|RETURN"), "keyword", s("单号/供应商/客户/商品"), "status", s("状态"))),
                t("query_eligible_returns", "查询可退货的已发货销售单及明细", o("keyword", s("销售单号或客户"))),
                t("query_dashboard", "查询经营看板汇总", o()),
                t("propose_purchase", "生成创建采购单的待确认卡片（不会直接执行）", o("warehouseId", n("仓库ID"), "warehouseName", s("仓库名称"), "supplier", s("供应商"), "remark", s("备注"), "items", a(line, "明细"))),
                t("propose_assembly", "生成执行组装的待确认卡片（不会直接执行）", o("warehouseId", n("仓库ID"), "warehouseName", s("仓库名称"), "finishedProductId", n("成品ID"), "finishedSku", s("成品SKU"), "finishedName", s("成品名称"), "quantity", n("数量"), "remark", s("备注"))),
                t("propose_products", "生成新增商品的待确认卡片，可批量，每个商品一张卡片（不会直接执行）", o("products", a(o("sku", s("SKU"), "name", s("名称"), "type", s("PART|FINISHED"), "unit", s("单位"),
                        "defaultSupplier", s("常用供应商"), "defaultPurchasePrice", n("默认采购价"),
                        "bomItems", a(o("partProductId", n("零件ID"), "sku", s("零件SKU"), "name", s("零件名称"), "quantity", n("单台用量")), "BOM")), "商品列表"))),
                t("propose_sales", "生成创建销售单的待确认卡片（不会直接执行）", o("warehouseId", n("仓库ID"), "warehouseName", s("仓库名称"), "customerName", s("客户"), "remark", s("备注"), "items", a(line, "明细"))),
                t("propose_return", "生成创建退货单的待确认卡片（不会直接执行）", o("salesOrderId", n("原销售单ID"), "salesOrderNo", s("原销售单号"), "remark", s("备注"),
                        "items", a(o("salesOrderItemId", n("原明细ID"), "productId", n("商品ID"), "sku", s("SKU"), "productName", s("商品名称"), "quantity", n("数量")), "退货明细"))),
                t("propose_pmp_task", "生成创建 PMP 项目任务的待确认卡片（不会直接执行）", o("projectId", n("项目ID"), "projectName", s("项目名称"), "parentId", n("父任务ID"), "wbsCode", s("WBS编码"), "title", s("任务标题"), "taskType", s("PHASE|TASK|MILESTONE"), "priority", s("LOW|MEDIUM|HIGH|CRITICAL"), "assigneeId", n("负责人ID"), "plannedStart", s("计划开始yyyy-MM-dd"), "plannedEnd", s("计划结束yyyy-MM-dd"), "plannedHours", n("计划工时"), "plannedValuePv", n("计划价值PV")))
        );
    }

    public Map<String, Object> parse(String args) {
        try { return om.readValue(args == null || args.isBlank() ? "{}" : args, new TypeReference<LinkedHashMap<String, Object>>() {}); }
        catch (Exception e) { return new LinkedHashMap<>(); }
    }

    private static PageQuery pq() { PageQuery q = new PageQuery(); q.setPageSize(20); return q; }

    public Object read(String name, Map<String, Object> a) {
        String kw = CardEngine.str(a.get("keyword"));
        try {
            switch (name) {
                case "list_warehouses": return auth.accessibleWarehouses();
                case "query_inventory":
                    CurrentUser.requirePerm("inventory:list");
                    return inventory.list(CardEngine.intv(a.get("warehouseId")), kw, pq());
                case "query_products":
                    CurrentUser.requirePerm("product:list");
                    return products.list(kw, CardEngine.str(a.get("type")), pq());
                case "query_bom": {
                    if (!CurrentUser.get().has("product:bom")) CurrentUser.requirePerm("product:list");
                    Integer id = CardEngine.intv(a.get("productId"));
                    if (id == null && kw != null) {
                        Map<String, Object> p = db.one("SELECT id FROM products WHERE type = 'FINISHED' AND (sku LIKE ? OR name LIKE ?) ORDER BY id LIMIT 1", Db.Where.pattern(kw), Db.Where.pattern(kw));
                        if (p != null) id = Db.i(p.get("id"));
                    }
                    if (id == null) throw BizException.notFound("未找到成品");
                    return products.bom(id);
                }
                case "query_orders": {
                    String type = Optional.ofNullable(CardEngine.str(a.get("orderType"))).orElse("SALES").toUpperCase();
                    String st = CardEngine.str(a.get("status"));
                    switch (type) {
                        case "PURCHASE": CurrentUser.requirePerm("purchase:list");
                            return kw != null && kw.toUpperCase().startsWith("PO") ? purchases.list(kw, null, null, st, pq()) : purchases.list(null, kw, null, st, pq());
                        case "ASSEMBLY": CurrentUser.requirePerm("assemble:list");
                            return kw != null && kw.toUpperCase().startsWith("ASM") ? assembly.list(null, null, kw, null, null, pq()) : assembly.list(null, kw, null, null, null, pq());
                        case "RETURN": CurrentUser.requirePerm("return:list");
                            return kw != null && kw.toUpperCase().startsWith("SO") ? returns.list(null, kw, null, st, pq()) : returns.list(kw, null, null, st, pq());
                        default: CurrentUser.requirePerm("sales:list");
                            if (kw != null && kw.toUpperCase().startsWith("SO")) {
                                Map<String, Object> so = db.one("SELECT id FROM sales_orders WHERE order_no = ?", kw);
                                if (so != null) return sales.detail(Db.i(so.get("id")));
                            }
                            return sales.list(new SalesService.Filter(kw, null, null, st, null, null), pq());
                    }
                }
                case "query_eligible_returns":
                    CurrentUser.requirePerm("return:create");
                    return returns.eligibleSales(kw).stream().limit(10).toList();
                case "query_dashboard":
                    CurrentUser.requirePerm("dashboard:view");
                    return dashboard.summary();
                default: return M.of("error", "未知工具 " + name);
            }
        } catch (BizException e) {
            return M.of("error", e.getMessage(), "code", e.getErrorCode().getCode());
        }
    }
}
