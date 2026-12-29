package com.smarterp.logistics.controller;

import com.smarterp.common.ApiResponse;
import com.smarterp.common.PageQuery;
import com.smarterp.common.PageResult;
import com.smarterp.logistics.dto.LogisticsDtos.*;
import com.smarterp.logistics.entity.LogisticsTrackingEvent;
import com.smarterp.logistics.service.LogisticsShipmentService;
import com.smarterp.security.RequirePerm;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 物流发货单、国际贸易术语字典、装箱单/商业发票打印数据与物流轨迹控制器。
 */
@RestController
@RequestMapping("/api/v1/logistics")
@RequiredArgsConstructor
public class LogisticsShipmentController {
    private final LogisticsShipmentService shipmentService;

    @GetMapping("/incoterms")
    @RequirePerm({"logistics:shipment:view", "logistics:customs:view"})
    public ApiResponse<List<IncotermOption>> listIncoterms() {
        return ApiResponse.ok(shipmentService.listIncoterms());
    }

    @GetMapping("/eligible-sales")
    @RequirePerm({"logistics:shipment:view", "logistics:shipment:edit"})
    public ApiResponse<List<Map<String, Object>>> listEligibleSales(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer warehouseId) {
        return ApiResponse.ok(shipmentService.listEligibleSales(keyword, warehouseId));
    }

    @GetMapping("/shipments")
    @RequirePerm("logistics:shipment:view")
    public ApiResponse<PageResult<Map<String, Object>>> listShipments(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String shipmentType,
            @RequestParam(required = false) String transportMode,
            @RequestParam(required = false) Integer warehouseId,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            PageQuery q) {
        return ApiResponse.ok(shipmentService.list(keyword, status, shipmentType, transportMode, warehouseId, startDate, endDate, q));
    }

    @GetMapping("/shipments/{id}")
    @RequirePerm("logistics:shipment:view")
    public ApiResponse<Map<String, Object>> getShipment(@PathVariable Integer id) {
        return ApiResponse.ok(shipmentService.detail(id));
    }

    @PostMapping("/shipments")
    @RequirePerm("logistics:shipment:edit")
    public ApiResponse<Map<String, Object>> createShipment(@Valid @RequestBody ShipmentReq req) {
        return ApiResponse.ok(shipmentService.create(req));
    }

    @PostMapping("/shipments/from-sales")
    @RequirePerm("logistics:shipment:edit")
    public ApiResponse<Map<String, Object>> createShipmentFromSales(@Valid @RequestBody ShipmentFromSalesReq req) {
        return ApiResponse.ok(shipmentService.createFromSalesOrder(req));
    }

    @PutMapping("/shipments/{id}")
    @RequirePerm("logistics:shipment:edit")
    public ApiResponse<Map<String, Object>> updateShipment(@PathVariable Integer id, @Valid @RequestBody ShipmentReq req) {
        return ApiResponse.ok(shipmentService.update(id, req));
    }

    @DeleteMapping("/shipments/{id}")
    @RequirePerm("logistics:shipment:delete")
    public ApiResponse<Void> deleteShipment(@PathVariable Integer id) {
        shipmentService.delete(id);
        return ApiResponse.ok();
    }

    @PostMapping("/shipments/{id}/status")
    @RequirePerm("logistics:shipment:edit")
    public ApiResponse<Map<String, Object>> transitionStatus(@PathVariable Integer id, @Valid @RequestBody ShipmentStatusReq req) {
        return ApiResponse.ok(shipmentService.transitionStatus(id, req));
    }

    @GetMapping("/shipments/{id}/print-document")
    @RequirePerm("logistics:shipment:view")
    public ApiResponse<Map<String, Object>> getPrintDocument(
            @PathVariable Integer id,
            @RequestParam(defaultValue = "PACKING_LIST") String docType) {
        return ApiResponse.ok(shipmentService.getPrintDocument(id, docType));
    }

    @GetMapping("/tracking")
    @RequirePerm("logistics:shipment:view")
    public ApiResponse<Map<String, Object>> queryTracking(
            @RequestParam(required = false) Integer shipmentId,
            @RequestParam(required = false) String shipmentNo,
            @RequestParam(required = false) String trackingNo,
            @RequestParam(required = false) String salesOrderNo) {
        return ApiResponse.ok(shipmentService.queryTracking(shipmentId, shipmentNo, trackingNo, salesOrderNo));
    }

    @PostMapping("/shipments/{shipmentId}/tracking")
    @RequirePerm("logistics:shipment:edit")
    public ApiResponse<LogisticsTrackingEvent> addTrackingEvent(
            @PathVariable Integer shipmentId,
            @Valid @RequestBody TrackingEventReq req) {
        return ApiResponse.ok(shipmentService.addTrackingEvent(shipmentId, req));
    }

    @DeleteMapping("/tracking/{eventId}")
    @RequirePerm("logistics:shipment:edit")
    public ApiResponse<Void> deleteTrackingEvent(@PathVariable Integer eventId) {
        shipmentService.deleteTrackingEvent(eventId);
        return ApiResponse.ok();
    }
}
