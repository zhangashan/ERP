package com.smarterp.logistics.service;

import com.smarterp.audit.AuditLog;
import com.smarterp.common.*;
import com.smarterp.dto.Dtos;
import com.smarterp.logistics.dto.LogisticsDtos.*;
import com.smarterp.logistics.entity.LogisticsShipment;
import com.smarterp.logistics.entity.LogisticsShipmentItem;
import com.smarterp.logistics.entity.LogisticsTrackingEvent;
import com.smarterp.logistics.mapper.LogisticsShipmentItemMapper;
import com.smarterp.logistics.mapper.LogisticsShipmentMapper;
import com.smarterp.logistics.mapper.LogisticsTrackingEventMapper;
import com.smarterp.security.CurrentUser;
import com.smarterp.service.SalesService;
import com.smarterp.service.WarehouseService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;

/**
 * 物流发货单与物流轨迹核心服务。
 * 严格遵循销售单防重复扣库存与防重复生成应收账单原则：
 * 1) 关联已发货(SHIPPED)销售单时，仅补录物流单据并同步承运商/单号元数据，绝不再次扣减库存或生成应收；
 * 2) 关联已付款(PAID)销售单时，仅在首次确认发运且销售单仍为 PAID 状态时，委托 SalesService.ship() 执行一次原子发货（锁定库存转实扣 + 幂等维护应收），随后写入 LOGISTICS_SYNCED 标记彻底防重。
 */
@Service
@RequiredArgsConstructor
public class LogisticsShipmentService {
    private final LogisticsShipmentMapper shipmentMapper;
    private final LogisticsShipmentItemMapper itemMapper;
    private final LogisticsTrackingEventMapper trackingMapper;
    private final SalesService salesService;
    private final WarehouseService warehouseService;
    private final Db db;

    private static final String SELECT =
            "SELECT s.id, s.shipment_no, s.sales_order_id, s.sales_order_no, s.warehouse_id, w.name AS warehouse_name, " +
            "s.customer_id, s.customer_name, s.shipment_type, s.transport_mode, s.incoterm, " +
            "s.origin_port, s.destination_port, s.destination_country, s.carrier_name, s.tracking_no, " +
            "s.container_no, s.vessel_flight_no, s.consignee_name, s.consignee_phone, s.consignee_address, " +
            "s.total_packages, s.gross_weight_kg, s.net_weight_kg, s.volume_cbm, " +
            "s.freight_cost, s.insurance_cost, s.currency, s.status, " +
            "s.inventory_deduction_source, s.inventory_synced_at, " +
            "s.etd, s.atd, s.eta, s.ata, s.remark, s.created_by, s.created_at, s.updated_at, " +
            "so.status AS sales_order_status, " +
            "(SELECT COUNT(*) FROM customs_declarations cd WHERE cd.shipment_id = s.id AND cd.status <> 'CANCELLED') AS customs_count ";
    private static final String FROM =
            "FROM logistics_shipments s " +
            "JOIN warehouses w ON w.id = s.warehouse_id " +
            "LEFT JOIN sales_orders so ON so.id = s.sales_order_id";
    private static final Map<String, String> SORT = Map.of(
            "createdAt", "s.created_at",
            "shipmentNo", "s.shipment_no",
            "etd", "s.etd",
            "eta", "s.eta",
            "id", "s.id"
    );

    private static final Set<String> VALID_STATUSES = Set.of(
            "DRAFT", "BOOKED", "PICKED_UP", "IN_TRANSIT", "CUSTOMS_HOLD", "CLEARED", "DELIVERED", "CANCELLED"
    );

    private static final Map<String, Set<String>> TRANSITIONS = Map.of(
            "DRAFT", Set.of("BOOKED", "PICKED_UP", "IN_TRANSIT", "CANCELLED"),
            "BOOKED", Set.of("PICKED_UP", "IN_TRANSIT", "CANCELLED"),
            "PICKED_UP", Set.of("IN_TRANSIT", "CUSTOMS_HOLD", "CLEARED", "DELIVERED", "CANCELLED"),
            "IN_TRANSIT", Set.of("CUSTOMS_HOLD", "CLEARED", "DELIVERED"),
            "CUSTOMS_HOLD", Set.of("IN_TRANSIT", "CLEARED", "DELIVERED"),
            "CLEARED", Set.of("IN_TRANSIT", "DELIVERED"),
            "DELIVERED", Set.of(),
            "CANCELLED", Set.of()
    );

    private static final Set<String> DISPATCH_STATUSES = Set.of("PICKED_UP", "IN_TRANSIT", "CLEARED", "DELIVERED");

    private static final Set<String> VALID_INCOTERMS = Set.of(
            "EXW", "FCA", "FAS", "FOB", "CFR", "CIF", "CPT", "CIP", "DAP", "DPU", "DDP"
    );

    private static final Map<String, String> STATUS_LABELS = Map.of(
            "DRAFT", "草稿",
            "BOOKED", "已订舱",
            "PICKED_UP", "已揽收",
            "IN_TRANSIT", "运输中",
            "CUSTOMS_HOLD", "海关查验/扣留",
            "CLEARED", "已清关",
            "DELIVERED", "已签收",
            "CANCELLED", "已取消"
    );

