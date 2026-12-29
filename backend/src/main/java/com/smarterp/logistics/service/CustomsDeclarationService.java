package com.smarterp.logistics.service;

import com.smarterp.audit.AuditLog;
import com.smarterp.common.*;
import com.smarterp.logistics.dto.LogisticsDtos.*;
import com.smarterp.logistics.entity.CustomsDeclaration;
import com.smarterp.logistics.entity.CustomsDeclarationAttachment;
import com.smarterp.logistics.entity.CustomsDeclarationItem;
import com.smarterp.logistics.entity.LogisticsShipment;
import com.smarterp.logistics.mapper.CustomsDeclarationAttachmentMapper;
import com.smarterp.logistics.mapper.CustomsDeclarationItemMapper;
import com.smarterp.logistics.mapper.CustomsDeclarationMapper;
import com.smarterp.logistics.mapper.LogisticsShipmentMapper;
import com.smarterp.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * 报关与清关管理核心服务：
 * - 报关单 CRUD 及从发货运单一键生成
 * - HS 编码、规范申报要素、关税税率与税额自动汇总
 * - 严格清关状态流转（DRAFT -> PENDING -> INSPECTING / RELEASED -> CLEARED，支持 EXCEPTION / CANCELLED）并联动运单状态与物流轨迹
 * - 安全附件上传、列表、鉴权下载（绕开静态 /uploads 仅图片限制并防止路径穿越）
 */
@Service
@RequiredArgsConstructor
public class CustomsDeclarationService {
    private final CustomsDeclarationMapper declarationMapper;
    private final CustomsDeclarationItemMapper itemMapper;
    private final CustomsDeclarationAttachmentMapper attachmentMapper;
    private final LogisticsShipmentMapper shipmentMapper;
    private final LogisticsShipmentService shipmentService;
    private final Db db;

    @Value("${app.upload.dir}")
    private String uploadDir;

    private static final long MAX_FILE_BYTES = 10L * 1024 * 1024;
    private static final Set<String> ALLOWED_EXT = Set.of(
            "pdf", "png", "jpg", "jpeg", "webp", "doc", "docx", "xls", "xlsx", "csv", "txt"
    );
    private static final Set<String> VALID_FILE_TYPES = Set.of(
            "PACKING_LIST", "COMMERCIAL_INVOICE", "BILL_OF_LADING", "CERTIFICATE_OF_ORIGIN", "CUSTOMS_FORM", "OTHER"
    );
    private static final Set<String> VALID_STATUSES = Set.of(
            "DRAFT", "PENDING", "INSPECTING", "RELEASED", "CLEARED", "EXCEPTION", "CANCELLED"
    );
    private static final Map<String, Set<String>> TRANSITIONS = Map.of(
            "DRAFT", Set.of("PENDING", "CANCELLED"),
            "PENDING", Set.of("INSPECTING", "RELEASED", "CLEARED", "EXCEPTION", "CANCELLED"),
            "INSPECTING", Set.of("RELEASED", "CLEARED", "EXCEPTION", "CANCELLED"),
            "RELEASED", Set.of("CLEARED", "EXCEPTION"),
            "EXCEPTION", Set.of("PENDING", "CANCELLED"),
            "CLEARED", Set.of(),
            "CANCELLED", Set.of()
    );
    private static final Map<String, String> STATUS_LABELS = Map.of(
            "DRAFT", "草稿",
            "PENDING", "已申报待审",
            "INSPECTING", "海关查验中",
            "RELEASED", "海关已放行",
            "CLEARED", "清关完成",
            "EXCEPTION", "清关异常",
            "CANCELLED", "已取消"
    );

