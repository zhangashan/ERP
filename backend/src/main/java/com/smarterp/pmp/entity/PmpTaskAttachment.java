package com.smarterp.pmp.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("pmp_task_attachments")
public class PmpTaskAttachment {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Integer taskId;
    private String fileName;
    private String fileUrl;
    private Long fileSize;
    private String fileType;
    private String linkType;
    private Integer uploaderId;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
