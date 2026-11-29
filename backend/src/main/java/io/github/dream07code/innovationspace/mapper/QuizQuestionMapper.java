package io.github.dream07code.innovationspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.github.dream07code.innovationspace.entity.QuizQuestion;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 客观题查询。通用 CRUD 走 BaseMapper；
 * 分页过滤（挂题 id 精准回填、类型/状态/关键词）与发布联动 UPDATE JOIN 写在本模块的 XML 里。
 */
@Mapper
public interface QuizQuestionMapper extends BaseMapper<QuizQuestion> {

    /** 客观题分页：id 精准回填、类型、状态（缺省排除 RETIRED）、题干关键词，整页一次查出。 */
    Page<QuizQuestion> selectQuestionPage(
            Page<QuizQuestion> page,
            @Param("ids") List<Long> ids,
            @Param("type") String type,
            @Param("status") String status,
            @Param("keyword") String keyword);

    /** 发布考核时把挂着的 DRAFT 客观题置为 PUBLISHED（杜绝交卷后改答案翻盘），返回更新数。 */
    int publishDraftQuestionsByAssessment(
            @Param("assessmentId") long assessmentId, @Param("now") LocalDateTime now);
}