    private static final String SELECT =
            "SELECT d.id, d.declaration_no, d.shipment_id, d.shipment_no, d.warehouse_id, w.name AS warehouse_name, " +
            "d.declaration_type, d.trade_mode, d.customs_port, d.broker_name, d.incoterm, " +
            "d.origin_country, d.destination_country, d.currency, " +
            "d.total_declared_value, d.duty_amount, d.vat_amount, " +
            "d.status, d.status_remark, d.attachment_url, d.attachment_name, " +
            "d.submitted_at, d.cleared_at, d.remark, d.created_by, d.created_at, d.updated_at, " +
            "s.tracking_no, s.customer_name, s.status AS shipment_status, " +
            "(SELECT COUNT(*) FROM customs_declaration_attachments a WHERE a.declaration_id = d.id) AS attachment_count ";
    private static final String FROM =
            "FROM customs_declarations d " +
            "JOIN warehouses w ON w.id = d.warehouse_id " +
            "LEFT JOIN logistics_shipments s ON s.id = d.shipment_id";
    private static final Map<String, String> SORT = Map.of(
            "createdAt", "d.created_at",
            "declarationNo", "d.declaration_no",
            "totalDeclaredValue", "d.total_declared_value",
            "submittedAt", "d.submitted_at",
            "id", "d.id"
    );

    public PageResult<Map<String, Object>> list(String keyword, String hsCode, String declarationType,
                                                String status, Integer warehouseId,
                                                String startDate, String endDate, PageQuery q) {
        q.normalize(10);
        if (!V.blank(status)) validateStatus(status);
        if (!V.blank(declarationType)) V.oneOf(declarationType, "declarationType", "EXPORT", "IMPORT");

        Db.Where w = CurrentUser.scope(
                new Db.Where()
                        .eq("d.status", status)
                        .eq("d.declaration_type", declarationType)
                        .range("d.created_at", startDate, endDate),
                "d.warehouse_id", warehouseId
        );
        if (!V.blank(keyword)) {
            w.likeAny(keyword, "d.declaration_no", "d.shipment_no", "d.customs_port", "d.broker_name", "s.tracking_no", "s.customer_name");
        }
        if (!V.blank(hsCode)) {
            w.and("EXISTS (SELECT 1 FROM customs_declaration_items ci WHERE ci.declaration_id = d.id AND ci.hs_code LIKE ?)",
                    Db.Where.pattern(hsCode));
        }
        PageResult<Map<String, Object>> page = db.page(SELECT, FROM, w, q.orderBy(SORT, "d.created_at DESC, d.id DESC"), q);
        Map<String, Object> summary = db.one(
                "SELECT COUNT(*) AS total_count, " +
                "SUM(CASE WHEN d.status IN ('PENDING','INSPECTING') THEN 1 ELSE 0 END) AS processing_count, " +
                "SUM(CASE WHEN d.status = 'EXCEPTION' THEN 1 ELSE 0 END) AS exception_count, " +
                "SUM(CASE WHEN d.status = 'CLEARED' THEN 1 ELSE 0 END) AS cleared_count " +
                FROM + w.sql(),
                w.args()
        );
        return page.withSummary(summary);
    }

    public Map<String, Object> detail(Integer id) {
        Map<String, Object> d = db.one(SELECT + FROM + " WHERE d.id = ?", id);
        if (d == null) throw BizException.notFound("报关单不存在");
        CurrentUser.checkWarehouse(Db.i(d.get("warehouseId")));

        List<Map<String, Object>> items = db.list(
                "SELECT * FROM customs_declaration_items WHERE declaration_id = ? ORDER BY id ASC", id
        );
        List<Map<String, Object>> attachments = db.list(
                "SELECT id, declaration_id, file_name, file_type, file_size, mime_type, uploaded_by, created_at " +
                "FROM customs_declaration_attachments WHERE declaration_id = ? ORDER BY id DESC", id
        );
        for (Map<String, Object> a : attachments) {
            a.put("downloadUrl", "/api/v1/logistics/customs/attachments/" + a.get("id") + "/download");
        }
        d.put("items", items);
        d.put("attachments", attachments);
        return d;
    }

