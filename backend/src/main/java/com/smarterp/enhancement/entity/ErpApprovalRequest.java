package com.smarterp.enhancement.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("erp_approval_requests")
public class ErpApprovalRequest {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private String approvalNo;
    private String bizType;
    private Integer bizId;
    private String bizNo;
    private String title;
    private BigDecimal amount;
    private Integer applicantId;
    private String applicantName;
    private Integer approverId;
    private String approverName;
    private String status;
    private String applyReason;
    private String reviewComment;
    private LocalDateTime reviewedAt;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
