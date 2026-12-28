package com.smarterp.pmp.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * PMP 项目管理子系统请求/响应 DTO 定义。
 * 请求字段的必填校验仍由服务层负责，避免更新接口的可选字段被 @NotBlank 误伤；
 * 这里补充长度、数值范围等 Bean Validation 约束。
 */
public final class PmpDtos {
    private PmpDtos() {}

    // ================= 1. 项目主表 =================
    public record ProjectReq(
            @Size(max = 64) String code,
            @Size(max = 128) String name,
            Integer customerId,
            Integer pmUserId,
            @Size(max = 64) String sponsorName,
            @Size(max = 4000) String charterSummary,
            @Size(max = 4000) String scopeStatement,
            @Size(max = 32) String phase,
            @Size(max = 16) String health,
            LocalDate plannedStartDate,
            LocalDate plannedEndDate,
            LocalDate actualStartDate,
            LocalDate actualEndDate,
            @DecimalMin("0.00") BigDecimal budgetBac,
            @DecimalMin("0") @DecimalMax("100") BigDecimal progressPct
    ) {}

    // ================= 2. 干系人 =================
    public record StakeholderReq(
            @Size(max = 64) String name,
            @Size(max = 64) String roleTitle,
            @Size(max = 128) String organization,
            @Size(max = 8) String powerLevel,
            @Size(max = 8) String interestLevel,
            @Size(max = 16) String engagementLevel,
            @Size(max = 500) String communicationPlan,
            @Size(max = 128) String contactInfo
    ) {}

    // ================= 3. ERP 单据联动 =================
    public record ErpLinkReq(
            @Size(max = 32) String linkType,
            Integer refOrderId,
            @Size(max = 500) String remark
    ) {}

    // ================= 4. WBS 任务 & 依赖 & 工时 =================
    public record TaskReq(
            Integer parentId,
            @Size(max = 32) String wbsCode,
            @Size(max = 160) String title,
            @Size(max = 4000) String description,
            @Size(max = 16) String taskType,
            @Size(max = 16) String status,
            @Size(max = 16) String priority,
            Integer assigneeId,
            LocalDate plannedStart,
            LocalDate plannedEnd,
            LocalDate actualStart,
            LocalDate actualEnd,
            @DecimalMin("0") BigDecimal plannedHours,
            @DecimalMin("0") BigDecimal plannedValuePv,
            @DecimalMin("0") @DecimalMax("100") BigDecimal progressPct,
            Integer sortOrder
    ) {}

    public record TaskStatusPatchReq(
            @Size(max = 16) String status,
            @DecimalMin("0") @DecimalMax("100") BigDecimal progressPct,
            Integer sortOrder
    ) {}

    public record DependencyReq(
            @NotNull Integer predecessorTaskId,
            @NotNull Integer successorTaskId,
            @Size(max = 8) String depType,
            Integer lagDays
    ) {}

    public record TimesheetReq(
            LocalDate workDate,
            @NotNull @DecimalMin("0.1") @DecimalMax("24.0") BigDecimal hours,
            @DecimalMin("0") BigDecimal hourlyRate,
            @Size(max = 500) String note
    ) {}

    // ================= 5. CPM 结果 =================
    public record CpmNode(
            Integer taskId,
            String wbsCode,
            String title,
            int durationDays,
            int es,
            int ef,
            int ls,
            int lf,
            int totalFloat,
            boolean isCritical
    ) {}

    public record CpmResult(
            Integer projectId,
            int projectDurationDays,
            List<Integer> criticalPathTaskIds,
            List<CpmNode> nodes
    ) {}

    // ================= 6. EVM & 成本 =================
    public record CostEntryReq(
            Integer taskId,
            @Size(max = 32) String costType,
            @DecimalMin("0.01") BigDecimal amount,
            LocalDate incurredDate,
            @Size(max = 64) String refOrderNo,
            @Size(max = 500) String description
    ) {}

    public record CostBreakdownItem(
            String costType,
            BigDecimal amount
    ) {}

    public record SCurvePoint(
            LocalDate snapshotDate,
            BigDecimal pv,
            BigDecimal ev,
            BigDecimal ac,
            BigDecimal bac
    ) {}

    public record EvmResult(
            BigDecimal bac,
            BigDecimal pv,
            BigDecimal ev,
            BigDecimal ac,
            BigDecimal sv,
            BigDecimal cv,
            BigDecimal spi,
            BigDecimal cpi,
            BigDecimal eac,
            BigDecimal etc,
            BigDecimal vac,
            BigDecimal tcpi,
            String scheduleStatus,
            String costStatus,
            List<CostBreakdownItem> costBreakdown,
            List<SCurvePoint> sCurve
    ) {}

    // ================= 7. RAID (风险 / 问题 / CCB 变更) =================
    public record RiskReq(
            @Size(max = 32) String code,
            @Size(max = 160) String title,
            @Size(max = 32) String category,
            @Min(1) @Max(5) Integer probability,
            @Min(1) @Max(5) Integer impact,
            @Size(max = 16) String responseStrategy,
            @Size(max = 4000) String mitigationPlan,
            @Size(max = 4000) String contingencyPlan,
            Integer ownerId,
            @Size(max = 16) String status
    ) {}

    public record RiskMatrixCell(
            int probability,
            int impact,
            int score,
            int count,
            String level,
            List<Integer> riskIds,
            List<Map<String, Object>> risks
    ) {}

    public record IssueReq(
            Integer taskId,
            @Size(max = 32) String code,
            @Size(max = 160) String title,
            @Size(max = 16) String severity,
            Integer ownerId,
            LocalDate dueDate,
            @Size(max = 4000) String rootCause,
            @Size(max = 4000) String resolution,
            @Size(max = 16) String status
    ) {}

    public record ChangeRequestReq(
            @Size(max = 160) String title,
            @Size(max = 4000) String reason,
            @Size(max = 4000) String scopeImpact,
            Integer scheduleImpactDays,
            BigDecimal costImpactAmount,
            Boolean submitNow,
            @Size(max = 16) String status
    ) {}

    public record ChangeReviewReq(
            @NotBlank @Size(max = 16) String decision,
            @Size(max = 500) String approvalComment,
            Boolean applyCostToBac,
            Boolean applyScheduleToBaseline
    ) {}

    // ================= 8. 经验教训库 (OPA) =================
    public record LessonReq(
            Integer projectId,
            @Size(max = 32) String phase,
            @Size(max = 16) String category,
            @Size(max = 160) String title,
            @Size(max = 4000) String situation,
            @Size(max = 4000) String recommendation,
            @Size(max = 255) String tags
    ) {}
}
