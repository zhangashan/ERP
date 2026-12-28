package com.smarterp.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("ai_messages")
public class AiMessage {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Integer sessionId;
    private String role;
    private String content;
    private String metadata;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
