package com.smarterp.logistics.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("logistics_tracking_events")
public class LogisticsTrackingEvent {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private Integer shipmentId;
    private String trackingNo;
    private LocalDateTime eventTime;
    private String location;
    private String statusCode;
    private String description;
    private String source;
    private String operator;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
