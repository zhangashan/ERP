package com.smarterp.pmp.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("pmp_timesheets")
public class PmpTimesheet {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Integer projectId;
    private Integer taskId;
    private Integer userId;
    private LocalDate workDate;
    private BigDecimal hours;
    private BigDecimal hourlyRate;
    private String note;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
