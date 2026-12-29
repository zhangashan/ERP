package com.smarterp.pmp.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("pmp_task_comments")
public class PmpTaskComment {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Integer taskId;
    private Long parentId;
    private Integer authorId;
    private String content;
    private String mentionsJson;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
