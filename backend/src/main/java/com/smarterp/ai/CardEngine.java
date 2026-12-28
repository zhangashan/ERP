package com.smarterp.ai;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarterp.common.*;
import com.smarterp.dto.Dtos.*;
import com.smarterp.entity.AiActionCard;
import com.smarterp.mapper.AiActionCardMapper;
import com.smarterp.security.CurrentUser;
import com.smarterp.security.LoginUser;
import com.smarterp.service.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.*;

@Slf4j
@Service
public class CardEngine {
    public static final Map<String, String> TITLES = Map.of("CREATE_PURCHASE", "创建采购单", "EXECUTE_ASSEMBLY", "执行组装",
            "CREATE_PRODUCT", "新增商品", "CREATE_SALES", "创建销售单", "CREATE_RETURN", "创建退货单", "CREATE_PMP_TASK", "创建项目任务");
    private static final Map<String, String> PERMS = Map.of("CREATE_PURCHASE", "purchase:create", "EXECUTE_ASSEMBLY", "assemble:create",
            "CREATE_PRODUCT", "product:add", "CREATE_SALES", "sales:create", "CREATE_RETURN", "return:create", "CREATE_PMP_TASK", "pmp:task:add");

    private final AiActionCardMapper mapper;
    private final Db db;
    private final ObjectMapper om;
    private final TransactionTemplate tx;
    private final PurchaseService purchases;
    private final AssemblyService assembly;
    private final ProductService products;
    private final SalesService sales;
    private final ReturnService returns;
    /** HIGH-05：PMP 项目访问隔离（只调用公开类 PmpAccessGuard）。 */
    private com.smarterp.pmp.service.PmpAccessGuard pmpAccessGuard;

