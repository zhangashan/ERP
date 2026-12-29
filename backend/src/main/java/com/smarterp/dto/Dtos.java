package com.smarterp.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 请求 DTO。MED-08：核心写入接口补充 Bean Validation 注解，配合 Controller 上的 @Valid 返回清晰的 400 提示。
 * 注解只做基础格式/必填约束，业务规则仍由 Service 层校验，保证与 V1/V2 行为兼容。
 */
public final class Dtos {
    private Dtos() {}

    public record LoginReq(@NotBlank(message = "用户名不能为空") @Size(max = 64, message = "用户名长度不能超过 64") String username,
                           @NotBlank(message = "密码不能为空") @Size(max = 72, message = "密码长度不能超过 72") String password) {}
    public record Verify2faReq(@NotBlank(message = "临时令牌不能为空") String tempToken,
                               @NotBlank(message = "动态码不能为空") String code) {}
    /** password 仅在关闭 2FA（POST /auth/2fa/disable）时必填，用于复核当前登录密码。 */
    public record CodeReq(@NotBlank(message = "动态码不能为空") String code,
                          String password) {
        public CodeReq(String code) { this(code, null); }
    }
    public record ChangePasswordReq(@NotBlank(message = "原密码不能为空") String oldPassword,
                                    @NotBlank(message = "新密码不能为空") @Size(min = 8, max = 64, message = "新密码长度须为 8~64 位") String newPassword) {}

    public record OrderItemReq(@NotNull(message = "商品不能为空") Integer productId,
                               @NotNull(message = "数量不能为空") @DecimalMin(value = "0", inclusive = false, message = "数量必须大于 0") @Digits(integer = 11, fraction = 3, message = "数量最多 3 位小数") BigDecimal quantity,
                               @DecimalMin(value = "0", message = "单价不能为负数") @Digits(integer = 12, fraction = 2, message = "单价最多 2 位小数") BigDecimal unitPrice) {}
    public record PurchaseReq(@NotNull(message = "仓库不能为空") Integer warehouseId, @Size(max = 128, message = "供应商长度不能超过 128") String supplier,
                              @Size(max = 500, message = "备注长度不能超过 500") String remark,
                              @NotEmpty(message = "明细不能为空") List<@Valid OrderItemReq> items, Integer supplierId) {
        public PurchaseReq(Integer warehouseId, String supplier, String remark, List<OrderItemReq> items) {
            this(warehouseId, supplier, remark, items, null);
        }
    }
    public record SalesReq(@NotNull(message = "仓库不能为空") Integer warehouseId, @Size(max = 128, message = "客户名称长度不能超过 128") String customerName,
                           @Size(max = 500, message = "备注长度不能超过 500") String remark,
                           @NotEmpty(message = "明细不能为空") List<@Valid OrderItemReq> items, Integer customerId) {
        public SalesReq(Integer warehouseId, String customerName, String remark, List<OrderItemReq> items) {
            this(warehouseId, customerName, remark, items, null);
        }
    }
    public record ShipReq(@Size(max = 64, message = "承运商长度不能超过 64") String carrier, @Size(max = 64, message = "物流单号长度不能超过 64") String trackingNo) {}
    public record AssembleReq(@NotNull(message = "仓库不能为空") Integer warehouseId, @NotNull(message = "成品不能为空") Integer finishedProductId,
                              @NotNull(message = "数量不能为空") @DecimalMin(value = "0", inclusive = false, message = "数量必须大于 0") BigDecimal quantity,
                              @Size(max = 500, message = "备注长度不能超过 500") String remark) {}
    public record ReturnItemReq(@NotNull(message = "销售明细不能为空") Integer salesOrderItemId,
                                @NotNull(message = "数量不能为空") @DecimalMin(value = "0", inclusive = false, message = "数量必须大于 0") BigDecimal quantity) {}
    public record ReturnReq(@NotNull(message = "销售单不能为空") Integer salesOrderId, @Size(max = 500, message = "备注长度不能超过 500") String remark,
                            @NotEmpty(message = "明细不能为空") List<@Valid ReturnItemReq> items) {}

