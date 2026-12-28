package com.smarterp.pmp.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("pmp_cost_entries")
public class PmpCostEntry {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Integer projectId;
    private Integer taskId;
    private String costType;
    private BigDecimal amount;
    private LocalDate incurredDate;
    private String refOrderNo;
    private String description;
    private Integer operatorId;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
