package com.smarterp.pmp.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("pmp_tasks")
public class PmpTask {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private Integer projectId;
    private Integer parentId;
    private String wbsCode;
    private String title;
    private String description;
    private String taskType;
    private String status;
    private String priority;
    private Integer assigneeId;
    private LocalDate plannedStart;
    private LocalDate plannedEnd;
    private LocalDate actualStart;
    private LocalDate actualEnd;
    private BigDecimal plannedHours;
    private BigDecimal actualHours;
    private BigDecimal plannedValuePv;
    private BigDecimal progressPct;
    private Boolean isCriticalPath;
    private Integer sortOrder;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
