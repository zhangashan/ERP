package com.smarterp.common;

import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BindException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    private ResponseEntity<ApiResponse<Void>> r(ErrorCode c, String m) {
        return ResponseEntity.status(c.getHttpStatus()).body(ApiResponse.fail(c, m));
    }

    @ExceptionHandler(BizException.class)
    public ResponseEntity<ApiResponse<Object>> biz(BizException e) {
        return ResponseEntity.status(e.getErrorCode().getHttpStatus()).body(ApiResponse.fail(e.getErrorCode(), e.getMessage(), e.getData()));
    }

    @ExceptionHandler(BindException.class)
    public ResponseEntity<ApiResponse<Void>> bind(BindException e) {
        var fe = e.getFieldError();
        if (fe == null) return r(ErrorCode.BAD_REQUEST, "参数校验失败");
        // MED-08：Bean Validation 失败返回注解上的清晰提示；类型转换失败仍返回通用提示
        if (fe.isBindingFailure() || fe.getDefaultMessage() == null) return r(ErrorCode.BAD_REQUEST, fe.getField() + " 参数无效");
        return r(ErrorCode.BAD_REQUEST, fe.getDefaultMessage());
    }

    @ExceptionHandler(org.springframework.web.bind.MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> invalid(org.springframework.web.bind.MethodArgumentNotValidException e) {
        var fe = e.getBindingResult().getFieldError();
        if (fe == null) return r(ErrorCode.BAD_REQUEST, "参数校验失败");
        if (fe.isBindingFailure() || fe.getDefaultMessage() == null) return r(ErrorCode.BAD_REQUEST, fe.getField() + " 参数无效");
        return r(ErrorCode.BAD_REQUEST, fe.getDefaultMessage());
    }

    @ExceptionHandler(jakarta.validation.ConstraintViolationException.class)
    public ResponseEntity<ApiResponse<Void>> violation(jakarta.validation.ConstraintViolationException e) {
        String msg = e.getConstraintViolations().stream().findFirst().map(v -> v.getMessage()).orElse("参数校验失败");
        return r(ErrorCode.BAD_REQUEST, msg);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class, MissingServletRequestPartException.class,
            HttpMediaTypeNotSupportedException.class, HttpRequestMethodNotSupportedException.class})
    public ResponseEntity<ApiResponse<Void>> bad(Exception e) { return r(ErrorCode.BAD_REQUEST, "请求参数格式错误或缺失"); }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResponse<Void>> size(Exception e) { return r(ErrorCode.BAD_REQUEST, "文件大小不能超过 5MB"); }

    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<ApiResponse<Void>> multipart(Exception e) { return r(ErrorCode.BAD_REQUEST, "请使用 multipart/form-data 上传文件"); }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Void>> nf(Exception e) { return r(ErrorCode.NOT_FOUND, "接口或资源不存在"); }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> denied(Exception e) { return r(ErrorCode.FORBIDDEN, null); }

    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<ApiResponse<Void>> dup(Exception e) { return r(ErrorCode.DUPLICATE, "数据已存在，唯一键冲突"); }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiResponse<Void>> integrity(DataIntegrityViolationException e) {
        log.warn("Data integrity violation: {}", e.getMostSpecificCause().getMessage());
        String msg = String.valueOf(e.getMostSpecificCause().getMessage());
        if (msg.contains("foreign key") || msg.contains("FOREIGN KEY")) return r(ErrorCode.REFERENCED, "存在关联数据，无法执行该操作");
        return r(ErrorCode.BAD_REQUEST, "数据不符合约束条件");
    }

    @ExceptionHandler(PessimisticLockingFailureException.class)
    public ResponseEntity<ApiResponse<Void>> lock(Exception e) { return r(ErrorCode.INVALID_STATE, "并发操作冲突，请稍后重试"); }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> other(Exception e) {
        log.error("Unhandled exception", e);
        return r(ErrorCode.INTERNAL, null);
    }
}
