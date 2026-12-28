package com.smarterp.service;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.context.AnalysisContext;
import com.alibaba.excel.read.listener.ReadListener;
import com.smarterp.audit.AuditLog;
import com.smarterp.common.*;
import com.smarterp.dto.Dtos.*;
import com.smarterp.entity.Product;
import com.smarterp.entity.ProductBom;
import com.smarterp.mapper.ProductBomMapper;
import com.smarterp.mapper.ProductMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.math.BigDecimal;
import java.util.*;

@Service
@RequiredArgsConstructor
public class ProductService {
    private final ProductMapper mapper;
    private final ProductBomMapper bomMapper;
    private final Db db;

    private static final String BIZ_REF = "(EXISTS(SELECT 1 FROM product_boms b WHERE b.part_product_id = p.id)"
            + " OR EXISTS(SELECT 1 FROM inventories i WHERE i.product_id = p.id)"
            + " OR EXISTS(SELECT 1 FROM inventory_logs l WHERE l.product_id = p.id)"
            + " OR EXISTS(SELECT 1 FROM purchase_order_items x WHERE x.product_id = p.id)"
            + " OR EXISTS(SELECT 1 FROM sales_order_items x WHERE x.product_id = p.id)"
            + " OR EXISTS(SELECT 1 FROM return_order_items x WHERE x.product_id = p.id)"
            + " OR EXISTS(SELECT 1 FROM assembly_orders x WHERE x.finished_product_id = p.id)"
            + " OR EXISTS(SELECT 1 FROM assembly_order_items x WHERE x.part_product_id = p.id)"
            + " OR EXISTS(SELECT 1 FROM warehouse_transfer_items x WHERE x.product_id = p.id)"
            + " OR EXISTS(SELECT 1 FROM stocktake_items x WHERE x.product_id = p.id)"
            + " OR EXISTS(SELECT 1 FROM disassembly_orders x WHERE x.finished_product_id = p.id)"
            + " OR EXISTS(SELECT 1 FROM disassembly_order_items x WHERE x.part_product_id = p.id)"
            + " OR EXISTS(SELECT 1 FROM purchase_return_items x WHERE x.product_id = p.id))";
    private static final String ANY_REF = "(" + BIZ_REF + " OR EXISTS(SELECT 1 FROM product_boms b WHERE b.finished_product_id = p.id))";

    private static final String SELECT = "SELECT p.id, p.sku, p.name, p.type, p.category_id, c.name AS category_name, p.unit, p.image_url,"
            + " p.default_supplier, p.default_purchase_price, p.low_stock_threshold,"
            + " (SELECT COUNT(*) FROM product_boms b WHERE b.finished_product_id = p.id) AS bom_part_count,"
            + " " + ANY_REF + " AS is_referenced, p.created_at";
    private static final String FROM = "FROM products p LEFT JOIN product_categories c ON c.id = p.category_id";

    private static Map<String, Object> fix(Map<String, Object> m) { m.put("isReferenced", Db.b(m.get("isReferenced"))); return m; }

    public PageResult<Map<String, Object>> list(String keyword, String type, PageQuery q) {
        return list(keyword, type, null, q);
    }

    public PageResult<Map<String, Object>> list(String keyword, String type, Integer categoryId, PageQuery q) {
        q.normalize(10);
        if (!V.blank(type)) V.oneOf(type, "type", "PART", "FINISHED");
        Db.Where w = new Db.Where().likeAny(keyword, "p.name", "p.sku").eq("p.type", type).eq("p.category_id", categoryId);
        PageResult<Map<String, Object>> p = db.page(SELECT, FROM, w,
                q.orderBy(Map.of("id", "p.id", "sku", "p.sku", "name", "p.name", "type", "p.type", "createdAt", "p.created_at", "defaultPurchasePrice", "p.default_purchase_price"), "p.id DESC"), q);
        p.list().forEach(ProductService::fix);
        long parts = p.list().stream().filter(m -> "PART".equals(m.get("type"))).count();
        return p.withSummary(M.of("totalCount", p.total(), "pagePartCount", parts, "pageFinishedCount", p.list().size() - parts));
    }