    public record ProductReq(@Size(max = 64, message = "SKU 长度不能超过 64") String sku,
                             @NotBlank(message = "商品名称不能为空") @Size(max = 128, message = "商品名称长度不能超过 128") String name,
                             String type, @Size(max = 32, message = "单位长度不能超过 32") String unit, @Size(max = 512, message = "图片地址长度不能超过 512") String imageUrl,
                             @Size(max = 100, message = "默认供应商长度不能超过 100") String defaultSupplier,
                             @DecimalMin(value = "0", message = "默认采购价不能为负数") BigDecimal defaultPurchasePrice,
                             Integer categoryId, @DecimalMin(value = "0", message = "安全库存阈值不能为负数") BigDecimal lowStockThreshold) {
        public ProductReq(String sku, String name, String type, String unit, String imageUrl,
                          String defaultSupplier, BigDecimal defaultPurchasePrice) {
            this(sku, name, type, unit, imageUrl, defaultSupplier, defaultPurchasePrice, null, null);
        }
    }
    public record BomItemReq(@NotNull(message = "零件不能为空") Integer partProductId,
                             @NotNull(message = "用量不能为空") @DecimalMin(value = "0", inclusive = false, message = "用量必须大于 0") BigDecimal quantity) {}
    public record BomReq(@NotNull(message = "BOM 明细不能为空") List<@Valid BomItemReq> items) {}
    public record WarehouseReq(@NotBlank(message = "仓库名称不能为空") @Size(max = 64, message = "仓库名称长度不能超过 64") String name,
                               @Size(max = 255, message = "地址长度不能超过 255") String address) {}

    public record UserCreateReq(@NotBlank(message = "用户名不能为空") @Size(max = 64, message = "用户名长度不能超过 64") String username,
                                @NotBlank(message = "密码不能为空") @Size(min = 8, max = 64, message = "密码长度须为 8~64 位") String password,
                                @NotBlank(message = "姓名不能为空") @Size(max = 64, message = "姓名长度不能超过 64") String displayName,
                                String status, @NotNull(message = "角色不能为空") Integer roleId, List<Integer> warehouseIds) {}
    public record UserUpdateReq(String username, @NotBlank(message = "姓名不能为空") @Size(max = 64, message = "姓名长度不能超过 64") String displayName, String status) {}
    public record UserAssignReq(@NotNull(message = "角色不能为空") Integer roleId, List<Integer> warehouseIds) {}
    public record ResetPasswordReq(@NotBlank(message = "新密码不能为空") @Size(min = 8, max = 64, message = "新密码长度须为 8~64 位") String newPassword) {}
    public record RoleReq(@NotBlank(message = "角色名称不能为空") @Size(max = 64, message = "角色名称长度不能超过 64") String name,
                          @Size(max = 64, message = "角色编码长度不能超过 64") String code,
                          @Size(max = 255, message = "描述长度不能超过 255") String description) {}
    public record RoleMenusReq(@NotNull(message = "menuIds 不能为空") List<Integer> menuIds) {}
    public record MenuReq(Integer parentId, Integer type, @NotBlank(message = "菜单名称不能为空") @Size(max = 64, message = "菜单名称长度不能超过 64") String name,
                          String path, String component, String permission, String icon, Integer sort) {}

    public record SiteReq(@Size(max = 512) String siteLogo, @Size(max = 512) String siteFavicon,
                          @NotBlank(message = "站点名称不能为空") @Size(max = 80, message = "站点名称长度不能超过 80") String siteName,
                          @Size(max = 50) String siteShortName, @Size(max = 128) String companyName,
                          @Size(max = 128) String contactEmail, @Size(max = 255) String siteDescription, @Size(max = 120) String loginTitle,
                          List<String> loginFeatureTags, @Size(max = 300) String loginDescription, @Size(max = 255) String copyright) {}
    public record AiSettingReq(@NotNull(message = "aiEnabled 不能为空") Boolean aiEnabled, String aiProtocol,
                               @NotBlank(message = "AI 接口地址不能为空") @Size(max = 512, message = "AI 接口地址长度不能超过 512") String aiBaseUrl,
                               @NotBlank(message = "模型名称不能为空") @Size(max = 128, message = "模型名称长度不能超过 128") String aiModel,
                               @NotNull(message = "超时时间不能为空") Integer aiTimeoutMs,
                               @Size(max = 1024, message = "API Key 长度不能超过 1024") String apiKey, Boolean clearApiKey) {}
    public record ModelsReq(@Size(max = 512, message = "AI 接口地址长度不能超过 512") String aiBaseUrl, @Size(max = 1024) String apiKey) {}
    public record ParamsReq(@NotNull(message = "库存预警阈值不能为空") @DecimalMin(value = "0", inclusive = false, message = "库存预警阈值必须为正整数") BigDecimal inventoryWarningThreshold) {}

    public record SessionReq(@Size(max = 128, message = "标题长度不能超过 128") String title) {}
    public record ChatReq(@NotBlank(message = "消息内容不能为空") String content) {}
    public record CardPayloadReq(Map<String, Object> payload) {}
    public record ConfirmAllReq(Map<String, Map<String, Object>> cardOverrides) {}

