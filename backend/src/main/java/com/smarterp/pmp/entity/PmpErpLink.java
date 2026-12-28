package com.smarterp.pmp.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("pmp_erp_links")
public class PmpErpLink {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private Integer projectId;
    private String linkType;
    private Integer refOrderId;
    private String refOrderNo;
    private BigDecimal amount;
    private String remark;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
