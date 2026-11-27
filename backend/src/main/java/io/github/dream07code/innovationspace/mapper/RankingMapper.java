package io.github.dream07code.innovationspace.mapper;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.github.dream07code.innovationspace.vo.RankingEntryVO;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 排行榜查询。榜单按姓名收成一行：同名成员的历史数据里常有多个档案（同一场景被反复建人），
 * 按 member.id 出榜会把同一个人的分数拆开还重复占行——所以取该姓名下积分最高的档案作代表，
 * 同分取 id 小的，保证同一份数据每次排序一致；积分不做跨档案相加，避免重复建人把分堆高。
 * 窗口参数为 null 表示总榜（不筛时间）。
 */
@Mapper
public interface RankingMapper {

    /** 排行榜行（去重后，带 RANK 名次），按 points DESC, memberId ASC 排序分页。 */
    Page<RankingEntryVO> selectRankingPage(
            Page<RankingEntryVO> page,
            @Param("direction") Long direction,
            @Param("fromUtc") LocalDateTime fromUtc,
            @Param("toUtc") LocalDateTime toUtc);

    /** 榜单集合总人数（去重后）。 */
    long countRanked(
            @Param("direction") Long direction,
            @Param("fromUtc") LocalDateTime fromUtc,
            @Param("toUtc") LocalDateTime toUtc);

    /** 比给定积分高的人数，用于「我的排名」（名次 = 高于我的人数 + 1）。 */
    long countAbove(
            @Param("points") long points,
            @Param("direction") Long direction,
            @Param("fromUtc") LocalDateTime fromUtc,
            @Param("toUtc") LocalDateTime toUtc);
}