    // V2 DTOs
    public record TransferItemReq(@NotNull(message = "商品不能为空") Integer productId,
                                  @NotNull(message = "数量不能为空") @DecimalMin(value = "0", inclusive = false, message = "数量必须大于 0") BigDecimal qty) {}
    public record TransferReq(@NotNull(message = "调出仓库不能为空") Integer fromWarehouseId, @NotNull(message = "调入仓库不能为空") Integer toWarehouseId,
                              @Size(max = 500, message = "备注长度不能超过 500") String remark,
                              @NotEmpty(message = "调拨明细不能为空") List<@Valid TransferItemReq> items) {}
    public record StocktakeItemReq(@NotNull(message = "商品不能为空") Integer productId,
                                   @DecimalMin(value = "0", message = "实盘数量不能为负数") BigDecimal actualQty) {}
    public record StocktakeReq(@NotNull(message = "仓库不能为空") Integer warehouseId, @Size(max = 500, message = "备注长度不能超过 500") String remark,
                               List<@Valid StocktakeItemReq> items) {}
    public record DisassemblyReq(@NotNull(message = "仓库不能为空") Integer warehouseId, @NotNull(message = "成品不能为空") Integer finishedProductId,
                                 @NotNull(message = "数量不能为空") @DecimalMin(value = "0", inclusive = false, message = "数量必须大于 0") BigDecimal qty,
                                 @Size(max = 500, message = "备注长度不能超过 500") String remark) {}
    public record SupplierReq(@Size(max = 64) String code, @NotBlank(message = "供应商名称不能为空") @Size(max = 128, message = "供应商名称长度不能超过 128") String name,
                              @Size(max = 64) String contactName, @Size(max = 32) String phone, @Size(max = 128) String email, @Size(max = 255) String address,
                              @Size(max = 128) String paymentTerms, Integer status, @Size(max = 500) String remark) {}
    public record CustomerReq(@Size(max = 64) String code, @NotBlank(message = "客户名称不能为空") @Size(max = 128, message = "客户名称长度不能超过 128") String name,
                              String level, @Size(max = 64) String contactName, @Size(max = 32) String phone, @Size(max = 128) String email,
                              @Size(max = 255) String shippingAddress, @Size(max = 128) String paymentTerms, Integer status, @Size(max = 500) String remark) {}
    public record CategoryReq(Integer parentId, @NotBlank(message = "分类名称不能为空") @Size(max = 64, message = "分类名称长度不能超过 64") String name, Integer sortOrder) {}
    public record PurchaseReturnItemReq(@NotNull(message = "商品不能为空") Integer productId,
                                        @NotNull(message = "数量不能为空") @DecimalMin(value = "0", inclusive = false, message = "数量必须大于 0") BigDecimal qty) {}
    public record PurchaseReturnReq(@NotNull(message = "采购单不能为空") Integer purchaseOrderId, @Size(max = 500, message = "备注长度不能超过 500") String remark,
                                    @NotEmpty(message = "退货明细不能为空") List<@Valid PurchaseReturnItemReq> items) {}
    public record FinancePaymentReq(@NotNull(message = "核销金额不能为空") @DecimalMin(value = "0", inclusive = false, message = "核销金额必须大于 0") BigDecimal amount,
                                    String paymentMethod, String paidAt, @Size(max = 500, message = "备注长度不能超过 500") String remark) {}


    // AI API Profiles (V9)
    public record AiProfileReq(
            @NotBlank(message = "配置名称不能为空") @Size(max = 80, message = "配置名称长度不能超过 80") String name,
            @Size(max = 32, message = "服务商标识长度不能超过 32") String provider,
            String protocol,
            @NotBlank(message = "API Base URL 不能为空") @Size(max = 512, message = "Base URL 长度不能超过 512") String baseUrl,
            @Size(max = 1024, message = "API Key 长度不能超过 1024") String apiKey,
            Boolean clearApiKey,
            @NotBlank(message = "模型名称不能为空") @Size(max = 128, message = "模型名称长度不能超过 128") String model,
            BigDecimal temperature,
            Integer maxTokens,
            BigDecimal topP,
            Integer timeoutMs,
            @Size(max = 4000, message = "系统提示词长度不能超过 4000") String systemPrompt,
            Boolean isActive,
            Boolean isEnabled,
            @Size(max = 255, message = "备注长度不能超过 255") String remark
    ) {}
    public record AiProfileTestReq(
            Integer profileId,
            @Size(max = 32) String provider,
            String protocol,
            @Size(max = 512, message = "Base URL 长度不能超过 512") String baseUrl,
            @Size(max = 1024, message = "API Key 长度不能超过 1024") String apiKey,
            @Size(max = 128, message = "模型名称长度不能超过 128") String model,
            Integer timeoutMs
    ) {}
    public record AiProfileModelsReq(
            Integer profileId,
            @Size(max = 512, message = "Base URL 长度不能超过 512") String baseUrl,
            @Size(max = 1024, message = "API Key 长度不能超过 1024") String apiKey,
            Integer timeoutMs
    ) {}
    public record AiEnabledReq(@NotNull(message = "aiEnabled 不能为空") Boolean aiEnabled) {}

}
