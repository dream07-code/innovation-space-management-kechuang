package io.github.dream07code.innovationspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.github.dream07code.innovationspace.entity.OjJudgeResultEntity;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * OJ 判题汇总查询。通用读走 BaseMapper（按 submission_id 主键定位）；
 * 写入必须走 upsert：oj_judge_result 对 submission_id 有唯一键，旧实现依赖
 * ON DUPLICATE KEY UPDATE 原子落库，改写为 BaseMapper.insert 会变成
 * DuplicateKeyException 异常路径，必须保留 upsert 语句。
 */
@Mapper
public interface OjJudgeResultEntityMapper extends BaseMapper<OjJudgeResultEntity> {

    /** 判题汇总 upsert（persistJudgeSummary 与 markFailed 共用，字面量与 VALUES 等价）。 */
    int upsertJudgeResult(
            @Param("submissionId") long submissionId,
            @Param("verdict") String verdict,
            @Param("passedTestCases") int passedTestCases,
            @Param("totalTestCases") int totalTestCases,
            @Param("timeMs") int timeMs,
            @Param("memoryKb") int memoryKb,
            @Param("safeError") String safeError,
            @Param("now") LocalDateTime now);
}
