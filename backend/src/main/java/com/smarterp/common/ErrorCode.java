package com.smarterp.common;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum ErrorCode {
    SUCCESS(0, 200, "ok"),
    BAD_REQUEST(40001, 400, "参数校验失败"),
    BAD_PASSWORD(40002, 400, "原密码错误或新密码不合规"),
    EXCEL_IMPORT_FAILED(40003, 400, "Excel 导入校验失败"),
    UNAUTHORIZED(40101, 401, "未登录或 Token 过期"),
    BAD_CREDENTIALS(40102, 401, "用户名或密码错误"),
    ACCOUNT_DISABLED(40103, 401, "账号已被禁用"),
    INVALID_2FA(40104, 401, "2FA 动态码错误或临时令牌失效"),
    FORBIDDEN(40301, 403, "无功能权限"),
    WAREHOUSE_FORBIDDEN(40302, 403, "无仓库数据权限"),
    NOT_FOUND(40401, 404, "资源不存在"),
    DUPLICATE(40901, 409, "唯一键冲突"),
    INVALID_STATE(40902, 409, "业务状态不允许该操作"),
    REFERENCED(40903, 409, "存在业务引用禁止修改/删除"),
    INSUFFICIENT_STOCK(40904, 409, "库存不足"),
    OVER_RETURN(40905, 409, "超退校验失败"),
    SAME_WAREHOUSE_TRANSFER(40906, 409, "调拨源仓与目标仓相同"),
    STOCKTAKE_BELOW_LOCKED(40907, 409, "盘点后总库存低于锁定库存"),
    PURCHASE_RETURN_INVALID(40908, 409, "采购退货状态不符或超退"),
    OVER_PAYMENT(40909, 409, "收付款超额"),
    MASTER_REFERENCED(40910, 409, "档案存在业务引用禁止删除"),
    PMP_CYCLE_DEPENDENCY(40921, 409, "任务依赖存在环路（DAG 校验失败）"),
    PMP_TASK_HAS_CHILDREN(40922, 409, "任务存在子任务禁止直接删除"),
    PMP_CCB_INVALID_STATE(40923, 409, "CCB 变更单状态不允许该操作"),
    PMP_ERP_LINK_CONFLICT(40924, 409, "ERP 业务单据关联冲突或不存在"),
    PMP_INVALID_RANGE(40925, 409, "PMP 数值范围非法"),
    AI_CARD_INVALID(42201, 422, "AI 卡片参数未补全或状态不可执行"),
    AI_UNAVAILABLE(50301, 503, "AI 服务未启用或上游网关异常"),
    INTERNAL(50000, 500, "服务器内部错误");

    private final int code;
    private final int httpStatus;
    private final String message;
}
