package io.github.dream07code.innovationspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.github.dream07code.innovationspace.entity.AssessmentProblem;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 题库查询。通用 CRUD 走 BaseMapper（行锁用 wrapper.last("FOR UPDATE")）；
 * 列表的条件过滤（学生可见性、关键词、二元组模糊回退、挂题 id 过滤）写在本模块的 XML 里。
 */
@Mapper
public interface AssessmentProblemMapper extends BaseMapper<AssessmentProblem> {

    /**
     * 题库分页：一页整行一次查出（列表条目与详情同构，不再逐题回查）。
     *
     * @param studentMode 学生视角：只看已发布 + 本人 AI 专属题（mine=true 时只看本人）
     * @param status      管理视角的状态筛选；学生视角忽略（固定 PUBLISHED）
     */
    Page<AssessmentProblem> selectProblemPage(
            Page<AssessmentProblem> page,
            @Param("studentMode") boolean studentMode,
            @Param("mine") boolean mine,
            @Param("memberId") Long memberId,
            @Param("status") String status,
            @Param("difficulty") String difficulty,
            @Param("ids") List<Long> ids,
            @Param("terms") List<String> terms);
}
