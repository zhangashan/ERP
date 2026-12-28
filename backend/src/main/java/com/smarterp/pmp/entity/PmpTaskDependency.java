package com.smarterp.pmp.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("pmp_task_dependencies")
public class PmpTaskDependency {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private Integer projectId;
    private Integer predecessorTaskId;
    private Integer successorTaskId;
    private String depType;
    private Integer lagDays;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