    public Map<String, Object> view(Integer id) {
        Map<String, Object> m = db.one(SELECT + " " + FROM + " WHERE p.id = ?", id);
        if (m == null) throw BizException.notFound("商品不存在");
        return fix(m);
    }

    public Product get(Integer id) {
        Product p = mapper.selectById(V.req(id, "商品"));
        if (p == null) throw BizException.notFound("商品不存在：" + id);
        return p;
    }

    private Product lock(Integer id) {
        Product p = mapper.lockById(id);
        if (p == null) throw BizException.notFound("商品不存在");
        return p;
    }

    private void fill(Product p, ProductReq r) {
        p.setName(V.req(r.name(), "商品名称", 128));
        p.setType(V.oneOf(r.type(), "商品类型", "PART", "FINISHED"));
        if (r.categoryId() != null && !db.exists("SELECT COUNT(*) FROM product_categories WHERE id = ?", r.categoryId())) {
            throw BizException.notFound("商品分类不存在");
        }
        p.setCategoryId(r.categoryId());
        p.setUnit(V.blank(r.unit()) ? "件" : V.req(r.unit(), "计量单位", 32));
        p.setImageUrl(V.opt(r.imageUrl(), "产品图", 512));
        p.setDefaultSupplier(V.opt(r.defaultSupplier(), "常用供应商", 100));
        p.setDefaultPurchasePrice(r.defaultPurchasePrice() == null ? null : V.money(r.defaultPurchasePrice(), "默认采购单价"));
        if (r.lowStockThreshold() != null) {
            if (r.lowStockThreshold().signum() < 0) throw BizException.bad("安全库存阈值不能为负数");
            p.setLowStockThreshold(V.q3(r.lowStockThreshold()));
        } else {
            p.setLowStockThreshold(null);
        }
    }

