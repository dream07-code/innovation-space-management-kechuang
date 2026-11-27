package io.github.dream07code.innovationspace.vo;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 排行榜页。除分页字段外还带统计口径（period/month）与统计时间 asOf，
 * 前端要把口径展示在榜单标题旁。
 */
public record RankingPageVO(
        List<RankingEntryVO> items,
        int page,
        int size,
        int total,
        String period,
        String month,
        OffsetDateTime asOf) {
}
