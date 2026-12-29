package com.smarterp.pmp.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("pmp_project_templates")
public class PmpProjectTemplate {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private String code;
    private String name;
    private String category;
    private String description;
    private Integer defaultDurationDays;
    private Integer isBuiltin;
    private Integer createdBy;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
