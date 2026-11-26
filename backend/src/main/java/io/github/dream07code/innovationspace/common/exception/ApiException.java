package io.github.dream07code.innovationspace.common.exception;

import io.github.dream07code.innovationspace.common.api.ErrorCode;

/**
 * 业务异常：带着 HTTP 状态码和错误码一路抛到 {@link GlobalExceptionHandler}，
 * 服务层不用再手写 {@code ResponseEntity}。
 *
 * <p>detail 只允许写字段名和合法范围，不能回显用户输入——响应 message 会原样带给调用方。
 */
public class ApiException extends RuntimeException {

    private final ErrorCode code;
    private final int status;

    public ApiException(int status, ErrorCode code) {
        super(code.message());
        this.status = status;
        this.code = code;
    }

    public ApiException(int status, ErrorCode code, String detail) {
        super(code.message() + ": " + detail);
        this.status = status;
        this.code = code;
    }

    /** 400，带可读的排查细节，例如 {@code bad("items[0].score 必须是 1 到 100 的整数")}。 */
    public static ApiException bad(String detail) {
        return new ApiException(400, ErrorCode.INVALID_REQUEST, detail);
    }

    public static ApiException unauthorized() {
        return new ApiException(401, ErrorCode.UNAUTHORIZED);
    }

    public static ApiException forbidden() {
        return new ApiException(403, ErrorCode.FORBIDDEN);
    }

    /** 访问不到的资源统一 404：不区分"不存在"和"不属于你"，避免用 id 探测别人的数据。 */
    public static ApiException notFound() {
        return new ApiException(404, ErrorCode.NOT_FOUND);
    }

    public static ApiException invalidState() {
        return new ApiException(409, ErrorCode.INVALID_STATE);
    }

    public static ApiException versionConflict() {
        return new ApiException(409, ErrorCode.VERSION_CONFLICT);
    }

    public ErrorCode code() {
        return code;
    }

    public int status() {
        return status;
    }
}