    public CardEngine(AiActionCardMapper mapper, Db db, ObjectMapper om, PlatformTransactionManager tm, PurchaseService purchases,
                      AssemblyService assembly, ProductService products, SalesService sales, ReturnService returns) {
        this.mapper = mapper; this.db = db; this.om = om; this.tx = new TransactionTemplate(tm);
        this.purchases = purchases; this.assembly = assembly; this.products = products; this.sales = sales; this.returns = returns;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setPmpAccessGuard(com.smarterp.pmp.service.PmpAccessGuard guard) { this.pmpAccessGuard = guard; }

    /** 测试或手工装配用。 */
    public CardEngine withPmpAccessGuard(com.smarterp.pmp.service.PmpAccessGuard guard) { this.pmpAccessGuard = guard; return this; }

    /** HIGH-05：非管理员仅可匹配其可访问项目；guard 未注入时故障关闭（非管理员一律不可见）。 */
    private Map<String, Object> findAccessibleProject(Integer projectId, String projectName) {
        LoginUser me = CurrentUser.get();
        Set<Integer> allowed = null;
        if (!me.isAdmin()) {
            if (pmpAccessGuard == null) return null;
            allowed = pmpAccessGuard.accessibleProjectIds(me);
            if (allowed == null) allowed = Set.of();
            if (allowed.isEmpty()) return null;
        }
        String scope = allowed == null ? "" : " AND id IN (" + Db.in(allowed) + ")";
        if (projectId != null) {
            List<Object> args = new ArrayList<>();
            args.add(projectId);
            if (allowed != null) args.addAll(allowed);
            Map<String, Object> prj = db.one("SELECT id, code, name FROM pmp_projects WHERE id = ?" + scope, args.toArray());
            if (prj != null) return prj;
        }
        if (projectName != null) {
            List<Object> args = new ArrayList<>();
            args.add(Db.Where.pattern(projectName));
            args.add(projectName);
            if (allowed != null) args.addAll(allowed);
            // 编码精确匹配优先，其次名称模糊匹配
            return db.one("SELECT id, code, name FROM pmp_projects WHERE (name LIKE ? OR code = ?)" + scope + " ORDER BY (code = ?) DESC, id ASC LIMIT 1",
                    concat(args, projectName));
        }
        return null;
    }

    private static Object[] concat(List<Object> args, Object last) {
        List<Object> a = new ArrayList<>(args);
        a.add(last);
        return a.toArray();
    }

    /** HIGH-05：执行前校验目标项目写权限，防止借 AI 卡片绕过 PMP 项目隔离。 */
    private void requirePmpProjectWrite(Integer projectId) {
        if (projectId == null) return;
        LoginUser me = CurrentUser.get();
        if (pmpAccessGuard == null) {
            if (!me.isAdmin()) throw BizException.of(ErrorCode.FORBIDDEN, "无权在该项目下执行写操作");
            return;
        }
        pmpAccessGuard.requireProjectWriteAccess(projectId);
    }

    // ---------- JSON helpers ----------
    public String json(Object o) {
        try { return om.writeValueAsString(o); } catch (Exception e) { throw new IllegalStateException(e); }
    }
    private Map<String, Object> obj(String s) {
        try { return s == null ? new LinkedHashMap<>() : om.readValue(s, new TypeReference<LinkedHashMap<String, Object>>() {}); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }
    private List<Object> arr(String s) {
        try { return s == null ? new ArrayList<>() : om.readValue(s, new TypeReference<ArrayList<Object>>() {}); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }
    static Integer intv(Object o) {
        if (o == null) return null;
        try {
            BigDecimal b = new BigDecimal(o.toString().trim());
            return b.intValueExact();
        } catch (RuntimeException e) { return null; }
    }
    static BigDecimal dec(Object o) {
        if (o == null || o.toString().isBlank()) return null;
        try { return new BigDecimal(o.toString().trim()); } catch (NumberFormatException e) { return null; }
    }
    static String str(Object o) { return o == null || o.toString().isBlank() ? null : o.toString().trim(); }
    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> rows(Object o) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (o instanceof List<?> l) for (Object x : l) if (x instanceof Map<?, ?> m) out.add(new LinkedHashMap<>((Map<String, Object>) m));
        return out;
    }
    private static boolean posQty(BigDecimal q) { return q != null && q.signum() > 0 && q.stripTrailingZeros().scale() <= 3; }
    private static boolean okPrice(BigDecimal p) { return p != null && p.signum() >= 0 && p.stripTrailingZeros().scale() <= 2; }

    // ---------- lookup ----------
    private Map<String, Object> findProduct(Object id, String... hints) {
        Integer i = intv(id);
        if (i != null) return db.one("SELECT id, sku, name, type, unit, default_supplier, default_purchase_price FROM products WHERE id = ?", i);
        for (String h : hints) {
            if (h == null) continue;
            Map<String, Object> p = db.one("SELECT id, sku, name, type, unit, default_supplier, default_purchase_price FROM products WHERE sku = ? OR name = ? LIMIT 1", h, h);
            if (p != null) return p;
            List<Map<String, Object>> l = db.list("SELECT id, sku, name, type, unit, default_supplier, default_purchase_price FROM products WHERE name LIKE ? OR sku LIKE ? LIMIT 2", Db.Where.pattern(h), Db.Where.pattern(h));
            if (l.size() == 1) return l.get(0);
        }
        return null;
    }

    private Map<String, Object> findWarehouse(Object id, String name) {
        Integer i = intv(id);
        if (i != null) return db.one("SELECT id, name FROM warehouses WHERE id = ?", i);
        LoginUser u = CurrentUser.get();
        Db.Where w = CurrentUser.scope(new Db.Where(), "id", null);
        if (name != null) {
            List<Map<String, Object>> l = db.all("SELECT id, name", "FROM warehouses", w.like("name", name), " ORDER BY id LIMIT 5");
            for (Map<String, Object> r : l) if (name.equals(r.get("name"))) return r;
            return l.size() == 1 ? l.get(0) : null;
        }
        if (!u.isAdmin() && u.warehouseIds().size() == 1) return db.one("SELECT id, name FROM warehouses WHERE id = ?", u.warehouseIds().iterator().next());
        return null;
    }

    private static Map<String, Object> miss(String field, String label, String type, String hint) {
        return M.of("field", field, "label", label, "inputType", type, "required", true, "hint", hint);
    }

    record Normalized(Map<String, Object> payload, List<Map<String, Object>> missing, String summary) {}

    private void warehouse(Map<String, Object> in, Map<String, Object> out, List<Map<String, Object>> missing) {
        Map<String, Object> w = findWarehouse(in.get("warehouseId"), str(in.get("warehouseName")));
        if (w != null && !CurrentUser.get().canAccess(Db.i(w.get("id"))) && intv(in.get("warehouseId")) == null) w = null;
        out.put("warehouseId", w == null ? null : Db.i(w.get("id")));
        out.put("warehouseName", w == null ? str(in.get("warehouseName")) : w.get("name"));
        if (w == null) missing.add(miss("warehouseId", "选择仓库", "warehouse_select", "未找到匹配仓库，请选择仓库"));
    }

    Normalized normalize(String type, Map<String, Object> in) {
        Map<String, Object> p = new LinkedHashMap<>();
        List<Map<String, Object>> m = new ArrayList<>();
        String remark = V.cut(str(in.get("remark")), "EXECUTE_ASSEMBLY".equals(type) ? 255 : 500);
        String summary;
        switch (type) {
            case "CREATE_PURCHASE", "CREATE_SALES" -> {
                boolean buy = "CREATE_PURCHASE".equals(type);
                warehouse(in, p, m);
                String partyKey = buy ? "supplier" : "customerName";
                List<Map<String, Object>> items = new ArrayList<>();
                List<Map<String, Object>> src = rows(in.get("items"));
                if (src.isEmpty()) src = List.of(new LinkedHashMap<>());
                String party = str(in.get(partyKey));
                List<String> desc = new ArrayList<>();
                for (int i = 0; i < Math.min(src.size(), 100); i++) {
                    Map<String, Object> s = src.get(i);
                    Map<String, Object> prod = findProduct(s.get("productId"), str(s.get("sku")), str(s.get("productName")));
                    BigDecimal q = dec(s.get("quantity"));
                    BigDecimal price = dec(s.get("unitPrice"));
                    if (buy && prod != null) {
                        if (price == null && prod.get("defaultPurchasePrice") != null) price = Db.d(prod.get("defaultPurchasePrice"));
                        if (party == null) party = str(prod.get("defaultSupplier"));
                    }
                    Map<String, Object> it = M.of("productId", prod == null ? null : Db.i(prod.get("id")),
                            "sku", prod == null ? str(s.get("sku")) : prod.get("sku"),
                            "productName", prod == null ? str(s.get("productName")) : prod.get("name"),
                            "quantity", q, "unitPrice", price);
                    String pre = "items[" + i + "].";
                    if (prod == null) m.add(miss(pre + "productId", "商品 " + (i + 1), "product_select", "未找到匹配商品，请从现有商品中选择"));
                    if (!posQty(q)) m.add(miss(pre + "quantity", "数量 " + (i + 1), "number", "请填写大于 0 且最多 3 位小数的数量"));
                    if (!okPrice(price)) m.add(miss(pre + "unitPrice", "单价 " + (i + 1), "number", "请填写单价（最多 2 位小数）"));
                    items.add(it);
                    desc.add((it.get("productName") == null ? "待选商品" : it.get("productName")) + " × " + (q == null ? "?" : q.toPlainString()));
                }
                p.put(partyKey, V.cut(party, 100));
                if (party == null) m.add(0, miss(partyKey, buy ? "供应商" : "客户", "text", buy ? "请填写供应商" : "请填写客户名称"));
                p.put("remark", remark == null ? "" : remark);
                p.put("items", items);
                summary = (buy ? "向【" + (party == null ? "待填供应商" : party) + "】采购入库至【" : "从【")
                        + (p.get("warehouseName") == null ? "待选仓库" : p.get("warehouseName")) + "】"
                        + (buy ? "：" : "销售给【" + (party == null ? "待填客户" : party) + "】：") + String.join("，", desc);
            }
            case "EXECUTE_ASSEMBLY" -> {
                warehouse(in, p, m);
                Map<String, Object> f = findProduct(in.get("finishedProductId"), str(in.get("finishedSku")), str(in.get("finishedName")));
                if (f != null && !"FINISHED".equals(f.get("type"))) f = null;
                BigDecimal q = dec(in.get("quantity"));
                p.put("finishedProductId", f == null ? null : Db.i(f.get("id")));
                p.put("finishedSku", f == null ? str(in.get("finishedSku")) : f.get("sku"));
                p.put("finishedName", f == null ? str(in.get("finishedName")) : f.get("name"));
                p.put("quantity", q);
                p.put("remark", remark == null ? "" : remark);
                if (f == null) m.add(miss("finishedProductId", "选择成品", "product_select", "未找到匹配成品，请从现有成品中选择"));
                if (!posQty(q)) m.add(miss("quantity", "组装数量", "number", "请填写大于 0 且最多 3 位小数的数量"));
                summary = "在【" + (p.get("warehouseName") == null ? "待选仓库" : p.get("warehouseName")) + "】组装【"
                        + (f == null ? "待选成品" : f.get("name") + " (" + f.get("sku") + ")") + "】× " + (q == null ? "?" : q.toPlainString())
                        + " " + (f == null ? "" : f.get("unit"));
            }
            case "CREATE_PRODUCT" -> {
                String sku = str(in.get("sku")), name = str(in.get("name")), t = str(in.get("type")), unit = str(in.get("unit"));
                if (t != null) {
                    if (t.equalsIgnoreCase("PART") || t.equals("零件")) t = "PART";
                    else if (t.equalsIgnoreCase("FINISHED") || t.equals("成品")) t = "FINISHED";
                    else t = null;
                }
                List<Map<String, Object>> bomSrc = rows(in.get("bomItems"));
                if (t == null && !bomSrc.isEmpty()) t = "FINISHED";
                if (unit == null) unit = "件";
                BigDecimal price = dec(in.get("defaultPurchasePrice"));
                p.put("sku", V.cut(sku, 64));
                p.put("name", V.cut(name, 128));
                p.put("type", t);
                p.put("unit", V.cut(unit, 32));
                p.put("defaultSupplier", V.cut(str(in.get("defaultSupplier")), 100));
                p.put("defaultPurchasePrice", price);
                if (sku == null) m.add(miss("sku", "SKU", "text", "请填写 SKU"));
                if (name == null) m.add(miss("name", "商品名称", "text", "请填写商品名称"));
                if (t == null) m.add(miss("type", "商品类型", "text", "请填写 PART（零件）或 FINISHED（成品）"));
                if (price != null && !okPrice(price)) m.add(miss("defaultPurchasePrice", "默认采购单价", "number", "单价需为非负数且最多 2 位小数"));
                if (!bomSrc.isEmpty()) {
                    List<Map<String, Object>> bom = new ArrayList<>();
                    for (int i = 0; i < Math.min(bomSrc.size(), 100); i++) {
                        Map<String, Object> s = bomSrc.get(i);
                        Map<String, Object> part = findProduct(s.get("partProductId"), str(s.get("sku")), str(s.get("name")));
                        if (part != null && !"PART".equals(part.get("type"))) part = null;
                        BigDecimal q = dec(s.get("quantity"));
                        bom.add(M.of("partProductId", part == null ? null : Db.i(part.get("id")), "sku", part == null ? str(s.get("sku")) : part.get("sku"),
                                "name", part == null ? str(s.get("name")) : part.get("name"), "quantity", q));
                        if (part == null) m.add(miss("bomItems[" + i + "].partProductId", "BOM 零件 " + (i + 1), "part_select", "未找到匹配零件，请选择"));
                        if (!posQty(q)) m.add(miss("bomItems[" + i + "].quantity", "零件用量 " + (i + 1), "number", "请填写单台用量"));
                    }
                    p.put("bomItems", bom);
                }
                summary = "新增" + ("FINISHED".equals(t) ? "成品" : "PART".equals(t) ? "零件" : "商品") + "【" + (name == null ? "待填名称" : name)
                        + " (" + (sku == null ? "待填 SKU" : sku) + ")】" + (bomSrc.isEmpty() ? "" : "，含 " + bomSrc.size() + " 项 BOM 零件");
            }
            case "CREATE_RETURN" -> {
                Integer soId = intv(in.get("salesOrderId"));
                String soNo = str(in.get("salesOrderNo"));
                Map<String, Object> so = soId != null ? db.one("SELECT id, order_no, warehouse_id, status FROM sales_orders WHERE id = ?", soId)
                        : soNo != null ? db.one("SELECT id, order_no, warehouse_id, status FROM sales_orders WHERE order_no = ?", soNo) : null;
                if (so != null && (!"SHIPPED".equals(so.get("status")) || (soId == null && !CurrentUser.get().canAccess(Db.i(so.get("warehouseId")))))) so = null;
                p.put("salesOrderId", so == null ? null : Db.i(so.get("id")));
                p.put("salesOrderNo", so == null ? soNo : so.get("orderNo"));
                p.put("remark", remark == null ? "" : remark);
                if (so == null) m.add(miss("salesOrderId", "原销售单", "number", "未找到已发货的原销售单，请填写销售单 ID"));
                List<Map<String, Object>> soItems = so == null ? List.of() : db.list("SELECT x.id, x.product_id, p.sku, p.name FROM sales_order_items x JOIN products p ON p.id = x.product_id WHERE x.sales_order_id = ? ORDER BY x.id", so.get("id"));
                List<Map<String, Object>> src = rows(in.get("items"));
                if (src.isEmpty()) src = List.of(new LinkedHashMap<>());
                List<Map<String, Object>> items = new ArrayList<>();
                List<String> desc = new ArrayList<>();
                for (int i = 0; i < Math.min(src.size(), 100); i++) {
                    Map<String, Object> s = src.get(i);
                    Integer iid = intv(s.get("salesOrderItemId"));
                    Integer pid = intv(s.get("productId"));
                    String sku = str(s.get("sku")), nm = str(s.get("productName"));
                    Map<String, Object> hit = null;
                    for (Map<String, Object> c : soItems) {
                        if (iid != null ? iid == Db.i(c.get("id"))
                                : (pid != null && pid == Db.i(c.get("productId"))) || (sku != null && sku.equalsIgnoreCase(Db.s(c.get("sku"))))
                                || (nm != null && Db.s(c.get("name")).contains(nm))) { hit = c; break; }
                    }
                    if (hit == null && iid == null && pid == null && sku == null && nm == null && soItems.size() == 1 && src.size() == 1) hit = soItems.get(0);
                    BigDecimal q = dec(s.get("quantity"));
                    items.add(M.of("salesOrderItemId", hit == null ? null : Db.i(hit.get("id")), "productId", hit == null ? pid : Db.i(hit.get("productId")),
                            "sku", hit == null ? sku : hit.get("sku"), "productName", hit == null ? nm : hit.get("name"), "quantity", q));
                    if (hit == null) m.add(miss("items[" + i + "].salesOrderItemId", "退货明细 " + (i + 1), "number", "请指定原销售单明细"));
                    if (!posQty(q)) m.add(miss("items[" + i + "].quantity", "退货数量 " + (i + 1), "number", "请填写大于 0 的退货数量"));
                    desc.add((hit == null ? "待选明细" : hit.get("name")) + " × " + (q == null ? "?" : q.toPlainString()));
                }
                p.put("items", items);
                summary = "对销售单【" + (so == null ? "待选" : so.get("orderNo")) + "】退货入库：" + String.join("，", desc);
            }
            case "CREATE_PMP_TASK" -> {
                Integer projectId = intv(in.get("projectId"));
                Map<String, Object> prj = findAccessibleProject(projectId, str(in.get("projectName")));
                // 无权访问的项目不回显名称；保留用户给出的 projectId，确认执行时由 authorize 调用写权限校验并返回 403
                boolean found = prj != null && prj.get("id") != null;
                p.put("projectId", found ? Db.i(prj.get("id")) : projectId);
                p.put("projectName", !found ? (projectId != null ? null : str(in.get("projectName"))) : prj.get("name"));
                if (!found) m.add(miss("projectId", "所属项目", "number", "请选择或填写有效的项目 ID"));
                Integer parentId = intv(in.get("parentId"));
                p.put("parentId", parentId);
                String wbsCode = V.cut(str(in.get("wbsCode")), 32);
                String title = V.cut(str(in.get("title")), 160);
                String taskType = str(in.get("taskType"));
                if (taskType == null) taskType = "TASK";
                String priority = str(in.get("priority"));
                if (priority == null) priority = "MEDIUM";
                p.put("wbsCode", wbsCode);
                p.put("title", title);
                p.put("taskType", taskType);
                p.put("priority", priority);
                p.put("assigneeId", intv(in.get("assigneeId")));
                p.put("plannedStart", str(in.get("plannedStart")));
                p.put("plannedEnd", str(in.get("plannedEnd")));
                p.put("plannedHours", dec(in.get("plannedHours")));
                p.put("plannedValuePv", dec(in.get("plannedValuePv")));
                if (wbsCode == null) m.add(miss("wbsCode", "WBS 编码", "text", "请填写 WBS 编码，如 2.4"));
                if (title == null) m.add(miss("title", "任务标题", "text", "请填写项目任务标题"));
                summary = "在项目【" + (prj == null ? "待选项目" : prj.get("name")) + "】下创建任务「" + (title == null ? "待填" : title) + "」(" + (wbsCode == null ? "待填WBS" : wbsCode) + ")";
            }
            default -> throw BizException.bad("不支持的卡片类型：" + type);
        }
        return new Normalized(p, m, V.cut(summary, 500));
    }

    public AiActionCard create(Integer sessionId, Long messageId, String type, Map<String, Object> payload) {
        Normalized n = normalize(type, payload);
        AiActionCard c = new AiActionCard();
        c.setSessionId(sessionId);
        c.setMessageId(messageId);
        c.setActionType(type);
        c.setTitle(TITLES.get(type));
        c.setSummary(n.summary());
        c.setStatus("PENDING");
        c.setPayload(json(n.payload()));
        c.setMissingFields(json(n.missing()));
        mapper.insert(c);
        return c;
    }

    public Map<String, Object> view(AiActionCard c) {
        return M.of("id", c.getId(), "actionType", c.getActionType(), "title", c.getTitle(), "summary", c.getSummary(),
                "status", c.getStatus(), "payload", obj(c.getPayload()), "missingFields", arr(c.getMissingFields()),
                "resultMessage", c.getResultMessage(), "resultRefNo", c.getResultRefNo());
    }

    private AiActionCard lockOwned(Long id) {
        AiActionCard c = mapper.lockById(id);
        if (c == null || !db.exists("SELECT COUNT(*) FROM ai_sessions WHERE id = ? AND user_id = ?", c.getSessionId(), CurrentUser.id()))
            throw BizException.notFound("卡片不存在");
        return c;
    }

    private static void requirePending(AiActionCard c) {
        if (!"PENDING".equals(c.getStatus())) throw BizException.of(ErrorCode.AI_CARD_INVALID, "卡片当前状态为 " + c.getStatus() + "，不可操作");
    }

    private Normalized apply(AiActionCard c, Map<String, Object> patch) {
        Map<String, Object> merged = obj(c.getPayload());
        if (patch != null) {
            Map<String, List<String>> hints = Map.of("warehouseId", List.of("warehouseName"),
                    "finishedProductId", List.of("finishedSku", "finishedName"), "salesOrderId", List.of("salesOrderNo"));
            for (var h : hints.entrySet()) {
                if (patch.containsKey(h.getKey()) && !Objects.equals(intv(patch.get(h.getKey())), intv(merged.get(h.getKey()))))
                    for (String k : h.getValue()) if (!patch.containsKey(k) || Objects.equals(patch.get(k), merged.get(k))) merged.remove(k);
            }
            for (var e : patch.entrySet()) {
                boolean stale = false;
                for (var h : hints.entrySet())
                    if (h.getValue().contains(e.getKey()) && patch.containsKey(h.getKey()) && !merged.containsKey(e.getKey())
                            && Objects.equals(e.getValue(), obj(c.getPayload()).get(e.getKey()))) stale = true;
                if (!stale) merged.put(e.getKey(), e.getValue());
            }
            for (String key : List.of("items", "bomItems")) {
                if (!(patch.get(key) instanceof List<?>)) continue;
                List<Map<String, Object>> before = rows(obj(c.getPayload()).get(key));
                List<Map<String, Object>> after = rows(patch.get(key));
                for (int i = 0; i < after.size() && i < before.size(); i++) {
                    Map<String, Object> a = after.get(i), b = before.get(i);
                    for (String idk : List.of("productId", "partProductId", "salesOrderItemId")) {
                        if (a.containsKey(idk) && b.containsKey(idk) && !Objects.equals(intv(a.get(idk)), intv(b.get(idk)))) {
                            for (String k : List.of("sku", "productName", "name")) if (Objects.equals(a.get(k), b.get(k))) a.remove(k);
                            if (idk.equals("salesOrderItemId") && Objects.equals(a.get("productId"), b.get("productId"))) a.remove("productId");
                        }
                    }
                }
                merged.put(key, after);
            }
        }
        Normalized n = normalize(c.getActionType(), merged);
        db.update("UPDATE ai_action_cards SET payload = ?, missing_fields = ?, summary = ? WHERE id = ?", json(n.payload()), json(n.missing()), n.summary(), c.getId());
        return n;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> update(Long id, Map<String, Object> payload) {
        V.req(payload, "payload");
        AiActionCard c = lockOwned(id);
        requirePending(c);
        apply(c, payload);
        return view(mapper.selectById(id));
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> cancel(Long id) {
        AiActionCard c = lockOwned(id);
        requirePending(c);
        db.update("UPDATE ai_action_cards SET status = 'CANCELLED', result_message = '已取消' WHERE id = ?", id);
        return view(mapper.selectById(id));
    }

    /** 标记业务执行阶段失败，事务回滚后转为 NEEDS_REVIEW。 */
    private static final class ExecFailure extends RuntimeException {
        final Normalized n;
        ExecFailure(Normalized n, Throwable cause) { super(cause); this.n = n; }
    }

    private void authorize(String type, Map<String, Object> p) {
        CurrentUser.requirePerm(PERMS.get(type));
        if ("CREATE_PRODUCT".equals(type) && !rows(p.get("bomItems")).isEmpty()) CurrentUser.requirePerm("product:bom");
        Integer wh = intv(p.get("warehouseId"));
        if (wh != null) CurrentUser.checkWarehouse(wh);
        if ("CREATE_PMP_TASK".equals(type)) requirePmpProjectWrite(intv(p.get("projectId")));
        if ("CREATE_RETURN".equals(type) && intv(p.get("salesOrderId")) != null) {
            Map<String, Object> so = db.one("SELECT warehouse_id FROM sales_orders WHERE id = ?", intv(p.get("salesOrderId")));
            if (so != null) CurrentUser.checkWarehouse(Db.i(so.get("warehouseId")));
        }
    }

    public Map<String, Object> confirm(Long id, Map<String, Object> override) {
        try {
            return tx.execute(st -> {
                AiActionCard c = lockOwned(id);
                requirePending(c);
                CurrentUser.requirePerm(PERMS.get(c.getActionType()));
                Normalized n = apply(c, override);
                authorize(c.getActionType(), n.payload());
                if (!n.missing().isEmpty())
                    throw BizException.of(ErrorCode.AI_CARD_INVALID, "请先补全：" + String.join("、", n.missing().stream().map(x -> Db.s(x.get("label"))).toList()));
                String[] res;
                try {
                    res = execute(c.getActionType(), n.payload());
                } catch (BizException e) {
                    if (e.getErrorCode() == ErrorCode.FORBIDDEN || e.getErrorCode() == ErrorCode.WAREHOUSE_FORBIDDEN) throw e;
                    throw new ExecFailure(n, e);
                } catch (RuntimeException e) {
                    throw new ExecFailure(n, e);
                }
                db.update("UPDATE ai_action_cards SET status = 'EXECUTED', result_ref_no = ?, result_message = ?, executed_at = NOW(3) WHERE id = ?",
                        V.cut(res[0], 64), V.cut(res[1], 500), id);
                return view(mapper.selectById(id));
            });
        } catch (ExecFailure f) {
            Throwable cause = f.getCause();
            String reason;
            if (cause instanceof BizException b) reason = b.getMessage();
            else if (cause instanceof DuplicateKeyException) reason = "数据唯一键冲突";
            else { log.error("AI card {} execution failed", id, cause); reason = "执行过程出现异常"; }
            String msg = V.cut("执行结果待核实，请先到业务页面核对，勿重复提交。" + reason, 500);
            return tx.execute(st -> {
                AiActionCard c = lockOwned(id);
                if ("PENDING".equals(c.getStatus())) {
                    db.update("UPDATE ai_action_cards SET status = 'NEEDS_REVIEW', payload = ?, missing_fields = ?, summary = ?, result_message = ?, executed_at = NOW(3) WHERE id = ?",
                            json(f.n.payload()), json(f.n.missing()), f.n.summary(), msg, id);
                }
                return view(mapper.selectById(id));
            });
        }
    }

    private List<OrderItemReq> orderItems(Map<String, Object> p) {
        return rows(p.get("items")).stream().map(i -> new OrderItemReq(intv(i.get("productId")), dec(i.get("quantity")), dec(i.get("unitPrice")))).toList();
    }

    private String[] execute(String type, Map<String, Object> p) {
        String remark = str(p.get("remark"));
        switch (type) {
            case "CREATE_PURCHASE" -> {
                String no = Db.s(purchases.create(new PurchaseReq(intv(p.get("warehouseId")), str(p.get("supplier")), remark, orderItems(p))).get("orderNo"));
                return new String[]{no, "采购单草稿已创建，单号 " + no};
            }
            case "CREATE_SALES" -> {
                String no = Db.s(sales.create(new SalesReq(intv(p.get("warehouseId")), str(p.get("customerName")), remark, orderItems(p))).get("orderNo"));
                return new String[]{no, "销售单已创建，单号 " + no};
            }
            case "EXECUTE_ASSEMBLY" -> {
                String no = Db.s(assembly.execute(new AssembleReq(intv(p.get("warehouseId")), intv(p.get("finishedProductId")), dec(p.get("quantity")), remark)).get("orderNo"));
                return new String[]{no, "组装完成，单号 " + no};
            }
            case "CREATE_PRODUCT" -> {
                List<BomItemReq> bom = rows(p.get("bomItems")).stream().map(i -> new BomItemReq(intv(i.get("partProductId")), dec(i.get("quantity")))).toList();
                Map<String, Object> r = products.createWithBom(new ProductReq(str(p.get("sku")), str(p.get("name")), str(p.get("type")), str(p.get("unit")),
                        null, str(p.get("defaultSupplier")), dec(p.get("defaultPurchasePrice"))), bom);
                return new String[]{Db.s(r.get("sku")), "商品「" + r.get("name") + "」已创建"};
            }
            case "CREATE_RETURN" -> {
                List<ReturnItemReq> items = rows(p.get("items")).stream().map(i -> new ReturnItemReq(intv(i.get("salesOrderItemId")), dec(i.get("quantity")))).toList();
                String no = Db.s(returns.create(new ReturnReq(intv(p.get("salesOrderId")), remark, items)).get("orderNo"));
                return new String[]{no, "退货已入库，单号 " + no};
            }
            case "CREATE_PMP_TASK" -> {
                Integer projectId = intv(p.get("projectId"));
                if (projectId == null || !db.exists("SELECT COUNT(*) FROM pmp_projects WHERE id = ?", projectId))
                    throw BizException.notFound("目标项目不存在");
                requirePmpProjectWrite(projectId);
                Integer parentId = intv(p.get("parentId"));
                if (parentId != null && !db.exists("SELECT COUNT(*) FROM pmp_tasks WHERE id = ? AND project_id = ?", parentId, projectId))
                    throw BizException.notFound("父任务不存在");
                String wbsCode = V.req(str(p.get("wbsCode")), "WBS 编码", 32);
                String title = V.req(str(p.get("title")), "任务标题", 160);
                String taskType = V.oneOf(str(p.get("taskType")) == null ? "TASK" : str(p.get("taskType")), "taskType", "PHASE", "TASK", "MILESTONE");
                String priority = V.oneOf(str(p.get("priority")) == null ? "MEDIUM" : str(p.get("priority")), "priority", "LOW", "MEDIUM", "HIGH", "CRITICAL");
                BigDecimal plannedHours = dec(p.get("plannedHours")) == null ? BigDecimal.ZERO : V.m2(dec(p.get("plannedHours")));
                BigDecimal pv = dec(p.get("plannedValuePv")) == null ? BigDecimal.ZERO : V.m2(dec(p.get("plannedValuePv")));
                db.insertId("INSERT INTO pmp_tasks (project_id, parent_id, wbs_code, title, task_type, status, priority, assignee_id, planned_start, planned_end, planned_hours, planned_value_pv, progress_pct) VALUES (?, ?, ?, ?, ?, 'TODO', ?, ?, ?, ?, ?, ?, 0.00)",
                        projectId, parentId, wbsCode, title, taskType, priority, intv(p.get("assigneeId")),
                        V.date(str(p.get("plannedStart")), "plannedStart"), V.date(str(p.get("plannedEnd")), "plannedEnd"), plannedHours, pv);
                return new String[]{wbsCode, "项目任务「" + title + "」已创建"};
            }
            default -> throw BizException.bad("不支持的卡片类型");
        }
    }

    public Map<String, Object> confirmAll(Long messageId, Map<String, Map<String, Object>> overrides) {
        Map<String, Object> msg = db.one("SELECT m.id FROM ai_messages m JOIN ai_sessions s ON s.id = m.session_id WHERE m.id = ? AND s.user_id = ?", messageId, CurrentUser.id());
        if (msg == null) throw BizException.notFound("消息不存在");
        List<Map<String, Object>> ids = db.list("SELECT id, status FROM ai_action_cards WHERE message_id = ? ORDER BY id", messageId);
        int executed = 0, review = 0, skipped = 0;
        List<Map<String, Object>> cards = new ArrayList<>();
        for (Map<String, Object> r : ids) {
            long cid = ((Number) r.get("id")).longValue();
            if (!"PENDING".equals(r.get("status"))) {
                skipped++;
                cards.add(view(mapper.selectById(cid)));
                continue;
            }
            try {
                Map<String, Object> v = confirm(cid, overrides == null ? null : overrides.get(String.valueOf(cid)));
                if ("EXECUTED".equals(v.get("status"))) executed++;
                else if ("NEEDS_REVIEW".equals(v.get("status"))) review++;
                else skipped++;
                cards.add(v);
            } catch (BizException e) {
                skipped++;
                Map<String, Object> v = view(mapper.selectById(cid));
                v.put("errorMessage", e.getMessage());
                cards.add(v);
            }
        }
        return M.of("total", ids.size(), "executed", executed, "needsReview", review, "skipped", skipped, "cards", cards);
    }
}
