package com.smarterp.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("sys_users")
public class SysUser {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private String username;
    private String passwordHash;
    private String displayName;
    private String status;
    private Integer roleId;
    private Boolean totpEnabled;
    private String totpSecret;
    private String totpPendingSecret;
    private LocalDateTime lastLoginAt;
    /** MED-01：令牌版本，改密/重置密码/禁用账号时递增，旧 JWT 随之失效。 */
    private Integer tokenVersion;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