    private static final List<IncotermOption> INCOTERMS = List.of(
            new IncotermOption("EXW", "工厂交货", "Ex Works", "任何运输方式", "卖方工厂/仓库交货即转移风险", "买方承担全部运输、出口报关及进口费用"),
            new IncotermOption("FCA", "货交承运人", "Free Carrier", "任何运输方式", "货物交付买方指定承运人时转移", "卖方负责出口清关与交至承运人，买方承担主运费"),
            new IncotermOption("FAS", "船边交货", "Free Alongside Ship", "海运/内河水运", "货物置放于装运港船边时转移", "卖方负责出口清关，买方承担装船及海运费"),
            new IncotermOption("FOB", "装运港船上交货", "Free On Board", "海运/内河水运", "货物越过装运港船舷/装上船时转移", "卖方承担装船前费用及出口报关，买方承担海运费与保险"),
            new IncotermOption("CFR", "成本加运费", "Cost and Freight", "海运/内河水运", "装运港装上船时风险即转移给买方", "卖方支付至目的港运费，买方自理运输保险"),
            new IncotermOption("CIF", "成本、保险费加运费", "Cost, Insurance and Freight", "海运/内河水运", "装运港装上船时风险转移给买方", "卖方承担至目的港运费及最低险别保险费"),
            new IncotermOption("CPT", "运费付至", "Carriage Paid To", "任何运输方式", "货物交付首程承运人时转移", "卖方支付至指定目的地运费，买方承担保险与进口清关"),
            new IncotermOption("CIP", "运费和保险费付至", "Carriage and Insurance Paid To", "任何运输方式", "货物交付首程承运人时转移", "卖方支付至目的地运费及一切险(ICC A)保险"),
            new IncotermOption("DAP", "目的地交货", "Delivered at Place", "任何运输方式", "指定目的地运输工具上交货时转移", "卖方承担运至目的地全部费用，买方负责卸货与进口清关"),
            new IncotermOption("DPU", "卸货地交货", "Delivered at Place Unloaded", "任何运输方式", "指定目的地卸货完成后转移", "卖方承担运输及目的地卸货费用，买方负责进口清关"),
            new IncotermOption("DDP", "完税后交货", "Delivered Duty Paid", "任何运输方式", "指定目的地交货时转移", "卖方承担全部运费、保险及进出口关税/清关费用")
    );

    public List<IncotermOption> listIncoterms() {
        return INCOTERMS;
    }

    public PageResult<Map<String, Object>> list(String keyword, String status, String shipmentType,
                                                String transportMode, Integer warehouseId,
                                                String startDate, String endDate, PageQuery q) {
        q.normalize(10);
        if (!V.blank(status)) validateStatus(status);
        if (!V.blank(shipmentType)) V.oneOf(shipmentType, "shipmentType", "DOMESTIC", "INTERNATIONAL");
        if (!V.blank(transportMode)) V.oneOf(transportMode, "transportMode", "SEA", "AIR", "EXPRESS", "RAIL", "TRUCK");

        Db.Where w = CurrentUser.scope(
                new Db.Where()
                        .eq("s.status", status)
                        .eq("s.shipment_type", shipmentType)
                        .eq("s.transport_mode", transportMode)
                        .range("s.created_at", startDate, endDate),
                "s.warehouse_id", warehouseId
        );
        if (!V.blank(keyword)) {
            w.likeAny(keyword, "s.shipment_no", "s.sales_order_no", "s.tracking_no", "s.customer_name", "s.carrier_name", "s.container_no");
        }
        PageResult<Map<String, Object>> page = db.page(SELECT, FROM, w, q.orderBy(SORT, "s.created_at DESC, s.id DESC"), q);

        // 汇总统计（受同一权限与筛选范围约束）
        Map<String, Object> summary = db.one(
                "SELECT COUNT(*) AS total_count, " +
                "SUM(CASE WHEN s.status IN ('PICKED_UP','IN_TRANSIT') THEN 1 ELSE 0 END) AS in_transit_count, " +
                "SUM(CASE WHEN s.status = 'CUSTOMS_HOLD' THEN 1 ELSE 0 END) AS customs_hold_count, " +
                "SUM(CASE WHEN s.status = 'DELIVERED' THEN 1 ELSE 0 END) AS delivered_count " +
                FROM + w.sql(),
                w.args()
        );
        return page.withSummary(summary);
    }

    public Map<String, Object> detail(Integer id) {
        Map<String, Object> s = db.one(SELECT + FROM + " WHERE s.id = ?", id);
        if (s == null) throw BizException.notFound("物流发货单不存在");
        CurrentUser.checkWarehouse(Db.i(s.get("warehouseId")));

        List<Map<String, Object>> items = db.list(
                "SELECT * FROM logistics_shipment_items WHERE shipment_id = ? ORDER BY id ASC", id
        );
        List<Map<String, Object>> events = db.list(
                "SELECT * FROM logistics_tracking_events WHERE shipment_id = ? ORDER BY event_time DESC, id DESC", id
        );
        List<Map<String, Object>> customs = db.list(
                "SELECT id, declaration_no, declaration_type, customs_port, status, total_declared_value, currency, submitted_at, cleared_at " +
                "FROM customs_declarations WHERE shipment_id = ? ORDER BY id DESC", id
        );

        s.put("items", items);
        s.put("trackingEvents", events);
        s.put("customsDeclarations", customs);
        s.put("inventorySyncNotice", describeInventorySync(Db.s(s.get("inventoryDeductionSource")), Db.s(s.get("salesOrderNo"))));
        return s;
    }

