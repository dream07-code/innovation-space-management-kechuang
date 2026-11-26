package io.github.dream07code.innovationspace.common.exception;

import io.github.dream07code.innovationspace.common.api.ApiResponse;
import io.github.dream07code.innovationspace.common.api.ErrorCode;
import io.github.dream07code.innovationspace.config.SchemaUnavailableException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * 把所有异常收口成 {@code {code, message, data: null}}。响应里只放错误码和排查用的字段名，
 * 不带堆栈、异常消息原文和用户输入。
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(SchemaUnavailableException.class)
    public ResponseEntity<ApiResponse<Void>> schemaUnavailable() {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ApiResponse.failure(ErrorCode.SERVICE_UNAVAILABLE));
    }

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiResponse<Void>> apiException(ApiException exception) {
        var builder = ResponseEntity.status(exception.status()).cacheControl(CacheControl.noStore());
        if (exception.status() == 429) {
            builder.header("Retry-After", "60");
        }
        // INVALID_REQUEST 是各接口共用的「内容不合法」出口：只有通用文案时，调用方无从判断是哪个
        // 字段出了问题。异常自带的细节只写字段名与合法范围（不含取值），这里回给调用方。
        if (exception.code() == ErrorCode.INVALID_REQUEST) {
            log.warn("Request payload rejected: {}", exception.getMessage());
            return builder.body(ApiResponse.failure(exception.code(), exception.getMessage()));
        }
        log.debug("Request rejected status={} code={}", exception.status(), exception.code());
        return builder.body(ApiResponse.failure(exception.code()));
    }

    /** {@code @Valid} 没过：把字段级提示拼成一句，形如 {@code title: 标题不能为空; content: 内容不能为空}。 */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException exception,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        String detail = exception.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .collect(Collectors.joining("; "));
        return handleExceptionInternal(
                exception, ApiResponse.failure(ErrorCode.INVALID_REQUEST, detail), headers, status, request);
    }

    /** {@code @RequestParam} / {@code @PathVariable} 上的约束没过，走同一套文案。 */
    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException exception,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        String detail = Stream.concat(
                        exception.getParameterValidationResults().stream()
                                .flatMap(result -> result.getResolvableErrors().stream()),
                        exception.getCrossParameterValidationResults().stream())
                .map(MessageSourceResolvable::getDefaultMessage)
                .filter(Objects::nonNull)
                .collect(Collectors.joining("; "));
        return handleExceptionInternal(
                exception, ApiResponse.failure(ErrorCode.INVALID_REQUEST, detail), headers, status, request);
    }

    /** 唯一键冲突按约束名翻译成业务错误码，调用方才知道是"账号已存在"还是"今天已交过"。 */
    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<ApiResponse<Void>> duplicateKey(DuplicateKeyException exception) {
        String cause = String.valueOf(exception.getMostSpecificCause()).toLowerCase(Locale.ROOT);
        ErrorCode error;
        if (cause.contains("uk_app_user") || cause.contains("member")) {
            error = ErrorCode.ACCOUNT_ALREADY_EXISTS;
        } else if (cause.contains("uk_report") || cause.contains("report")) {
            error = ErrorCode.REPORT_ALREADY_EXISTS;
        } else {
            error = ErrorCode.INVALID_STATE;
        }
        return ResponseEntity.status(409).body(ApiResponse.failure(error));
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception exception,
            Object body,
            HttpHeaders headers,
            HttpStatusCode statusCode,
            WebRequest request) {
        ErrorCode error = switch (statusCode.value()) {
            case 404 -> ErrorCode.NOT_FOUND;
            case 405 -> ErrorCode.METHOD_NOT_ALLOWED;
            default -> statusCode.is5xxServerError() ? ErrorCode.INTERNAL_ERROR : ErrorCode.INVALID_REQUEST;
        };
        return super.handleExceptionInternal(exception, ApiResponse.failure(error), headers, statusCode, request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleUnexpected(Exception exception) {
        // 异常消息可能带输入值，日志里只留类型和调用栈。
        log.error(
                "Unhandled exception type={} stack={}",
                exception.getClass().getName(),
                Arrays.toString(exception.getStackTrace()));
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.failure(ErrorCode.INTERNAL_ERROR));
    }
}
