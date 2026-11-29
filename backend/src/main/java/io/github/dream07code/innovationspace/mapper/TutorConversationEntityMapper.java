package io.github.dream07code.innovationspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.github.dream07code.innovationspace.entity.TutorConversationEntity;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 助教会话查询。通用 CRUD 走 BaseMapper；
 * 会话列表/详情（联挂题标题 + 消息数子查询，一条 SQL 带出）写在本模块的 XML 里，
 * 口径与旧 JdbcTemplate 实现逐字一致。
 */
@Mapper
public interface TutorConversationEntityMapper extends BaseMapper<TutorConversationEntity> {

    /** 会话行 + 挂题标题 + 消息条数（列表与详情同构）。 */
    record ConversationSummaryRow(
            Long id,
            Long memberId,
            String title,
            Long problemId,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            String problemTitle,
            Long messageCount) {}

    /** 单个会话（含挂题标题与消息数）；无行返回 null。 */
    ConversationSummaryRow selectConversationSummary(@Param("id") long id);

    /** 本人会话列表，最近更新在前。 */
    List<ConversationSummaryRow> selectConversationSummariesByMember(
            @Param("memberId") long memberId,
            @Param("limit") int limit,
            @Param("offset") int offset);
}
