package com.smarterp.pmp.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("pmp_stakeholders")
public class PmpStakeholder {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private Integer projectId;
    private String name;
    private String roleTitle;
    private String organization;
    private String powerLevel;
    private String interestLevel;
    private String engagementLevel;
    private String communicationPlan;
    private String contactInfo;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
