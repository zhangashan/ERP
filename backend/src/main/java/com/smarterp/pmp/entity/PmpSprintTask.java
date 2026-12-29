package com.smarterp.pmp.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("pmp_sprint_tasks")
public class PmpSprintTask {
    @TableId(type = IdType.AUTO)
    private Integer id;
    private Integer sprintId;
    private Integer taskId;
    private Integer storyPoints;
    private Integer sortOrder;
    private LocalDateTime addedAt;
}
