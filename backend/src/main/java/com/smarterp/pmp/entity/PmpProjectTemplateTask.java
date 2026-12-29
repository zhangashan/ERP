package com.smarterp.pmp.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;

@Data
@TableName("pmp_project_template_tasks")
public class PmpProjectTemplateTask {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private Integer templateId;
    private String parentWbsCode;
    private String wbsCode;
    private String title;
    private String taskType;
    private String priority;
    private Integer offsetStartDays;
    private Integer durationDays;
    private BigDecimal plannedHours;
    private Integer sortOrder;
}
