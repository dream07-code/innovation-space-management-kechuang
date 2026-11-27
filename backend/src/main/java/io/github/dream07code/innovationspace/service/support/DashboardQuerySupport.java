package io.github.dream07code.innovationspace.service.support;

import io.github.dream07code.innovationspace.dto.DashboardRange;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** 看板查询的时间换算与完成率计算。库内时间一律 UTC，业务日按 Asia/Shanghai 解释。 */
public final class DashboardQuerySupport {

    public static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    private DashboardQuerySupport() {
    }

    /** 统计窗口起点：业务日 00:00（Asia/Shanghai）对应的库内 UTC 时间。 */
    public static LocalDateTime utcStart(DashboardRange range) {
        return LocalDateTime.ofInstant(
                range.fromInclusive().atStartOfDay(BUSINESS_ZONE).toInstant(), ZoneOffset.UTC);
    }

    /** 统计窗口终点（排他）：最后一天的次日 00:00（业务时区）。 */
    public static LocalDateTime utcEndExclusive(DashboardRange range) {
        return LocalDateTime.ofInstant(
                range.toInclusive().plusDays(1).atStartOfDay(BUSINESS_ZONE).toInstant(), ZoneOffset.UTC);
    }

    /** 库内 UTC 时间 → 业务时区的日历日。 */
    public static LocalDate businessDate(LocalDateTime utc) {
        return utc.toInstant(ZoneOffset.UTC).atZone(BUSINESS_ZONE).toLocalDate();
    }

    /** 完成率：min(完成/可能, 1)，保留两位小数；可能为 0 时取 0。 */
    public static double rate(long completed, long possible) {
        if (possible <= 0) {
            return 0D;
        }
        return Math.round(Math.min(1D, completed / (double) possible) * 10000D) / 100D;
    }
}
