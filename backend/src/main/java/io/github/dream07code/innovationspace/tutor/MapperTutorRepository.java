package io.github.dream07code.innovationspace.tutor;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.github.dream07code.innovationspace.entity.TutorConversationEntity;
import io.github.dream07code.innovationspace.entity.TutorLearningProfile;
import io.github.dream07code.innovationspace.entity.TutorMessageEntity;
import io.github.dream07code.innovationspace.mapper.TutorConversationEntityMapper;
import io.github.dream07code.innovationspace.mapper.TutorLearningProfileMapper;
import io.github.dream07code.innovationspace.mapper.TutorMessageEntityMapper;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/**
  * 助教相关表的 MyBatis-Plus 实现（替代旧 JdbcTemplate 版）。
  *
  * <p>只做存取，不做业务判断：越权、截断、聚合口径都在服务层/聚合器里，
  * 这样单测不需要起数据库。JSON 列（标签、薄弱点、推荐）按字符串读写，
  * 读回来再解析成字符串列表，坏数据当空列表处理，不把脏结构带进接口。
  *
  * <p>画像快照对 member_id 唯一键的 upsert 保留 ON DUPLICATE KEY UPDATE 语句，
  * 不能用 BaseMapper.insert 替代。
  */
@Repository
public class MapperTutorRepository implements TutorRepository {
    private final TutorConversationEntityMapper conversations;
    private final TutorMessageEntityMapper messages;
    private final TutorLearningProfileMapper profiles;
    private final JsonMapper json = JsonMapper.builder().build();

    public MapperTutorRepository(
            TutorConversationEntityMapper conversations,
            TutorMessageEntityMapper messages,
            TutorLearningProfileMapper profiles) {
        this.conversations = conversations;
        this.messages = messages;
        this.profiles = profiles;
    }

    @Override
    public long createConversation(long memberId, String title, Long problemId, Instant now) {
        var row = new TutorConversationEntity();
        row.setMemberId(memberId);
        row.setTitle(title);
        row.setProblemId(problemId);
        LocalDateTime stamp = toLocal(now);
        row.setCreatedAt(stamp);
        row.setUpdatedAt(stamp);
        conversations.insert(row); // MP 回填 AUTO 主键
        var key = row.getId();
        if (key == null) {
            throw new IllegalStateException("tutor_conversation insert returned no key");
        }
        return key;
    }

    @Override
    public Optional<TutorConversationSummary> findConversation(long conversationId) {
        var row = conversations.selectConversationSummary(conversationId);
        return row == null ? Optional.empty() : Optional.of(summary(row));
    }

    @Override
    public List<TutorConversationSummary> listConversations(long memberId, int limit, int offset) {
        var out = new ArrayList<TutorConversationSummary>();
        for (var row : conversations.selectConversationSummariesByMember(memberId, limit, offset)) {
            out.add(summary(row));
        }
        return out;
    }

    @Override
    public long countConversations(long memberId) {
        Long total =
                conversations.selectCount(
                        Wrappers.<TutorConversationEntity>lambdaQuery()
                                        .eq(TutorConversationEntity::getMemberId, memberId));
        return total == null ? 0L : total;
    }

    @Override
    public void renameConversation(long conversationId, String title, Instant now) {
        conversations.update(
                null,
                Wrappers.<TutorConversationEntity>lambdaUpdate()
                                .set(TutorConversationEntity::getTitle, title)
                                .set(TutorConversationEntity::getUpdatedAt, toLocal(now))
                                .eq(TutorConversationEntity::getId, conversationId));
    }

    @Override
    public void setConversationProblem(long conversationId, long problemId, Instant now) {
        conversations.update(
                null,
                Wrappers.<TutorConversationEntity>lambdaUpdate()
                                .set(TutorConversationEntity::getProblemId, problemId)
                                .set(TutorConversationEntity::getUpdatedAt, toLocal(now))
                                .eq(TutorConversationEntity::getId, conversationId));
    }

    @Override
    public void deleteConversation(long conversationId) {
        // 消息由外键 ON DELETE CASCADE 一起删，这里不手工删消息表。
        conversations.delete(
                Wrappers.<TutorConversationEntity>lambdaQuery()
                                .eq(TutorConversationEntity::getId, conversationId));
    }

    @Override
    public void touchConversation(long conversationId, Instant now) {
        conversations.update(
                null,
                Wrappers.<TutorConversationEntity>lambdaUpdate()
                                .set(TutorConversationEntity::getUpdatedAt, toLocal(now))
                                .eq(TutorConversationEntity::getId, conversationId));
    }

    @Override
    public long appendMessage(long conversationId, String role, String content, Instant now) {
        return appendMessage(conversationId, role, content, null, null, null, now);
    }

    @Override
    public long appendMessage(
            long conversationId,
            String role,
            String content,
            Long quotedMessageId,
            String quotedRole,
            String quotedContent,
            Instant now) {
        var row = new TutorMessageEntity();
        row.setConversationId(conversationId);
        row.setRole(role);
        row.setContent(content);
        row.setQuotedMessageId(quotedMessageId);
        row.setQuotedRole(quotedRole);
        row.setQuotedContent(quotedContent);
        row.setCreatedAt(toLocal(now));
        messages.insert(row); // MP 回填 AUTO 主键
        var key = row.getId();
        if (key == null) {
            throw new IllegalStateException("tutor_message insert returned no key");
        }
        return key;
    }

