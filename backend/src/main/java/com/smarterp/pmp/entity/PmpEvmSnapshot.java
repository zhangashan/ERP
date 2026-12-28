package com.smarterp.pmp.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("pmp_evm_snapshots")
public class PmpEvmSnapshot {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private Integer projectId;
    private LocalDate snapshotDate;
    private BigDecimal pv;
    private BigDecimal ev;
    private BigDecimal ac;
    private BigDecimal bac;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
