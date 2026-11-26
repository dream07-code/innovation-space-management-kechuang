package io.github.dream07code.innovationspace.common.util;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.ZoneId;

/**
 * 时间在两层之间的换算：数据库连接会话固定为 UTC，实体里用 {@link LocalDateTime} 存"UTC 的墙上时间"；
 * 对外接口统一按业务时区（Asia/Shanghai）输出带偏移量的 ISO-8601 字符串。
 *
 * <p>之所以不让实体直接用 {@code Instant}：MyBatis 对 {@code LocalDateTime} 的映射最直接，
 * 也不依赖驱动对 {@code TIMESTAMP WITH TIME ZONE} 的处理差异。
 */
public final class TimeFormat {

    /** 业务时区。日报、考核时间窗、排行榜月份都按这个时区解释。 */
    public static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    private TimeFormat() {
    }

    /** 库内 UTC 时间 → 接口输出的业务时区时间。空值原样返回。 */
    public static OffsetDateTime toOffset(LocalDateTime utc) {
        return utc == null ? null : utc.toInstant(ZoneOffset.UTC).atZone(BUSINESS_ZONE).toOffsetDateTime();
    }

    /** 接口传入的带偏移时间 → 库内 UTC 时间。空值原样返回。 */
    public static LocalDateTime toUtcLocal(OffsetDateTime time) {
        return time == null ? null : LocalDateTime.ofInstant(time.toInstant(), ZoneOffset.UTC);
    }

    /** {@link Instant} → 库内 UTC 时间。 */
    public static LocalDateTime toUtcLocal(Instant instant) {
        return instant == null ? null : LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    /** 库内 UTC 时间 → {@link Instant}，给需要做时间比较的业务用。 */
    public static Instant toInstant(LocalDateTime utc) {
        return utc == null ? null : utc.toInstant(ZoneOffset.UTC);
    }
}