    @AuditLog(module = "CUSTOMS", action = "CREATE_DECLARATION", summary = "新建报关单")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(CustomsReq req) {
        V.req(req, "请求体");
        LogisticsShipment shipment = shipmentMapper.selectById(req.shipmentId());
        if (shipment == null) throw BizException.notFound("关联物流发货单不存在");
        CurrentUser.checkWarehouse(shipment.getWarehouseId());
        if ("CANCELLED".equals(shipment.getStatus())) {
            throw BizException.state("已取消的物流发货单不可创建报关单");
        }

        String declType = V.blank(req.declarationType()) ? "EXPORT" : V.oneOf(req.declarationType().trim().toUpperCase(Locale.ROOT), "declarationType", "EXPORT", "IMPORT");
        String currency = V.blank(req.currency()) ? (V.blank(shipment.getCurrency()) ? "USD" : shipment.getCurrency()) : req.currency().trim().toUpperCase(Locale.ROOT);

        CustomsDeclaration d = new CustomsDeclaration();
        d.setDeclarationNo(V.orderNo("CUS"));
        d.setShipmentId(shipment.getId());
        d.setShipmentNo(shipment.getShipmentNo());
        d.setWarehouseId(shipment.getWarehouseId());
        d.setDeclarationType(declType);
        d.setTradeMode(V.blank(req.tradeMode()) ? "一般贸易" : V.opt(req.tradeMode(), "贸易方式", 50));
        d.setCustomsPort(V.blank(req.customsPort()) ? shipment.getOriginPort() : V.opt(req.customsPort(), "报关口岸", 100));
        d.setBrokerName(V.opt(req.brokerName(), "报关行", 100));
        d.setIncoterm(V.blank(req.incoterm()) ? shipment.getIncoterm() : V.opt(req.incoterm(), "贸易术语", 10));
        d.setOriginCountry(V.blank(req.originCountry()) ? "CN" : V.opt(req.originCountry(), "原产国", 64));
        d.setDestinationCountry(V.blank(req.destinationCountry()) ? shipment.getDestinationCountry() : V.opt(req.destinationCountry(), "目的国", 64));
        d.setCurrency(currency);
        d.setVatAmount(V.m2(req.vatAmount()));
        d.setStatus("DRAFT");
        d.setRemark(V.opt(req.remark(), "备注", 500));
        d.setCreatedBy(CurrentUser.id());

        List<CustomsItemReq> items = req.items() == null || req.items().isEmpty()
                ? buildItemsFromShipment(shipment.getId(), currency)
                : req.items();
        if (items.isEmpty()) {
            throw BizException.bad("请至少添加一条报关商品明细");
        }

        d.setTotalDeclaredValue(BigDecimal.ZERO);
        d.setDutyAmount(BigDecimal.ZERO);
        declarationMapper.insert(d);
        replaceItemsAndRecalculate(d, currency, items);
        return detail(d.getId());
    }

    @AuditLog(module = "CUSTOMS", action = "CREATE_FROM_SHIPMENT", summary = "从物流发货单一键生成报关单")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createFromShipment(CustomsFromShipmentReq req) {
        V.req(req, "请求体");
        LogisticsShipment shipment = shipmentMapper.selectById(req.shipmentId());
        if (shipment == null) throw BizException.notFound("关联物流发货单不存在");
        CurrentUser.checkWarehouse(shipment.getWarehouseId());

        String currency = V.blank(shipment.getCurrency()) ? "USD" : shipment.getCurrency();
        List<CustomsItemReq> items = buildItemsFromShipment(shipment.getId(), currency);
        CustomsReq fullReq = new CustomsReq(
                shipment.getId(),
                V.blank(req.declarationType()) ? "EXPORT" : req.declarationType(),
                V.blank(req.tradeMode()) ? "一般贸易" : req.tradeMode(),
                V.blank(req.customsPort()) ? shipment.getOriginPort() : req.customsPort(),
                req.brokerName(),
                shipment.getIncoterm(),
                "CN",
                shipment.getDestinationCountry(),
                currency,
                BigDecimal.ZERO,
                req.remark(),
                items
        );
        return create(fullReq);
    }

