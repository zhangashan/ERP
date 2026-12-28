package com.smarterp.pmp.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("pmp_lessons_learned")
public class PmpLessonLearned {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private Integer projectId;
    private String phase;
    private String category;
    private String title;
    private String situation;
    private String recommendation;
    private String tags;
    private Integer authorId;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
