package com.smarterp.pmp.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("pmp_change_requests")
public class PmpChangeRequest {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private Integer projectId;
    private String crNo;
    private String title;
    private String reason;
    private String scopeImpact;
    private Integer scheduleImpactDays;
    private BigDecimal costImpactAmount;
    private String status;
    private Integer requesterId;
    private Integer approverId;
    private String approvalComment;
    private LocalDateTime approvedAt;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
