package com.smarterp.pmp.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("pmp_issues")
public class PmpIssue {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private Integer projectId;
    private Integer taskId;
    private String code;
    private String title;
    private String severity;
    private Integer ownerId;
    private LocalDate dueDate;
    private String rootCause;
    private String resolution;
    private String status;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