    /**
     * 查询可用于生成物流发货单的销售单（仅 PAID / SHIPPED 状态，且受当前用户仓库范围约束）。
     */
    public List<Map<String, Object>> listEligibleSales(String keyword, Integer warehouseId) {
        Db.Where w = CurrentUser.scope(
                new Db.Where().and("o.status IN ('PAID', 'SHIPPED')"),
                "o.warehouse_id", warehouseId
        );
        if (!V.blank(keyword)) {
            w.likeAny(keyword, "o.order_no", "o.customer_name", "o.tracking_no");
        }
        String sql =
                "SELECT o.id, o.order_no, o.customer_id, o.customer_name, o.warehouse_id, w.name AS warehouse_name, " +
                "o.total_amount, o.status, o.carrier, o.tracking_no, o.paid_at, o.shipped_at, o.created_at, " +
                "(SELECT ls.id FROM logistics_shipments ls WHERE ls.sales_order_id = o.id AND ls.status <> 'CANCELLED' ORDER BY ls.id DESC LIMIT 1) AS existing_shipment_id, " +
                "(SELECT ls.shipment_no FROM logistics_shipments ls WHERE ls.sales_order_id = o.id AND ls.status <> 'CANCELLED' ORDER BY ls.id DESC LIMIT 1) AS existing_shipment_no " +
                "FROM sales_orders o JOIN warehouses w ON w.id = o.warehouse_id" +
                w.sql() + " ORDER BY o.created_at DESC, o.id DESC LIMIT 100";
        List<Map<String, Object>> rows = db.list(sql, w.args());
        for (Map<String, Object> row : rows) {
            boolean shipped = "SHIPPED".equals(row.get("status"));
            boolean hasExisting = row.get("existingShipmentId") != null;
            row.put("inventoryAlreadyDeducted", shipped);
            row.put("canCreateShipment", !hasExisting);
            row.put("syncHint", shipped
                    ? "销售单已发货（库存已扣减、应收已生成）：仅补录物流与报关单，不会重复扣库存或重复生成应收"
                    : "销售单已付款待发货（库存已锁定）：首次发运时将自动联动销售单发货并扣减锁定库存，绝不重复扣减");
        }
        return rows;
    }

    @AuditLog(module = "LOGISTICS", action = "CREATE_SHIPMENT", summary = "新建物流发货单")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(ShipmentReq req) {
        V.req(req, "请求体");
        warehouseService.require(req.warehouseId());

        String shipmentType = normalizeShipmentType(req.shipmentType());
        String transportMode = normalizeTransportMode(req.transportMode());
        String incoterm = normalizeIncoterm(req.incoterm());
        String currency = normalizeCurrency(req.currency());

        LogisticsShipment s = new LogisticsShipment();
        s.setShipmentNo(V.orderNo("SHP"));
        s.setWarehouseId(req.warehouseId());
        s.setCustomerId(req.customerId());
        s.setCustomerName(V.opt(req.customerName(), "客户名称", 100));
        s.setShipmentType(shipmentType);
        s.setTransportMode(transportMode);
        s.setIncoterm(incoterm);
        s.setOriginPort(V.opt(req.originPort(), "起运港", 100));
        s.setDestinationPort(V.opt(req.destinationPort(), "目的港", 100));
        s.setDestinationCountry(V.opt(req.destinationCountry(), "目的国", 80));
        s.setCarrierName(V.opt(req.carrierName(), "承运商", 100));
        s.setTrackingNo(V.opt(req.trackingNo(), "运单号", 100));
        s.setContainerNo(V.opt(req.containerNo(), "集装箱号", 60));
        s.setVesselFlightNo(V.opt(req.vesselFlightNo(), "船名航次/航班号", 80));
        s.setConsigneeName(V.opt(req.consigneeName(), "收货人", 100));
        s.setConsigneePhone(V.opt(req.consigneePhone(), "收货人电话", 50));
        s.setConsigneeAddress(V.opt(req.consigneeAddress(), "收货人地址", 300));
        s.setFreightCost(V.m2(req.freightCost()));
        s.setInsuranceCost(V.m2(req.insuranceCost()));
        s.setCurrency(currency);
        s.setEtd(req.etd());
        s.setEta(req.eta());
        s.setRemark(V.opt(req.remark(), "备注", 500));
        s.setStatus("DRAFT");
        s.setInventoryDeductionSource("NONE");
        s.setCreatedBy(CurrentUser.id());

        List<ShipmentItemReq> itemsToSave = req.items() == null ? List.of() : req.items();

        // 若关联了销售单，执行严格的销售单防重校验与安全衔接
        if (req.salesOrderId() != null) {
            Map<String, Object> so = lockAndValidateSalesOrder(req.salesOrderId(), req.warehouseId());
            s.setSalesOrderId(req.salesOrderId());
            s.setSalesOrderNo(Db.s(so.get("orderNo")));
            if (s.getCustomerId() == null) s.setCustomerId(Db.intOrNull(so.get("customerId")));
            if (V.blank(s.getCustomerName())) s.setCustomerName(Db.s(so.get("customerName")));
            if (V.blank(s.getConsigneeName())) s.setConsigneeName(Db.s(so.get("customerName")));
            if (V.blank(s.getCarrierName())) s.setCarrierName(Db.s(so.get("carrier")));
            if (V.blank(s.getTrackingNo())) s.setTrackingNo(Db.s(so.get("trackingNo")));

            if (itemsToSave.isEmpty()) {
                itemsToSave = loadDefaultItemsFromSalesOrder(req.salesOrderId(), currency);
            }
            applyInitialSalesOrderSync(s, so, Boolean.TRUE.equals(req.autoShipSalesOrder()));
        }

        applyAggregates(s, req.totalPackages(), req.grossWeightKg(), req.netWeightKg(), req.volumeCbm(), itemsToSave);
        shipmentMapper.insert(s);
        replaceItems(s.getId(), currency, itemsToSave);

        String initDesc = s.getSalesOrderNo() != null
                ? "创建物流发货单（关联销售单 " + s.getSalesOrderNo() + "，" + describeInventorySync(s.getInventoryDeductionSource(), s.getSalesOrderNo()) + "）"
                : "创建物流发货单";
        appendSystemEvent(s, s.getStatus(), s.getOriginPort(), initDesc);
        return detail(s.getId());
    }

