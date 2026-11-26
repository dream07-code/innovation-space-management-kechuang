package io.github.dream07code.innovationspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.github.dream07code.innovationspace.entity.ReportScoringTask;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** report_scoring_task 表的 MyBatis-Plus 通用 Mapper。 */
@Mapper
public interface ReportScoringTaskMapper extends BaseMapper<ReportScoringTask> {

    /**
     * 把某学生的在途评分任务全部置 STALE（移出、恢复、清零积分时调用）：
     * 僵尸任务事后又把分加回来会造成口径不一致，必须在动积分的同时作废。
     */
    int markStaleForMember(
            @Param("memberId") long memberId,
            @Param("errorCode") String errorCode,
            @Param("at") LocalDateTime at);
}
