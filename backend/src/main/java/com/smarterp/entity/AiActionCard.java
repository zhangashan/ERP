package com.smarterp.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("ai_action_cards")
public class AiActionCard {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Integer sessionId;
    private Long messageId;
    private String actionType;
    private String title;
    private String summary;
    private String status;
    private String payload;
    private String missingFields;
    private String resultMessage;
    private String resultRefNo;
    private LocalDateTime executedAt;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
