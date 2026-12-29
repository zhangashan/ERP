package com.smarterp.pmp.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * PMP 实用性增强模块 DTO：任务协作、项目模板库、资源负载与敏捷迭代。
 */
public final class PmpEnhancementDtos {
    private PmpEnhancementDtos() {}

    // 1. 任务协作
    public record CommentReq(
            Long parentId,
            @NotBlank(message = "评论内容不能为空") @Size(max = 2000, message = "评论长度不能超过2000") String content,
            String mentionsJson
    ) {}

    public record ChecklistReq(
            @NotBlank(message = "子任务标题不能为空") @Size(max = 200) String title,
            Integer assigneeId,
            Integer sortOrder
    ) {}

    public record ChecklistToggleReq(
            @NotNull(message = "完成状态不能为空") Boolean done
    ) {}

    public record AttachmentLinkReq(
            @NotBlank(message = "文档标题不能为空") @Size(max = 255) String fileName,
            @NotBlank(message = "文档链接不能为空") @Size(max = 512) String fileUrl,
            @Size(max = 100) String fileType
    ) {}

    // 2. 项目模板库
    public record TemplateTaskReq(
            @Size(max = 32) String parentWbsCode,
            @NotBlank(message = "WBS编码不能为空") @Size(max = 32) String wbsCode,
            @NotBlank(message = "任务标题不能为空") @Size(max = 160) String title,
            String taskType,
            String priority,
            Integer offsetStartDays,
            Integer durationDays,
            BigDecimal plannedHours,
            Integer sortOrder
    ) {}

    public record TemplateReq(
            @Size(max = 64) String code,
            @NotBlank(message = "模板名称不能为空") @Size(max = 128) String name,
            @NotBlank(message = "模板分类不能为空") @Size(max = 64) String category,
            String description,
            @Min(1) Integer defaultDurationDays,
            @NotEmpty(message = "模板至少包含一个WBS节点") List<@Valid TemplateTaskReq> tasks
    ) {}

    public record ApplyTemplateReq(
            @NotBlank(message = "新项目名称不能为空") @Size(max = 128) String projectName,
            @Size(max = 64) String projectCode,
            Integer customerId,
            Integer pmUserId,
            @Size(max = 64) String sponsorName,
            @NotNull(message = "计划开工日期不能为空") LocalDate plannedStartDate,
            @DecimalMin(value = "0") BigDecimal budgetBac,
            String charterSummary
    ) {}

    // 3. 资源负载与敏捷迭代
    public record CapacityReq(
            @NotNull(message = "每周工时上限不能为空") @DecimalMin(value = "1") @DecimalMax(value = "120") BigDecimal weeklyHoursLimit
    ) {}

    public record SprintReq(
            @NotNull(message = "所属项目不能为空") Integer projectId,
            @NotBlank(message = "迭代名称不能为空") @Size(max = 128) String name,
            @Size(max = 500) String goal,
            @NotNull(message = "开始日期不能为空") LocalDate startDate,
            @NotNull(message = "结束日期不能为空") LocalDate endDate
    ) {}

    public record SprintAssignReq(
            @NotEmpty(message = "请选择至少一个任务") List<Integer> taskIds,
            @Min(1) @Max(100) Integer defaultStoryPoints
    ) {}

    public record StoryPointsReq(
            @NotNull(message = "故事点不能为空") @Min(1) @Max(100) Integer storyPoints
    ) {}
}