    @AuditLog(module = "CUSTOMS", action = "UPDATE_DECLARATION", summary = "编辑报关单")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> update(Integer id, CustomsReq req) {
        V.req(req, "请求体");
        CustomsDeclaration d = lockDeclaration(id);
        if (!"DRAFT".equals(d.getStatus()) && !"EXCEPTION".equals(d.getStatus())) {
            throw BizException.state("仅草稿或清关异常状态的报关单允许编辑");
        }
        String currency = V.blank(req.currency()) ? d.getCurrency() : req.currency().trim().toUpperCase(Locale.ROOT);
        if (!V.blank(req.declarationType())) {
            d.setDeclarationType(V.oneOf(req.declarationType().trim().toUpperCase(Locale.ROOT), "declarationType", "EXPORT", "IMPORT"));
        }
        if (!V.blank(req.tradeMode())) d.setTradeMode(V.opt(req.tradeMode(), "贸易方式", 50));
        d.setCustomsPort(V.opt(req.customsPort(), "报关口岸", 100));
        d.setBrokerName(V.opt(req.brokerName(), "报关行", 100));
        d.setIncoterm(V.opt(req.incoterm(), "贸易术语", 10));
        if (!V.blank(req.originCountry())) d.setOriginCountry(V.opt(req.originCountry(), "原产国", 64));
        d.setDestinationCountry(V.opt(req.destinationCountry(), "目的国", 64));
        d.setCurrency(currency);
        if (req.vatAmount() != null) d.setVatAmount(V.m2(req.vatAmount()));
        d.setRemark(V.opt(req.remark(), "备注", 500));

        if (req.items() != null && !req.items().isEmpty()) {
            replaceItemsAndRecalculate(d, currency, req.items());
        } else {
            declarationMapper.updateById(d);
        }
        return detail(id);
    }

    @AuditLog(module = "CUSTOMS", action = "DELETE_DECLARATION", summary = "删除报关单")
    @Transactional(rollbackFor = Exception.class)
    public void delete(Integer id) {
        CustomsDeclaration d = lockDeclaration(id);
        if (!"DRAFT".equals(d.getStatus()) && !"CANCELLED".equals(d.getStatus())) {
            throw BizException.state("仅草稿或已取消状态的报关单允许删除");
        }
        List<Map<String, Object>> atts = db.list("SELECT id, storage_path FROM customs_declaration_attachments WHERE declaration_id = ?", id);
        for (Map<String, Object> a : atts) {
            deletePhysicalFileQuietly(Db.s(a.get("storagePath")));
        }
        db.update("DELETE FROM customs_declaration_attachments WHERE declaration_id = ?", id);
        db.update("DELETE FROM customs_declaration_items WHERE declaration_id = ?", id);
        declarationMapper.deleteById(id);
    }

