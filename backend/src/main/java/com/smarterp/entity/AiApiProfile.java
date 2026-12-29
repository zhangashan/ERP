package com.smarterp.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("ai_api_profiles")
public class AiApiProfile {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private String name;
    private String provider;
    private String protocol;
    private String baseUrl;
    private String apiKeyEncrypted;
    private String model;
    private BigDecimal temperature;
    private Integer maxTokens;
    private BigDecimal topP;
    private Integer timeoutMs;
    private String systemPrompt;
    private String extraParams;
    private Boolean isActive;
    private Boolean isEnabled;
    private String remark;
    private Integer createdBy;
    private Integer updatedBy;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
