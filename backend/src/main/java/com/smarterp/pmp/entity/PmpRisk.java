package com.smarterp.pmp.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("pmp_risks")
public class PmpRisk {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private Integer projectId;
    private String code;
    private String title;
    private String category;
    private Integer probability;
    private Integer impact;
    private Integer score;
    private String responseStrategy;
    private String mitigationPlan;
    private String contingencyPlan;
    private Integer ownerId;
    private String status;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
