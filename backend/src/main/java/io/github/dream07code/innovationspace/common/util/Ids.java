package io.github.dream07code.innovationspace.common.util;

import io.github.dream07code.innovationspace.common.api.ErrorCode;
import io.github.dream07code.innovationspace.common.exception.ApiException;

import java.util.regex.Pattern;

/**
 * 路径 / 查询串里的 id 解析。契约里 id 是十进制字符串，不允许前导零、符号和非数字，
 * 这样"1"和"01"不会指向同一资源，日志和幂等键也能按原文精确匹配。
 */
public final class Ids {

    private static final Pattern DECIMAL_ID = Pattern.compile("[1-9][0-9]{0,18}");

    private Ids() {
    }

    /** 解析必填 id，格式不合法直接 400。 */
    public static long requireId(String value) {
        if (value == null || !DECIMAL_ID.matcher(value).matches()) {
            throw ApiException.bad("id 必须是不带前导零的正十进制整数");
        }
        return Long.parseLong(value);
    }

    /** 解析可选 id：传了就必须合法，没传返回 null。 */
    public static Long optionalId(String value) {
        return value == null ? null : requireId(value);
    }
}
