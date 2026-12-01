package io.github.dream07code.innovationspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.github.dream07code.innovationspace.entity.Report;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 日报/周报查询。通用 CRUD 走 BaseMapper（行锁用 wrapper.last("FOR UPDATE")）；
 * 列表的角色范围过滤（管理员全部已提交/负责人所辖/本人/学生本人）写在本模块的 XML 里，
 * 口径与旧实现逐字一致。
 */
@Mapper
public interface ReportMapper extends BaseMapper<Report> {

    /** 报告列表行：报告主体 + 成员姓名/学号（列表要展示，避免逐条回查成员表）。 */
    record ReportListRow(
            Long id,
            Long memberId,
            String memberName,
            String memberStudentNo,
            Long directionId,
            String reportType,
            String status,
            Long currentVersion,
            String scoreStatus,
            Integer finalScore,
            String scoreReason,
            Integer awardedPoints,
            LocalDateTime firstSubmittedAt,
            LocalDateTime updatedAt,
            LocalDateTime editableUntil,
            String rubricVersion,
            LocalDate reportDate,
            LocalDate weekStart,
            LocalDate weekEnd) {}

    Page<ReportListRow> selectReportPage(
            Page<ReportListRow> page,
            @Param("reportType") String reportType,
            @Param("admin") boolean admin,
            @Param("leader") boolean leader,
            @Param("scopeMemberId") Long scopeMemberId,
            @Param("scopes") List<Long> scopes,
            @Param("memberId") Long memberId,
            @Param("directionId") Long directionId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate,
            @Param("status") String status,
            @Param("scoreStatus") String scoreStatus);

    Long selectVersionId(@Param("reportId") long reportId, @Param("version") long version);

    int sumDeltaByReport(@Param("reportId") long reportId);

    /** 积分合计批量行：一次 IN 查出多份报告的 point_ledger 合计（列表页用，消除逐行 SUM 的 N+1）。 */
    record DeltaSumRow(Long reportId, Integer total) {}

    List<DeltaSumRow> selectDeltaSums(@Param("reportIds") List<Long> reportIds);

    /** 版本内容批量行：一次取出多份报告当前版本的内容 JSON。 */
    record ContentRow(Long reportId, Long version, String contentJson) {}

    List<ContentRow> selectContents(@Param("rows") List<ReportListRow> rows);

    /** 评分输入行：报告类型 + 版本内容 JSON（ScoringWorker 调模型前组装）。 */
    record ScoringInputRow(String reportType, String contentJson) {}

    ScoringInputRow selectScoringInput(
            @Param("reportId") long reportId, @Param("versionId") long versionId);
}