    @Override
    public Optional<TutorMessage> findMessage(long conversationId, long messageId) {
        TutorMessageEntity row =
                messages.selectOne(
                        Wrappers.<TutorMessageEntity>lambdaQuery()
                                .eq(TutorMessageEntity::getConversationId, conversationId)
                                .eq(TutorMessageEntity::getId, messageId)
                                .last("LIMIT 1"));
        if (row == null) return Optional.empty();
        return Optional.of(
                new TutorMessage(
                        row.getId(),
                        row.getRole(),
                        row.getContent(),
                        toInstant(row.getCreatedAt()),
                        row.getQuotedMessageId(),
                        row.getQuotedRole(),
                        row.getQuotedContent()));
    }

    @Override
    public void deleteMessages(long conversationId, List<Long> messageIds) {
        if (messageIds == null || messageIds.isEmpty()) return;
        messages.delete(
                Wrappers.<TutorMessageEntity>lambdaQuery()
                        .eq(TutorMessageEntity::getConversationId, conversationId)
                        .in(TutorMessageEntity::getId, messageIds));
    }

    @Override
    public List<TutorMessage> recentMessages(long conversationId, int limit) {
        var out = new ArrayList<TutorMessage>();
        // 先取最近 limit 条（倒序），再翻回正序：历史只需要最近若干轮，不必把整段对话读出来。
        for (var row : messages.selectRecentMessages(conversationId, limit)) {
            out.add(
                    new TutorMessage(
                            row.id(),
                            row.role(),
                            row.content(),
                            toInstant(row.createdAt()),
                            row.quotedMessageId(),
                            row.quotedRole(),
                            row.quotedContent()));
        }
        return out;
    }

    @Override
    public long countMessages(long conversationId) {
        Long total =
                messages.selectCount(
                        Wrappers.<TutorMessageEntity>lambdaQuery()
                                        .eq(TutorMessageEntity::getConversationId, conversationId));
        return total == null ? 0L : total;
    }

    @Override
    public List<AttemptedProblem> attemptedProblems(long memberId) {
        var out = new ArrayList<AttemptedProblem>();
        for (var row : profiles.selectAttemptedProblems(memberId)) {
            out.add(
                    new AttemptedProblem(
                            row.id(),
                            row.title(),
                            row.difficulty(),
                            tags(row.tags()),
                            row.submissions(),
                            row.accepted() != null && row.accepted() == 1,
                            toInstant(row.lastSubmittedAt())));
        }
        return out;
    }

    @Override
    public int practiceAttemptCount(long memberId) {
        return profiles.selectPracticeAttemptCount(memberId);
    }

    @Override
    public Integer averagePublishedScore(long memberId) {
        return profiles.selectAveragePublishedScore(memberId, memberId);
    }

    @Override
    public List<CandidateProblem> publishedProblems(long memberId, int limit) {
        var out = new ArrayList<CandidateProblem>();
        for (var row : profiles.selectPublishedProblems(memberId, limit)) {
            out.add(new CandidateProblem(row.id(), row.title(), row.difficulty(), tags(row.tags())));
        }
        return out;
    }

    @Override
    public void saveProfile(LearningProfile profile) {
        profiles.upsertProfile(
                profile.memberId(),
                profile.attemptedProblems(),
                profile.passedProblems(),
                profile.passRate(),
                profile.submissionCount(),
                profile.averageScore(),
                profile.lastSubmittedAt() == null ? null : toLocal(profile.lastSubmittedAt()),
                json.writeValueAsString(profile.weakPoints()),
                json.writeValueAsString(profile.recommendations()),
                toLocal(profile.snapshotAt()));
    }

    @Override
    public void deleteProfile(long memberId) {
        profiles.delete(
                Wrappers.<TutorLearningProfile>lambdaQuery()
                                .eq(TutorLearningProfile::getMemberId, memberId));
    }

    // ---- 装配 ------------------------------------------------------------

    private TutorConversationSummary summary(TutorConversationEntityMapper.ConversationSummaryRow row) {
        return new TutorConversationSummary(
                new TutorConversation(
                        row.id(),
                        row.memberId(),
                        row.title(),
                        row.problemId(),
                        toInstant(row.createdAt()),
                        toInstant(row.updatedAt())),
                row.problemTitle(),
                row.messageCount());
    }

    private List<String> tags(String raw) {
        if (raw == null) return List.of();
        try {
            var parsed = (List<Object>) json.readValue(raw, List.class);
            var out = new ArrayList<String>(parsed.size());
            for (Object item : parsed) if (item != null) out.add(String.valueOf(item));
            return out;
        } catch (RuntimeException error) {
            // 标签是展示用数据，坏行不应让整个画像 500；当作没有标签处理。
            return List.of();
        }
    }

    private static LocalDateTime toLocal(Instant value) {
        return value == null ? null : LocalDateTime.ofInstant(value, ZoneOffset.UTC);
    }

    private static Instant toInstant(LocalDateTime value) {
        return value == null ? null : value.toInstant(ZoneOffset.UTC);
    }
}
