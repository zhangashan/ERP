package com.smarterp.enhancement.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("erp_approval_logs")
public class ErpApprovalLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Integer requestId;
    private String action;
    private Integer operatorId;
    private String operatorName;
    private String comment;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