    @AuditLog(module = "PRODUCT", action = "CREATE", summary = "新增商品")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(ProductReq r) {
        V.req(r, "请求体");
        Product p = new Product();
        p.setSku(V.req(r.sku(), "SKU", 64));
        fill(p, r);
        if (db.exists("SELECT COUNT(*) FROM products WHERE sku = ?", p.getSku())) throw BizException.dup("SKU『" + p.getSku() + "』已存在");
        mapper.insert(p);
        return view(p.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createWithBom(ProductReq r, List<BomItemReq> bom) {
        Map<String, Object> created = create(r);
        if (bom != null && !bom.isEmpty()) {
            Integer id = Db.i(created.get("id"));
            saveBom(id, new BomReq(bom));
            return view(id);
        }
        return created;
    }

    @AuditLog(module = "PRODUCT", action = "UPDATE", summary = "更新商品")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> update(Integer id, ProductReq r) {
        V.req(r, "请求体");
        Product p = lock(id);
        if (r.sku() != null && !r.sku().trim().equals(p.getSku())) throw BizException.bad("SKU 创建后不可修改");
        String oldType = p.getType();
        fill(p, r);
        if (!oldType.equals(p.getType()) && db.exists("SELECT COUNT(*) FROM products p WHERE p.id = ? AND " + ANY_REF, id))
            throw BizException.ref("商品已被业务引用，禁止修改商品类型");
        db.update("UPDATE products SET name=?, type=?, category_id=?, unit=?, image_url=?, default_supplier=?, default_purchase_price=?, low_stock_threshold=? WHERE id=?",
                p.getName(), p.getType(), p.getCategoryId(), p.getUnit(), p.getImageUrl(), p.getDefaultSupplier(), p.getDefaultPurchasePrice(), p.getLowStockThreshold(), id);
        return view(id);
    }

    @AuditLog(module = "PRODUCT", action = "DELETE", summary = "删除商品")
    @Transactional(rollbackFor = Exception.class)
    public void delete(Integer id) {
        lock(id);
        if (db.exists("SELECT COUNT(*) FROM products p WHERE p.id = ? AND " + BIZ_REF, id))
            throw BizException.ref("商品已被库存、BOM 或业务单据引用，禁止删除");
        db.update("DELETE FROM product_boms WHERE finished_product_id = ?", id);
        mapper.deleteById(id);
    }

    public List<Map<String, Object>> bomItems(Integer finishedId) {
        return db.list("SELECT b.id, b.part_product_id, p.sku, p.name, p.unit, b.quantity FROM product_boms b JOIN products p ON p.id = b.part_product_id WHERE b.finished_product_id = ? ORDER BY b.id", finishedId);
    }

    public Map<String, Object> bom(Integer id) {
        Map<String, Object> p = view(id);
        if (!"FINISHED".equals(p.get("type"))) throw BizException.bad("仅成品可配置 BOM");
        return M.of("finishedProduct", p, "items", bomItems(id));
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveBom(Integer id, BomReq r) {
        List<BomItemReq> items = V.req(V.req(r, "请求体").items(), "BOM 明细");
        if (items.size() > 500) throw BizException.bad("BOM 明细过多");
        Map<Integer, BigDecimal> parts = new LinkedHashMap<>();
        for (BomItemReq it : items) {
            V.req(it, "BOM 明细");
            Integer pid = V.req(it.partProductId(), "零件");
            if (pid.equals(id)) throw BizException.bad("BOM 不能引用成品自身");
            if (parts.put(pid, V.qty(it.quantity(), "单台用量")) != null) throw BizException.bad("BOM 零件不能重复");
        }
        TreeSet<Integer> ids = new TreeSet<>(parts.keySet());
        ids.add(id);
        Map<Integer, Product> locked = new HashMap<>();
        for (Integer pid : ids) locked.put(pid, lock(pid));
        if (!"FINISHED".equals(locked.get(id).getType())) throw BizException.bad("仅成品可配置 BOM");
        for (Integer pid : parts.keySet()) {
            Product part = locked.get(pid);
            if (!"PART".equals(part.getType())) throw BizException.bad("BOM 子项「" + part.getName() + "」必须为零件类型");
        }
        db.update("DELETE FROM product_boms WHERE finished_product_id = ?", id);
        for (var e : parts.entrySet()) {
            ProductBom b = new ProductBom();
            b.setFinishedProductId(id);
            b.setPartProductId(e.getKey());
            b.setQuantity(e.getValue());
            bomMapper.insert(b);
        }
        return bom(id);
    }

    private static final List<String> IMPORT_HEADERS = List.of("SKU", "商品名称", "类型(PART/FINISHED)", "单位", "分类名称", "默认供应商", "默认采购价", "单品安全库存阈值");

    public ResponseEntity<byte[]> importTemplate() {
        List<String> cats = db.strings("SELECT name FROM product_categories ORDER BY id ASC LIMIT 2");
        String cat1 = cats.size() > 0 ? cats.get(0) : "";
        String cat2 = cats.size() > 1 ? cats.get(1) : cat1;
        List<List<Object>> sample = List.of(
                Arrays.asList("PART-DEMO-01", "示例精密舵机", "PART", "个", cat1, "深圳传感科技", "45.00", "30"),
                Arrays.asList("FIN-DEMO-01", "示例机器狗整机", "FINISHED", "台", cat2, "自研产线", "1200.00", "10")
        );
        return Excel.download("products-import-template", "商品导入模板", IMPORT_HEADERS, sample);
    }

    @AuditLog(module = "PRODUCT", action = "IMPORT", summary = "批量导入商品")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importExcel(MultipartFile file) {
        if (file == null || file.isEmpty()) throw BizException.of(ErrorCode.EXCEL_IMPORT_FAILED, "请上传非空的 Excel 文件");
        if (file.getSize() > MAX_IMPORT_BYTES) throw BizException.of(ErrorCode.EXCEL_IMPORT_FAILED, "导入文件大小不能超过 5MB");
        // HIGH-06：文件头魔数校验，仅允许标准 .xlsx（ZIP 头 50 4B 03 04）
        try (InputStream in = file.getInputStream()) {
            byte[] head = in.readNBytes(4);
            if (!isXlsxMagic(head)) throw BizException.of(ErrorCode.EXCEL_IMPORT_FAILED, "仅支持标准 .xlsx 文件，请使用系统下载的导入模板");
        } catch (IOException e) {
            log.warn("读取导入文件失败", e);
            throw BizException.of(ErrorCode.EXCEL_IMPORT_FAILED, "Excel 文件读取失败，请重新上传");
        }
        // HIGH-06：解压前校验 ZIP 结构与解压后大小，防止压缩炸弹
        try (InputStream in = file.getInputStream()) {
            checkZipBomb(in);
        } catch (BizException e) {
            throw e;
        } catch (IOException e) {
            log.warn("读取导入文件失败", e);
            throw BizException.of(ErrorCode.EXCEL_IMPORT_FAILED, "Excel 文件读取失败，请重新上传");
        }
        List<Map<Integer, String>> rawRows = new ArrayList<>();
        try (InputStream in = file.getInputStream()) {
            // HIGH-06：流式读取，超过 5000 行（不含表头）立即中止，不全量载入内存
            EasyExcel.read(in, new ReadListener<Map<Integer, String>>() {
                @Override
                public void invoke(Map<Integer, String> row, AnalysisContext context) {
                    rawRows.add(row == null ? new HashMap<>() : new HashMap<>(row));
                    if (rawRows.size() - 1 > MAX_IMPORT_ROWS) {
                        throw BizException.of(ErrorCode.EXCEL_IMPORT_FAILED, "单次导入不能超过 " + MAX_IMPORT_ROWS + " 行，请拆分文件后重新上传");
                    }
                }

                @Override
                public void doAfterAllAnalysed(AnalysisContext context) { }
            }).headRowNumber(0).sheet().doRead();
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            BizException biz = findBiz(e);
            if (biz != null) throw biz;
            // HIGH-06：底层异常只记录服务端日志，不向前端回显 e.getMessage()
            log.warn("Excel 文件解析失败", e);
            throw BizException.of(ErrorCode.EXCEL_IMPORT_FAILED, "Excel 文件格式无效或已损坏，请使用标准模板重新上传");
        }
        // 流式读取结果已初始化为可变列表
        // HIGH-06：单次导入行数上限（不含表头）
        if (rawRows.size() - 1 > MAX_IMPORT_ROWS) {
            throw BizException.of(ErrorCode.EXCEL_IMPORT_FAILED, "单次导入不能超过 " + MAX_IMPORT_ROWS + " 行，请拆分文件后重新上传");
        }
        if (rawRows.size() < 2) {
            throw BizException.of(ErrorCode.EXCEL_IMPORT_FAILED, "Excel 缺少数据行", M.of("errors", List.of(M.of("row", 1, "sku", "", "reason", "模板缺少数据行"))));
        }
        Map<Integer, String> header = rawRows.get(0);
        if (header == null || !String.valueOf(header.getOrDefault(0, "")).trim().toUpperCase().contains("SKU")) {
            throw BizException.of(ErrorCode.EXCEL_IMPORT_FAILED, "模板列头错误，首列须为 SKU", M.of("errors", List.of(M.of("row", 1, "sku", "", "reason", "模板列头格式错误"))));
        }
        Map<String, Integer> catMap = new HashMap<>();
        for (Map<String, Object> c : db.list("SELECT id, name FROM product_categories")) {
            catMap.put(Db.s(c.get("name")).trim(), Db.i(c.get("id")));
        }
        Set<String> existingSkus = new HashSet<>(db.strings("SELECT sku FROM products"));
        Set<String> seenSkus = new HashSet<>();
        List<Map<String, Object>> errors = new ArrayList<>();
        List<Product> toInsert = new ArrayList<>();

        for (int i = 1; i < rawRows.size(); i++) {
            Map<Integer, String> row = rawRows.get(i);
            int rowNum = i + 1;
            String sku = cell(row, 0);
            String name = cell(row, 1);
            String type = cell(row, 2);
            String unit = cell(row, 3);
            String catName = cell(row, 4);
            String supplier = cell(row, 5);
            String priceStr = cell(row, 6);
            String thStr = cell(row, 7);
            if (V.blank(sku) && V.blank(name)) continue;
            if (V.blank(sku)) { errors.add(M.of("row", rowNum, "sku", "", "reason", "SKU 不能为空")); continue; }
            if (sku.length() > 64) { errors.add(M.of("row", rowNum, "sku", sku, "reason", "SKU 长度不能超过 64")); continue; }
            if (existingSkus.contains(sku) || !seenSkus.add(sku)) {
                errors.add(M.of("row", rowNum, "sku", sku, "reason", "SKU 重复或已存在"));
                continue;
            }
            if (V.blank(name)) { errors.add(M.of("row", rowNum, "sku", sku, "reason", "商品名称不能为空")); continue; }
            String normType = type == null ? "" : type.trim().toUpperCase();
            if ("零件".equals(type)) normType = "PART";
            else if ("成品".equals(type)) normType = "FINISHED";
            if (!"PART".equals(normType) && !"FINISHED".equals(normType)) {
                errors.add(M.of("row", rowNum, "sku", sku, "reason", "类型必须为 PART 或 FINISHED"));
                continue;
            }
            BigDecimal price = null;
            if (!V.blank(priceStr)) {
                try {
                    price = V.m2(new BigDecimal(priceStr.trim()));
                    if (price.signum() < 0) throw new NumberFormatException();
                } catch (Exception e) {
                    errors.add(M.of("row", rowNum, "sku", sku, "reason", "默认采购价格式非法"));
                    continue;
                }
            }
            BigDecimal th = null;
            if (!V.blank(thStr)) {
                try {
                    th = V.q3(new BigDecimal(thStr.trim()));
                    if (th.signum() < 0) throw new NumberFormatException();
                } catch (Exception e) {
                    errors.add(M.of("row", rowNum, "sku", sku, "reason", "安全库存阈值格式非法"));
                    continue;
                }
            }
            Integer catId = null;
            if (!V.blank(catName)) {
                catId = catMap.get(catName.trim());
                if (catId == null) {
                    errors.add(M.of("row", rowNum, "sku", sku, "reason", "分类「" + catName + "」不存在"));
                    continue;
                }
            }
            Product p = new Product();
            p.setSku(sku);
            p.setName(V.cut(name, 128));
            p.setType(normType);
            p.setUnit(V.blank(unit) ? "件" : V.cut(unit, 32));
            p.setCategoryId(catId);
            p.setDefaultSupplier(V.cut(supplier, 100));
            p.setDefaultPurchasePrice(price);
            p.setLowStockThreshold(th);
            toInsert.add(p);
        }

        if (!errors.isEmpty()) {
            throw BizException.of(ErrorCode.EXCEL_IMPORT_FAILED, "Excel 导入存在 " + errors.size() + " 条校验错误",
                    M.of("totalRows", toInsert.size() + errors.size(), "successCount", 0, "failedCount", errors.size(), "errors", errors));
        }
        for (Product p : toInsert) mapper.insert(p);
        return M.of("totalRows", toInsert.size(), "successCount", toInsert.size(), "failedCount", 0, "errors", List.of());
    }

    public static final int MAX_IMPORT_ROWS = 5000;
    /** 解压后总字节数上限。 */
    public static final long MAX_UNCOMPRESSED_BYTES = 30L * 1024 * 1024;
    private static final long MAX_ENTRY_BYTES = 30L * 1024 * 1024;
    private static final int MAX_ZIP_ENTRIES = 200;
    private static final long MAX_IMPORT_BYTES = 5L * 1024 * 1024;
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ProductService.class);

    /** HIGH-06：校验 .xlsx 文件头魔数 50 4B 03 04。 */
    public static boolean isXlsxMagic(byte[] head) {
        return head != null && head.length >= 4
                && (head[0] & 0xff) == 0x50 && (head[1] & 0xff) == 0x4B && (head[2] & 0xff) == 0x03 && (head[3] & 0xff) == 0x04;
    }

    private static BizException findBiz(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof BizException b) return b;
        }
        return null;
    }