    @AuditLog(module = "CUSTOMS", action = "TRANSITION_CUSTOMS", summary = "变更报关清关状态")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> transitionStatus(Integer id, CustomsStatusReq req) {
        V.req(req, "请求体");
        String target = req.status().trim().toUpperCase(Locale.ROOT);
        validateStatus(target);

        CustomsDeclaration d = lockDeclaration(id);
        String current = d.getStatus();
        if (current.equals(target)) return detail(id);

        Set<String> allowed = TRANSITIONS.getOrDefault(current, Set.of());
        if (!allowed.contains(target)) {
            throw BizException.state("不允许从状态「" + STATUS_LABELS.getOrDefault(current, current) + "」流转至「" + STATUS_LABELS.getOrDefault(target, target) + "」");
        }

        d.setStatus(target);
        d.setStatusRemark(V.opt(req.statusRemark(), "状态备注", 500));
        LocalDateTime now = LocalDateTime.now();
        if ("PENDING".equals(target) && d.getSubmittedAt() == null) d.setSubmittedAt(now);
        if ("CLEARED".equals(target)) d.setClearedAt(now);
        declarationMapper.updateById(d);

        // 联动更新关联物流发货单状态并追加系统轨迹节点
        LogisticsShipment s = shipmentMapper.lockById(d.getShipmentId());
        if (s != null) {
            boolean shipmentActive = !"DELIVERED".equals(s.getStatus()) && !"CANCELLED".equals(s.getStatus());
            if (shipmentActive && ("INSPECTING".equals(target) || "EXCEPTION".equals(target))) {
                s.setStatus("CUSTOMS_HOLD");
                shipmentMapper.updateById(s);
            } else if (shipmentActive && "CLEARED".equals(target)) {
                s.setStatus("CLEARED");
                shipmentMapper.updateById(s);
            }
            String desc = "报关单 " + d.getDeclarationNo() + " 状态更新为「" + STATUS_LABELS.getOrDefault(target, target) + "」";
            if (!V.blank(req.statusRemark())) desc += "：" + req.statusRemark().trim();
            String loc = !V.blank(req.location()) ? req.location().trim() : d.getCustomsPort();
            String evCode = "CLEARED".equals(target) ? "CLEARED" : ("INSPECTING".equals(target) || "EXCEPTION".equals(target) ? "CUSTOMS_HOLD" : "CUSTOMS_" + target);
            shipmentService.appendSystemEvent(s, evCode, loc, desc);
        }
        return detail(id);
    }

    // ---------- 报关附件管理 ----------

    @AuditLog(module = "CUSTOMS", action = "UPLOAD_ATTACHMENT", summary = "上传报关单附件")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> uploadAttachment(Integer declarationId, MultipartFile file, String fileType) {
        CustomsDeclaration d = lockDeclaration(declarationId);
        if (file == null || file.isEmpty()) throw BizException.bad("请选择要上传的文件");
        if (file.getSize() > MAX_FILE_BYTES) throw BizException.bad("附件大小不能超过 10MB");

        String origName = file.getOriginalFilename() == null ? "document" : Path.of(file.getOriginalFilename()).getFileName().toString();
        origName = origName.replaceAll("[\\/:*?\"<>|]", "_");
        if (origName.length() > 180) origName = origName.substring(origName.length() - 180);

        String ext = "";
        int dot = origName.lastIndexOf('.');
        if (dot >= 0 && dot < origName.length() - 1) {
            ext = origName.substring(dot + 1).toLowerCase(Locale.ROOT);
        }
        if (!ALLOWED_EXT.contains(ext)) {
            throw BizException.bad("不支持的文件类型，仅允许：" + String.join("/", ALLOWED_EXT));
        }
        String type = V.blank(fileType) ? "OTHER" : fileType.trim().toUpperCase(Locale.ROOT);
        if (!VALID_FILE_TYPES.contains(type)) {
            throw BizException.bad("无效的附件分类：" + fileType);
        }

        String ym = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy/MM"));
        String relPath = "private/customs/" + ym + "/" + UUID.randomUUID().toString().replace("-", "") + "." + ext;
        Path root = customsUploadRoot();
        Path target = root.resolve(relPath).normalize();
        if (!target.startsWith(root)) {
            throw BizException.bad("非法存储路径");
        }
        try {
            Files.createDirectories(target.getParent());
            byte[] bytes = file.getBytes();
            FileMagicValidator.validate(ext, bytes);
            Files.write(target, bytes);
        } catch (IOException e) {
            throw new UncheckedIOException("保存报关附件失败", e);
        }

        CustomsDeclarationAttachment att = new CustomsDeclarationAttachment();
        att.setDeclarationId(d.getId());
        att.setFileName(origName);
        att.setFileType(type);
        att.setStoragePath(relPath);
        att.setFileSize(file.getSize());
        att.setMimeType(V.cut(file.getContentType(), 120));
        att.setUploadedBy(CurrentUser.id());
        attachmentMapper.insert(att);

        String downloadUrl = "/api/v1/logistics/customs/attachments/" + att.getId() + "/download";
        d.setAttachmentUrl(downloadUrl);
        d.setAttachmentName(origName);
        declarationMapper.updateById(d);

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("id", att.getId());
        res.put("declarationId", att.getDeclarationId());
        res.put("fileName", att.getFileName());
        res.put("fileType", att.getFileType());
        res.put("fileSize", att.getFileSize());
        res.put("mimeType", att.getMimeType());
        res.put("downloadUrl", downloadUrl);
        res.put("createdAt", att.getCreatedAt());
        return res;
    }