    @AuditLog(module = "LOGISTICS", action = "CREATE_FROM_SALES", summary = "从销售单生成物流发货单")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createFromSalesOrder(ShipmentFromSalesReq req) {
        V.req(req, "请求体");
        Map<String, Object> so = db.one("SELECT id, warehouse_id, customer_id, customer_name, carrier, tracking_no FROM sales_orders WHERE id = ?", req.salesOrderId());
        if (so == null) throw BizException.notFound("销售单不存在");
        Integer whId = Db.i(so.get("warehouseId"));
        CurrentUser.checkWarehouse(whId);

        ShipmentReq fullReq = new ShipmentReq(
                req.salesOrderId(),
                whId,
                Db.intOrNull(so.get("customerId")),
                Db.s(so.get("customerName")),
                req.shipmentType(),
                req.transportMode(),
                req.incoterm(),
                req.originPort(),
                req.destinationPort(),
                req.destinationCountry(),
                V.blank(req.carrierName()) ? Db.s(so.get("carrier")) : req.carrierName(),
                V.blank(req.trackingNo()) ? Db.s(so.get("trackingNo")) : req.trackingNo(),
                req.containerNo(),
                req.vesselFlightNo(),
                V.blank(req.consigneeName()) ? Db.s(so.get("customerName")) : req.consigneeName(),
                req.consigneePhone(),
                req.consigneeAddress(),
                null, null, null, null,
                req.freightCost(),
                req.insuranceCost(),
                req.currency(),
                req.etd(),
                req.eta(),
                req.remark(),
                req.autoShipSalesOrder(),
                List.of()
        );
        return create(fullReq);
    }

    @AuditLog(module = "LOGISTICS", action = "UPDATE_SHIPMENT", summary = "编辑物流发货单")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> update(Integer id, ShipmentReq req) {
        V.req(req, "请求体");
        LogisticsShipment s = lockShipment(id);
        if ("DELIVERED".equals(s.getStatus()) || "CANCELLED".equals(s.getStatus())) {
            throw BizException.state("已签收或已取消的物流发货单不允许修改");
        }
        if (req.warehouseId() != null && !req.warehouseId().equals(s.getWarehouseId())) {
            if (s.getSalesOrderId() != null) {
                throw BizException.bad("已关联销售单的发货单不允许变更发货仓库");
            }
            warehouseService.require(req.warehouseId());
            s.setWarehouseId(req.warehouseId());
        }

        String currency = normalizeCurrency(V.blank(req.currency()) ? s.getCurrency() : req.currency());
        if (!V.blank(req.shipmentType())) s.setShipmentType(normalizeShipmentType(req.shipmentType()));
        if (!V.blank(req.transportMode())) s.setTransportMode(normalizeTransportMode(req.transportMode()));
        s.setIncoterm(normalizeIncoterm(req.incoterm()));
        if (req.customerId() != null) s.setCustomerId(req.customerId());
        if (req.customerName() != null) s.setCustomerName(V.opt(req.customerName(), "客户名称", 100));
        s.setOriginPort(V.opt(req.originPort(), "起运港", 100));
        s.setDestinationPort(V.opt(req.destinationPort(), "目的港", 100));
        s.setDestinationCountry(V.opt(req.destinationCountry(), "目的国", 80));
        s.setCarrierName(V.opt(req.carrierName(), "承运商", 100));
        s.setTrackingNo(V.opt(req.trackingNo(), "运单号", 100));
        s.setContainerNo(V.opt(req.containerNo(), "集装箱号", 60));
        s.setVesselFlightNo(V.opt(req.vesselFlightNo(), "船名航次/航班号", 80));
        s.setConsigneeName(V.opt(req.consigneeName(), "收货人", 100));
        s.setConsigneePhone(V.opt(req.consigneePhone(), "收货人电话", 50));
        s.setConsigneeAddress(V.opt(req.consigneeAddress(), "收货人地址", 300));
        if (req.freightCost() != null) s.setFreightCost(V.m2(req.freightCost()));
        if (req.insuranceCost() != null) s.setInsuranceCost(V.m2(req.insuranceCost()));
        s.setCurrency(currency);
        s.setEtd(req.etd());
        s.setEta(req.eta());
        s.setRemark(V.opt(req.remark(), "备注", 500));

        if (req.items() != null) {
            applyAggregates(s, req.totalPackages(), req.grossWeightKg(), req.netWeightKg(), req.volumeCbm(), req.items());
            replaceItems(s.getId(), currency, req.items());
        } else {
            if (req.totalPackages() != null) s.setTotalPackages(req.totalPackages());
            if (req.grossWeightKg() != null) s.setGrossWeightKg(V.q3(req.grossWeightKg()));
            if (req.netWeightKg() != null) s.setNetWeightKg(V.q3(req.netWeightKg()));
            if (req.volumeCbm() != null) s.setVolumeCbm(req.volumeCbm().setScale(4, RoundingMode.HALF_UP));
        }

        shipmentMapper.updateById(s);

        // 仅同步承运商/单号元数据回写销售单（绝不触碰库存或应收）
        if (s.getSalesOrderId() != null) {
            syncSalesOrderLogisticsMeta(s.getSalesOrderId(), s.getCarrierName(), s.getTrackingNo());
        }
        return detail(s.getId());
    }

    @AuditLog(module = "LOGISTICS", action = "DELETE_SHIPMENT", summary = "删除物流发货单")
    @Transactional(rollbackFor = Exception.class)
    public void delete(Integer id) {
        LogisticsShipment s = lockShipment(id);
        if (!"DRAFT".equals(s.getStatus()) && !"CANCELLED".equals(s.getStatus())) {
            throw BizException.state("仅草稿或已取消状态的发货单允许删除");
        }
        if ("LOGISTICS_SYNCED".equals(s.getInventoryDeductionSource())) {
            throw BizException.state("该发货单已触发销售单发货扣减，禁止删除");
        }
        if (db.exists("SELECT COUNT(*) FROM customs_declarations WHERE shipment_id = ?", id)) {
            throw BizException.ref("该发货单存在关联报关单，请先删除报关单");
        }
        db.update("DELETE FROM logistics_tracking_events WHERE shipment_id = ?", id);
        db.update("DELETE FROM logistics_shipment_items WHERE shipment_id = ?", id);
        shipmentMapper.deleteById(id);
    }

