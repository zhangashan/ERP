package com.smarterp.logistics.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("customs_declarations")
public class CustomsDeclaration {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private String declarationNo;
    private Integer shipmentId;
    private String shipmentNo;
    private Integer warehouseId;
    private String declarationType;
    private String tradeMode;
    private String customsPort;
    private String brokerName;
    private String incoterm;
    private String originCountry;
    private String destinationCountry;
    private String currency;
    private BigDecimal totalDeclaredValue;
    private BigDecimal dutyAmount;
    private BigDecimal vatAmount;
    private String status;
    private String statusRemark;
    private String attachmentUrl;
    private String attachmentName;
    private LocalDateTime submittedAt;
    private LocalDateTime clearedAt;
    private String remark;
    private Integer createdBy;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