    /**
     * HIGH-06：遍历 ZIP 条目并实际解压计数，限制条目数量、单条目与总解压字节数（≤ 30MB）。
     * 不信任 ZIP 头中声明的大小，按实际读取字节计数。
     */
    public static void checkZipBomb(InputStream in) throws IOException {
        // EasyExcel 写出的 xlsx 使用数据描述符，ZipInputStream 会误报 invalid entry size，因此落到临时文件后用 ZipFile 读取中央目录
        java.nio.file.Path tmp = java.nio.file.Files.createTempFile("erp-import-", ".xlsx");
        try {
            java.nio.file.Files.copy(in, tmp, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            int entries = 0;
            long total = 0;
            byte[] buf = new byte[8192];
            try (java.util.zip.ZipFile zf = new java.util.zip.ZipFile(tmp.toFile())) {
                var en = zf.entries();
                while (en.hasMoreElements()) {
                    ZipEntry e = en.nextElement();
                    if (++entries > MAX_ZIP_ENTRIES) {
                        throw BizException.of(ErrorCode.EXCEL_IMPORT_FAILED, "Excel 文件内部条目过多，疑似异常文件，请使用标准模板重新上传");
                    }
                    long entryBytes = 0;
                    try (InputStream ein = zf.getInputStream(e)) {
                        int n;
                        while ((n = ein.read(buf)) > 0) {
                            entryBytes += n;
                            total += n;
                            if (entryBytes > MAX_ENTRY_BYTES || total > MAX_UNCOMPRESSED_BYTES) {
                                throw BizException.of(ErrorCode.EXCEL_IMPORT_FAILED, "Excel 文件解压后超过 30MB，请拆分文件后重新上传");
                            }
                        }
                    }
                }
            } catch (BizException b) {
                throw b;
            } catch (IOException | IllegalArgumentException ex) {
                throw BizException.of(ErrorCode.EXCEL_IMPORT_FAILED, "Excel 文件格式无效或已损坏，请使用标准模板重新上传");
            }
            if (entries == 0) {
                throw BizException.of(ErrorCode.EXCEL_IMPORT_FAILED, "Excel 文件格式无效或已损坏，请使用标准模板重新上传");
            }
        } finally {
            try { java.nio.file.Files.deleteIfExists(tmp); } catch (IOException ignored) { }
        }
    }

    private static String cell(Map<Integer, String> row, int idx) {
        if (row == null) return null;
        String v = row.get(idx);
        return v == null ? null : v.trim();
    }

    public ResponseEntity<byte[]> exportExcel(String keyword, String type, Integer categoryId, PageQuery q) {
        if (!V.blank(type)) V.oneOf(type, "type", "PART", "FINISHED");
        Db.Where w = new Db.Where().likeAny(keyword, "p.name", "p.sku").eq("p.type", type).eq("p.category_id", categoryId);
        // MED-04：导出最多 20000 行
        List<Map<String, Object>> list = db.all(SELECT, FROM, w,
                q.orderBy(Map.of("id", "p.id", "sku", "p.sku", "name", "p.name", "type", "p.type", "createdAt", "p.created_at"), "p.id DESC") + " LIMIT " + Excel.MAX_EXPORT_ROWS);
        List<List<Object>> rows = new ArrayList<>();
        for (Map<String, Object> r : list) {
            rows.add(Arrays.asList(
                    r.get("sku"), r.get("name"), "PART".equals(r.get("type")) ? "零件" : "成品", r.get("unit"),
                    r.get("categoryName") == null ? "" : r.get("categoryName"),
                    r.get("defaultSupplier") == null ? "" : r.get("defaultSupplier"),
                    r.get("defaultPurchasePrice") == null ? "" : r.get("defaultPurchasePrice"),
                    r.get("lowStockThreshold") == null ? "" : r.get("lowStockThreshold"),
                    V.fmt(Db.t(r.get("createdAt")))));
        }
        return Excel.download("products", "商品档案",
                List.of("SKU", "商品名称", "类型", "单位", "分类名称", "默认供应商", "默认采购价", "单品安全库存阈值", "创建时间"),
                rows);
    }
}