    @AuditLog(module = "LOGISTICS", action = "TRANSITION_SHIPMENT", summary = "变更物流发货单状态")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> transitionStatus(Integer id, ShipmentStatusReq req) {
        V.req(req, "请求体");
        String target = req.status().trim().toUpperCase(Locale.ROOT);
        validateStatus(target);

        LogisticsShipment s = lockShipment(id);
        String current = s.getStatus();
        if (current.equals(target)) {
            return detail(id);
        }
        Set<String> allowed = TRANSITIONS.getOrDefault(current, Set.of());
        if (!allowed.contains(target)) {
            throw BizException.state("不允许从状态「" + STATUS_LABELS.getOrDefault(current, current) + "」流转至「" + STATUS_LABELS.getOrDefault(target, target) + "」");
        }

        // 当流转到发运/运输/签收阶段，且关联销售单尚未记录库存同步时，执行安全衔接（防重复扣库存与防重复应收）
        if (DISPATCH_STATUSES.contains(target) && s.getSalesOrderId() != null && "NONE".equals(s.getInventoryDeductionSource())) {
            ensureSalesOrderDispatchedSafely(s);
        }

        s.setStatus(target);
        LocalDateTime now = LocalDateTime.now();
        if (("PICKED_UP".equals(target) || "IN_TRANSIT".equals(target)) && s.getAtd() == null) {
            s.setAtd(now);
        }
        if ("DELIVERED".equals(target) && s.getAta() == null) {
            s.setAta(now);
        }
        shipmentMapper.updateById(s);

        String desc = "运单状态变更为「" + STATUS_LABELS.getOrDefault(target, target) + "」";
        if (!V.blank(req.remark())) desc += "：" + req.remark().trim();
        appendSystemEvent(s, target, V.blank(req.location()) ? s.getOriginPort() : req.location().trim(), desc);
        return detail(id);
    }

    /**
     * 生成 A4 装箱单（PACKING_LIST）与商业发票（COMMERCIAL_INVOICE）打印数据。
     */
    public Map<String, Object> getPrintDocument(Integer id, String docType) {
        String type = V.blank(docType) ? "PACKING_LIST" : V.oneOf(docType.toUpperCase(Locale.ROOT), "docType", "PACKING_LIST", "COMMERCIAL_INVOICE");
        Map<String, Object> detail = detail(id);

        Map<String, Object> seller = new LinkedHashMap<>();
        Map<String, Object> siteNameRow = db.one("SELECT setting_value FROM system_settings WHERE setting_key = 'site_name' LIMIT 1");
        String companyName = siteNameRow != null && !V.blank(Db.s(siteNameRow.get("settingValue")))
                ? Db.s(siteNameRow.get("settingValue"))
                : "Smart ERP International Trading Co., Ltd.";
        seller.put("companyName", companyName);
        seller.put("companyNameEn", "SMART ERP INTERNATIONAL TRADING CO., LTD.");
        seller.put("address", "Shenzhen Hi-Tech Industrial Park, Guangdong, P.R. China");
        seller.put("phone", "+86-755-8888-0000");

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) detail.get("items");
        BigDecimal totalQty = BigDecimal.ZERO;
        BigDecimal totalAmount = BigDecimal.ZERO;
        BigDecimal totalGross = BigDecimal.ZERO;
        BigDecimal totalNet = BigDecimal.ZERO;
        BigDecimal totalVolume = BigDecimal.ZERO;
        int totalPackages = 0;

        for (Map<String, Object> it : items) {
            totalQty = totalQty.add(Db.d(it.get("quantity")));
            totalAmount = totalAmount.add(Db.d(it.get("totalAmount")));
            totalGross = totalGross.add(Db.d(it.get("grossWeightKg")));
            totalNet = totalNet.add(Db.d(it.get("netWeightKg")));
            totalVolume = totalVolume.add(Db.d(it.get("volumeCbm")));
            totalPackages += Db.i(it.get("packageCount"));
        }

