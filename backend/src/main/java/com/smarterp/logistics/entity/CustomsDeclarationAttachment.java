package com.smarterp.logistics.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("customs_declaration_attachments")
public class CustomsDeclarationAttachment {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private Integer declarationId;
    private String fileName;
    private String fileType;
    private String storagePath;
    private Long fileSize;
    private String mimeType;
    private Integer uploadedBy;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
