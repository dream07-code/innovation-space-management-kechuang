package io.github.dream07code.innovationspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.github.dream07code.innovationspace.entity.TutorMessageEntity;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 助教会话消息查询。通用 CRUD 走 BaseMapper；
 * 最近消息（先倒序取 limit 条再翻正序）写在本模块的 XML 里，口径与旧实现逐字一致。
 */
@Mapper
public interface TutorMessageEntityMapper extends BaseMapper<TutorMessageEntity> {

    /** 消息行（id 正序返回，便于直接拼进提示词）。 */
    record MessageRow(
            Long id,
            String role,
            String content,
            LocalDateTime createdAt,
            Long quotedMessageId,
            String quotedRole,
            String quotedContent) {}

    /** 最近的 limit 条消息，按 id 正序返回。 */
    List<MessageRow> selectRecentMessages(
            @Param("conversationId") long conversationId, @Param("limit") int limit);
}
