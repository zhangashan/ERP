package com.smarterp.pmp.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("pmp_task_checklists")
public class PmpTaskChecklist {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Integer taskId;
    private String title;
    private Integer isDone;
    private Integer assigneeId;
    private Integer sortOrder;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