    public List<Map<String, Object>> listAttachments(Integer declarationId) {
        CustomsDeclaration d = declarationMapper.selectById(declarationId);
        if (d == null) throw BizException.notFound("报关单不存在");
        CurrentUser.checkWarehouse(d.getWarehouseId());
        List<Map<String, Object>> list = db.list(
                "SELECT id, declaration_id, file_name, file_type, file_size, mime_type, uploaded_by, created_at " +
                "FROM customs_declaration_attachments WHERE declaration_id = ? ORDER BY id DESC", declarationId
        );
        for (Map<String, Object> a : list) {
            a.put("downloadUrl", "/api/v1/logistics/customs/attachments/" + a.get("id") + "/download");
        }
        return list;
    }

    public ResponseEntity<byte[]> downloadAttachment(Integer attachmentId) {
        CustomsDeclarationAttachment att = attachmentMapper.selectById(attachmentId);
        if (att == null) throw BizException.notFound("报关附件不存在");
        CustomsDeclaration d = declarationMapper.selectById(att.getDeclarationId());
        if (d == null) throw BizException.notFound("所属报关单不存在");
        CurrentUser.checkWarehouse(d.getWarehouseId());

        Path root = customsUploadRoot();
        Path file = root.resolve(att.getStoragePath()).normalize();
        if (!file.startsWith(root) || !Files.isRegularFile(file)) {
            throw BizException.notFound("附件文件不存在或已清理");
        }
        try {
            byte[] bytes = Files.readAllBytes(file);
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
            headers.setContentDisposition(ContentDisposition.attachment().filename(att.getFileName(), StandardCharsets.UTF_8).build());
            headers.add("X-Content-Type-Options", "nosniff");
            return ResponseEntity.ok().headers(headers).body(bytes);
        } catch (IOException e) {
            throw new UncheckedIOException("读取报关附件失败", e);
        }
    }

    @AuditLog(module = "CUSTOMS", action = "DELETE_ATTACHMENT", summary = "删除报关单附件")
    @Transactional(rollbackFor = Exception.class)
    public void deleteAttachment(Integer attachmentId) {
        CustomsDeclarationAttachment att = attachmentMapper.selectById(attachmentId);
        if (att == null) throw BizException.notFound("报关附件不存在");
        CustomsDeclaration d = lockDeclaration(att.getDeclarationId());
        deletePhysicalFileQuietly(att.getStoragePath());
        attachmentMapper.deleteById(attachmentId);

        Map<String, Object> latest = db.one(
                "SELECT id, file_name FROM customs_declaration_attachments WHERE declaration_id = ? ORDER BY id DESC LIMIT 1",
                d.getId()
        );
        if (latest != null) {
            d.setAttachmentUrl("/api/v1/logistics/customs/attachments/" + latest.get("id") + "/download");
            d.setAttachmentName(Db.s(latest.get("fileName")));
        } else {
            d.setAttachmentUrl(null);
            d.setAttachmentName(null);
        }
        declarationMapper.updateById(d);
    }

    // ---------- 内部工具方法 ----------

    private CustomsDeclaration lockDeclaration(Integer id) {
        CustomsDeclaration d = declarationMapper.lockById(id);
        if (d == null) throw BizException.notFound("报关单不存在");
        CurrentUser.checkWarehouse(d.getWarehouseId());
        return d;
    }