        BigDecimal freight = Db.d(detail.get("freightCost"));
        BigDecimal insurance = Db.d(detail.get("insuranceCost"));

        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("totalQuantity", V.q3(totalQty));
        totals.put("totalPackages", totalPackages > 0 ? totalPackages : Db.i(detail.get("totalPackages")));
        totals.put("totalGrossWeightKg", V.q3(totalGross.compareTo(BigDecimal.ZERO) > 0 ? totalGross : Db.d(detail.get("grossWeightKg"))));
        totals.put("totalNetWeightKg", V.q3(totalNet.compareTo(BigDecimal.ZERO) > 0 ? totalNet : Db.d(detail.get("netWeightKg"))));
        totals.put("totalVolumeCbm", (totalVolume.compareTo(BigDecimal.ZERO) > 0 ? totalVolume : Db.d(detail.get("volumeCbm"))).setScale(4, RoundingMode.HALF_UP));
        totals.put("goodsAmount", V.m2(totalAmount));
        totals.put("freightCost", V.m2(freight));
        totals.put("insuranceCost", V.m2(insurance));
        totals.put("grandTotal", V.m2(totalAmount.add(freight).add(insurance)));

        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("docType", type);
        doc.put("docNo", ("COMMERCIAL_INVOICE".equals(type) ? "INV-" : "PL-") + detail.get("shipmentNo"));
        doc.put("issueDate", LocalDateTime.now().toLocalDate().toString());
        doc.put("seller", seller);
        doc.put("shipment", detail);
        doc.put("items", items);
        doc.put("totals", totals);
        return doc;
    }

    /**
     * 按运单ID、发货单号、承运单号或销售单号查询完整物流轨迹。
     */
    public Map<String, Object> queryTracking(Integer shipmentId, String shipmentNo, String trackingNo, String salesOrderNo) {
        Map<String, Object> shipment = null;
        if (shipmentId != null) {
            shipment = db.one(SELECT + FROM + " WHERE s.id = ?", shipmentId);
        } else if (!V.blank(shipmentNo)) {
            shipment = db.one(SELECT + FROM + " WHERE s.shipment_no = ? LIMIT 1", shipmentNo.trim());
        } else if (!V.blank(trackingNo)) {
            shipment = db.one(SELECT + FROM + " WHERE s.tracking_no = ? ORDER BY s.id DESC LIMIT 1", trackingNo.trim());
        } else if (!V.blank(salesOrderNo)) {
            shipment = db.one(SELECT + FROM + " WHERE s.sales_order_no = ? ORDER BY s.id DESC LIMIT 1", salesOrderNo.trim());
        } else {
            throw BizException.bad("请提供发货单ID、发货单号、承运单号或销售单号");
        }
        if (shipment == null) throw BizException.notFound("未找到匹配的物流发货单");
        CurrentUser.checkWarehouse(Db.i(shipment.get("warehouseId")));

        Integer sid = Db.i(shipment.get("id"));
        List<Map<String, Object>> events = db.list(
                "SELECT * FROM logistics_tracking_events WHERE shipment_id = ? ORDER BY event_time DESC, id DESC", sid
        );
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("shipment", shipment);
        res.put("events", events);
        return res;
    }

    @AuditLog(module = "LOGISTICS", action = "ADD_TRACKING", summary = "新增物流轨迹节点")
    @Transactional(rollbackFor = Exception.class)
    public LogisticsTrackingEvent addTrackingEvent(Integer shipmentId, TrackingEventReq req) {
        V.req(req, "请求体");
        LogisticsShipment s = lockShipment(shipmentId);

        String code = V.req(req.statusCode(), "状态码", 32).toUpperCase(Locale.ROOT);
        LogisticsTrackingEvent ev = new LogisticsTrackingEvent();
        ev.setShipmentId(s.getId());
        ev.setTrackingNo(s.getTrackingNo());
        ev.setEventTime(req.eventTime() != null ? req.eventTime() : LocalDateTime.now());
        ev.setLocation(V.opt(req.location(), "地点", 120));
        ev.setStatusCode(code);
        ev.setDescription(V.req(req.description(), "轨迹描述", 500));
        ev.setSource("MANUAL");
        ev.setOperator(CurrentUser.get().displayName());
        trackingMapper.insert(ev);

        if (Boolean.TRUE.equals(req.syncShipmentStatus()) && VALID_STATUSES.contains(code)
                && TRANSITIONS.getOrDefault(s.getStatus(), Set.of()).contains(code)) {
            if (DISPATCH_STATUSES.contains(code) && s.getSalesOrderId() != null && "NONE".equals(s.getInventoryDeductionSource())) {
                ensureSalesOrderDispatchedSafely(s);
            }
            s.setStatus(code);
            if (("PICKED_UP".equals(code) || "IN_TRANSIT".equals(code)) && s.getAtd() == null) s.setAtd(ev.getEventTime());
            if ("DELIVERED".equals(code) && s.getAta() == null) s.setAta(ev.getEventTime());
            shipmentMapper.updateById(s);
        }
        return ev;
    }

    @AuditLog(module = "LOGISTICS", action = "DELETE_TRACKING", summary = "删除物流轨迹节点")
    @Transactional(rollbackFor = Exception.class)
    public void deleteTrackingEvent(Integer eventId) {
        LogisticsTrackingEvent ev = trackingMapper.selectById(eventId);
        if (ev == null) throw BizException.notFound("轨迹节点不存在");
        LogisticsShipment s = lockShipment(ev.getShipmentId());
        if ("SYSTEM".equals(ev.getSource())) {
            throw BizException.state("系统自动生成的审计轨迹节点禁止删除");
        }
        trackingMapper.deleteById(eventId);
    }

    // ---------- 内部防重衔接与工具方法 ----------

    private LogisticsShipment lockShipment(Integer id) {
        LogisticsShipment s = shipmentMapper.lockById(id);
        if (s == null) throw BizException.notFound("物流发货单不存在");
        CurrentUser.checkWarehouse(s.getWarehouseId());
        return s;
    }

    private Map<String, Object> lockAndValidateSalesOrder(Integer salesOrderId, Integer warehouseId) {
        Map<String, Object> so = db.one(
                "SELECT id, order_no, warehouse_id, customer_id, customer_name, total_amount, status, carrier, tracking_no, shipped_at " +
                "FROM sales_orders WHERE id = ? FOR UPDATE", salesOrderId
        );
        if (so == null) throw BizException.notFound("关联销售单不存在");
        Integer soWh = Db.i(so.get("warehouseId"));
        CurrentUser.checkWarehouse(soWh);
        if (!soWh.equals(warehouseId)) {
            throw BizException.bad("发货仓库必须与关联销售单仓库一致");
        }
        String soStatus = Db.s(so.get("status"));
        if (!"PAID".equals(soStatus) && !"SHIPPED".equals(soStatus)) {
            throw BizException.state("仅已付款(PAID)或已发货(SHIPPED)的销售单可生成物流发货单，当前状态：" + soStatus);
        }
        if (db.exists("SELECT COUNT(*) FROM logistics_shipments WHERE sales_order_id = ? AND status <> 'CANCELLED'", salesOrderId)) {
            throw BizException.state("该销售单已存在有效物流发货单，禁止重复建单造成超发");
        }
        return so;
    }

    private void applyInitialSalesOrderSync(LogisticsShipment s, Map<String, Object> so, boolean autoShipSalesOrder) {
        String soStatus = Db.s(so.get("status"));
        if ("SHIPPED".equals(soStatus)) {
            // 销售单已完成发货：库存已扣减、应收已生成，绝不重复扣减库存或重复生成应收！
            s.setInventoryDeductionSource("SALES_ORDER_EXISTING");
            s.setInventorySyncedAt(Db.t(so.get("shippedAt")) != null ? Db.t(so.get("shippedAt")) : LocalDateTime.now());
            syncSalesOrderLogisticsMeta(s.getSalesOrderId(), s.getCarrierName(), s.getTrackingNo());
        } else if ("PAID".equals(soStatus) && autoShipSalesOrder) {
            // 销售单已付款未发货且用户显式勾选立即发运：委托 SalesService.ship() 执行唯一一次原子发货
            salesService.ship(s.getSalesOrderId(), new Dtos.ShipReq(
                    V.cut(s.getCarrierName(), 64),
                    V.cut(s.getTrackingNo(), 64)
            ));
            s.setInventoryDeductionSource("LOGISTICS_SYNCED");
            s.setInventorySyncedAt(LocalDateTime.now());
            s.setStatus("PICKED_UP");
            s.setAtd(LocalDateTime.now());
        } else {
            // 销售单已付款，物流单先存为草稿，待发运状态流转时再安全联动
            s.setInventoryDeductionSource("NONE");
            syncSalesOrderLogisticsMeta(s.getSalesOrderId(), s.getCarrierName(), s.getTrackingNo());
        }
    }

    private void ensureSalesOrderDispatchedSafely(LogisticsShipment s) {
        Map<String, Object> so = db.one("SELECT id, status, shipped_at FROM sales_orders WHERE id = ? FOR UPDATE", s.getSalesOrderId());
        if (so == null) return;
        String soStatus = Db.s(so.get("status"));
        if ("SHIPPED".equals(soStatus)) {
            // 并发或销售单页面已先发货：直接标记为 SALES_ORDER_EXISTING，绝不重复扣库存
            s.setInventoryDeductionSource("SALES_ORDER_EXISTING");
            s.setInventorySyncedAt(Db.t(so.get("shippedAt")) != null ? Db.t(so.get("shippedAt")) : LocalDateTime.now());
            syncSalesOrderLogisticsMeta(s.getSalesOrderId(), s.getCarrierName(), s.getTrackingNo());
        } else if ("PAID".equals(soStatus)) {
            salesService.ship(s.getSalesOrderId(), new Dtos.ShipReq(
                    V.cut(s.getCarrierName(), 64),
                    V.cut(s.getTrackingNo(), 64)
            ));
            s.setInventoryDeductionSource("LOGISTICS_SYNCED");
            s.setInventorySyncedAt(LocalDateTime.now());
        } else if ("CANCELLED".equals(soStatus)) {
            throw BizException.state("关联销售单已取消，无法继续发运");
        }
    }

    private void syncSalesOrderLogisticsMeta(Integer salesOrderId, String carrier, String trackingNo) {
        if (V.blank(carrier) && V.blank(trackingNo)) return;
        db.update(
                "UPDATE sales_orders SET carrier = COALESCE(?, carrier), tracking_no = COALESCE(?, tracking_no) WHERE id = ?",
                V.blank(carrier) ? null : V.cut(carrier, 64),
                V.blank(trackingNo) ? null : V.cut(trackingNo, 64),
                salesOrderId
        );
    }

    private List<ShipmentItemReq> loadDefaultItemsFromSalesOrder(Integer salesOrderId, String currency) {
        List<Map<String, Object>> soItems = db.list(
                "SELECT x.id, x.product_id, p.sku, p.name AS product_name, p.unit, x.quantity, x.unit_price " +
                "FROM sales_order_items x JOIN products p ON p.id = x.product_id WHERE x.sales_order_id = ? ORDER BY x.id ASC",
                salesOrderId
        );
        List<ShipmentItemReq> list = new ArrayList<>();
        int idx = 1;
        for (Map<String, Object> it : soItems) {
            list.add(new ShipmentItemReq(
                    Db.i(it.get("id")),
                    Db.i(it.get("productId")),
                    Db.s(it.get("sku")),
                    Db.s(it.get("productName")),
                    null,
                    null,
                    V.q3(Db.d(it.get("quantity"))),
                    V.blank(Db.s(it.get("unit"))) ? "件" : Db.s(it.get("unit")),
                    V.m2(Db.d(it.get("unitPrice"))),
                    currency,
                    String.format("CTN-%03d", idx++),
                    1,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    "CN"
            ));
        }
        return list;
    }

    private void applyAggregates(LogisticsShipment s, Integer manualPkgs, BigDecimal manualGross,
                                 BigDecimal manualNet, BigDecimal manualVol, List<ShipmentItemReq> items) {
        int sumPkgs = 0;
        BigDecimal sumGross = BigDecimal.ZERO;
        BigDecimal sumNet = BigDecimal.ZERO;
        BigDecimal sumVol = BigDecimal.ZERO;
        for (ShipmentItemReq it : items) {
            int pkg = it.packageCount() == null ? 1 : it.packageCount();
            sumPkgs += pkg;
            BigDecimal g = it.grossWeightKg() != null ? it.grossWeightKg()
                    : (it.unitWeightKg() != null ? it.unitWeightKg().multiply(BigDecimal.valueOf(Math.max(pkg, 1))) : BigDecimal.ZERO);
            BigDecimal n = it.netWeightKg() != null ? it.netWeightKg() : g;
            sumGross = sumGross.add(g);
            sumNet = sumNet.add(n);
            if (it.volumeCbm() != null) sumVol = sumVol.add(it.volumeCbm());
        }
        s.setTotalPackages(manualPkgs != null && manualPkgs > 0 ? manualPkgs : sumPkgs);
        s.setGrossWeightKg(V.q3(manualGross != null && manualGross.compareTo(BigDecimal.ZERO) > 0 ? manualGross : sumGross));
        s.setNetWeightKg(V.q3(manualNet != null && manualNet.compareTo(BigDecimal.ZERO) > 0 ? manualNet : sumNet));
        BigDecimal v = manualVol != null && manualVol.compareTo(BigDecimal.ZERO) > 0 ? manualVol : sumVol;
        s.setVolumeCbm(v.setScale(4, RoundingMode.HALF_UP));
    }

    private void replaceItems(Integer shipmentId, String defaultCurrency, List<ShipmentItemReq> items) {
        db.update("DELETE FROM logistics_shipment_items WHERE shipment_id = ?", shipmentId);
        for (ShipmentItemReq req : items) {
            LogisticsShipmentItem it = new LogisticsShipmentItem();
            it.setShipmentId(shipmentId);
            it.setSalesOrderItemId(req.salesOrderItemId());
            it.setProductId(req.productId());
            it.setSku(V.opt(req.sku(), "SKU", 64));
            it.setProductName(V.req(req.productName(), "商品名称", 150));
            it.setProductNameEn(V.opt(req.productNameEn(), "商品英文名", 150));
            it.setHsCode(V.opt(req.hsCode(), "HS编码", 32));
            BigDecimal qty = V.q3(req.quantity());
            BigDecimal price = V.m2(req.unitPrice());
            it.setQuantity(qty);
            it.setUnit(V.blank(req.unit()) ? "件" : V.opt(req.unit(), "单位", 20));
            it.setUnitPrice(price);
            it.setTotalAmount(V.m2(qty.multiply(price)));
            it.setCurrency(V.blank(req.currency()) ? defaultCurrency : req.currency().trim().toUpperCase(Locale.ROOT));
            it.setCartonNo(V.opt(req.cartonNo(), "箱号", 40));
            int pkg = req.packageCount() == null ? 1 : req.packageCount();
            it.setPackageCount(pkg);
            BigDecimal unitW = V.q3(req.unitWeightKg());
            BigDecimal gross = req.grossWeightKg() != null ? V.q3(req.grossWeightKg()) : V.q3(unitW.multiply(BigDecimal.valueOf(Math.max(pkg, 1))));
            BigDecimal net = req.netWeightKg() != null ? V.q3(req.netWeightKg()) : gross;
            it.setUnitWeightKg(unitW);
            it.setGrossWeightKg(gross);
            it.setNetWeightKg(net);
            it.setVolumeCbm((req.volumeCbm() == null ? BigDecimal.ZERO : req.volumeCbm()).setScale(4, RoundingMode.HALF_UP));
            it.setOriginCountry(V.blank(req.originCountry()) ? "CN" : V.opt(req.originCountry(), "原产国", 64));
            itemMapper.insert(it);
        }
    }

    public void appendSystemEvent(LogisticsShipment s, String statusCode, String location, String description) {
        LogisticsTrackingEvent ev = new LogisticsTrackingEvent();
        ev.setShipmentId(s.getId());
        ev.setTrackingNo(s.getTrackingNo());
        ev.setEventTime(LocalDateTime.now());
        ev.setLocation(V.cut(location, 120));
        ev.setStatusCode(statusCode);
        ev.setDescription(V.cut(description, 500));
        ev.setSource("SYSTEM");
        ev.setOperator(CurrentUser.get().displayName());
        trackingMapper.insert(ev);
    }

    private String describeInventorySync(String source, String salesOrderNo) {
        if ("SALES_ORDER_EXISTING".equals(source)) {
            return "销售单 " + (salesOrderNo == null ? "" : salesOrderNo) + " 原已发货扣减库存，本运单仅补录物流信息，未重复扣库存/未重复生成应收";
        }
        if ("LOGISTICS_SYNCED".equals(source)) {
            return "已由本运单联动销售单 " + (salesOrderNo == null ? "" : salesOrderNo) + " 完成唯一一次发货扣库存与应收维护，后续状态变更不再重复扣减";
        }
        return salesOrderNo != null
                ? "已关联待发货销售单 " + salesOrderNo + "（库存已锁定），确认发运时将自动联动执行唯一一次发货扣减"
                : "独立物流发货单，不涉及销售单库存扣减";
    }

    private void validateStatus(String status) {
        if (!VALID_STATUSES.contains(status)) {
            throw BizException.bad("无效的运单状态：" + status);
        }
    }

    private String normalizeShipmentType(String v) {
        return V.blank(v) ? "INTERNATIONAL" : V.oneOf(v.trim().toUpperCase(Locale.ROOT), "shipmentType", "DOMESTIC", "INTERNATIONAL");
    }

    private String normalizeTransportMode(String v) {
        return V.blank(v) ? "SEA" : V.oneOf(v.trim().toUpperCase(Locale.ROOT), "transportMode", "SEA", "AIR", "EXPRESS", "RAIL", "TRUCK");
    }

    private String normalizeIncoterm(String v) {
        if (V.blank(v)) return null;
        String up = v.trim().toUpperCase(Locale.ROOT);
        if (!VALID_INCOTERMS.contains(up)) {
            throw BizException.bad("无效的国际贸易术语（Incoterms 2020）：" + v);
        }
        return up;
    }

    private String normalizeCurrency(String v) {
        return V.blank(v) ? "USD" : V.opt(v.trim().toUpperCase(Locale.ROOT), "币种", 10);
    }
}