    private List<CustomsItemReq> buildItemsFromShipment(Integer shipmentId, String defaultCurrency) {
        List<Map<String, Object>> sItems = db.list(
                "SELECT product_id, sku, product_name, hs_code, quantity, unit, unit_price, currency, origin_country " +
                "FROM logistics_shipment_items WHERE shipment_id = ? ORDER BY id ASC", shipmentId
        );
        List<CustomsItemReq> out = new ArrayList<>();
        for (Map<String, Object> it : sItems) {
            String hs = Db.s(it.get("hsCode"));
            out.add(new CustomsItemReq(
                    Db.intOrNull(it.get("productId")),
                    Db.s(it.get("sku")),
                    Db.s(it.get("productName")),
                    V.blank(hs) ? "0000000000" : hs,
                    null,
                    V.q3(Db.d(it.get("quantity"))),
                    V.blank(Db.s(it.get("unit"))) ? "件" : Db.s(it.get("unit")),
                    V.m2(Db.d(it.get("unitPrice"))),
                    V.blank(Db.s(it.get("currency"))) ? defaultCurrency : Db.s(it.get("currency")),
                    BigDecimal.ZERO,
                    V.blank(Db.s(it.get("originCountry"))) ? "CN" : Db.s(it.get("originCountry"))
            ));
        }
        return out;
    }

    private void replaceItemsAndRecalculate(CustomsDeclaration d, String defaultCurrency, List<CustomsItemReq> items) {
        db.update("DELETE FROM customs_declaration_items WHERE declaration_id = ?", d.getId());
        BigDecimal totalValue = BigDecimal.ZERO;
        BigDecimal totalDuty = BigDecimal.ZERO;
        for (CustomsItemReq req : items) {
            CustomsDeclarationItem it = new CustomsDeclarationItem();
            it.setDeclarationId(d.getId());
            it.setProductId(req.productId());
            it.setSku(V.opt(req.sku(), "SKU", 64));
            it.setProductName(V.req(req.productName(), "商品名称", 150));
            it.setHsCode(V.req(req.hsCode(), "HS编码", 32));
            it.setDeclarationElements(V.opt(req.declarationElements(), "申报要素", 500));
            BigDecimal qty = V.q3(req.quantity());
            BigDecimal price = V.m2(req.unitPrice());
            BigDecimal declared = V.m2(qty.multiply(price));
            BigDecimal rate = req.dutyRate() == null ? BigDecimal.ZERO : req.dutyRate().setScale(4, RoundingMode.HALF_UP);
            BigDecimal duty = V.m2(declared.multiply(rate));

            it.setQuantity(qty);
            it.setUnit(V.blank(req.unit()) ? "件" : V.opt(req.unit(), "单位", 20));
            it.setUnitPrice(price);
            it.setDeclaredValue(declared);
            it.setCurrency(V.blank(req.currency()) ? defaultCurrency : req.currency().trim().toUpperCase(Locale.ROOT));
            it.setDutyRate(rate);
            it.setDutyAmount(duty);
            it.setOriginCountry(V.blank(req.originCountry()) ? "CN" : V.opt(req.originCountry(), "原产国", 64));
            itemMapper.insert(it);

            totalValue = totalValue.add(declared);
            totalDuty = totalDuty.add(duty);
        }
        d.setTotalDeclaredValue(V.m2(totalValue));
        d.setDutyAmount(V.m2(totalDuty));
        declarationMapper.updateById(d);
    }

    private Path customsUploadRoot() {
        return Path.of(uploadDir).toAbsolutePath().normalize();
    }

    private void deletePhysicalFileQuietly(String relPath) {
        if (V.blank(relPath)) return;
        try {
            Path root = customsUploadRoot();
            Path target = root.resolve(relPath).normalize();
            if (target.startsWith(root)) Files.deleteIfExists(target);
        } catch (IOException ignored) {
        }
    }

    private void validateStatus(String status) {
        if (!VALID_STATUSES.contains(status)) {
            throw BizException.bad("无效的报关状态：" + status);
        }
    }
}
