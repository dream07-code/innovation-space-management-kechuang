package io.github.dream07code.innovationspace.service.impl;

import io.github.dream07code.innovationspace.ai.scoring.TutorCancellationRegistry;
import io.github.dream07code.innovationspace.ai.scoring.TutorChatAi;
import io.github.dream07code.innovationspace.ai.scoring.TutorChatRubric;
import io.github.dream07code.innovationspace.common.api.ErrorCode;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import io.github.dream07code.innovationspace.config.properties.ScoringProperties;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.AssessmentProblemService;
import io.github.dream07code.innovationspace.service.TutorChatService;
import io.github.dream07code.innovationspace.tutor.TutorConversation;
import io.github.dream07code.innovationspace.tutor.TutorMessage;
import io.github.dream07code.innovationspace.tutor.TutorRepository;
import io.github.dream07code.innovationspace.tutor.TutorSupport;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
  * 通用 AI 助教实现。
  *
  * <p>与提交助教共用同一个模型与限流，但不读代码、不读判题结果：上下文只有会话关联的题目。
  * 题目由 {@link AssessmentProblemService#get} 按 problemId 取，自带可见性校验，
  * 学生传别人看不到的题目 id 会直接 404，不会把未发布题面送进提示词。
  *
  * <p>会话与消息落库：历史由服务端按 conversationId 从 tutor_message 取最近若干条，
  * 前端不再上传历史。conversationId 为空时自动新建会话并回传 id，
  * 因此「先发第一句」和「点新建再发」在前端是同一条路径。
  *
  * <p>会话绑定题目后不再跟随请求切换：同一会话里前端传别的 problemId 会被忽略，
  * 避免模型在一段对话里同时看到两道题的题面。
  */
@Service
public class TutorChatServiceImpl implements TutorChatService {
    private static final Logger log = LoggerFactory.getLogger(TutorChatServiceImpl.class);
    /** 提示词里最多带最近 12 条消息（约 6 轮），够承接上下文又不至于把提示词撑爆。 */
    private static final int MAX_HISTORY_MESSAGES = 12;
    /** 单条历史进提示词时的上限。 */
    private static final int MAX_TURN_CHARS = 2000;
    /** 落库上限：比提示词上限宽，学生刷新后看到的仍是完整回答。 */
    private static final int MAX_CONTENT_CHARS = 8000;
    private static final int MAX_MESSAGE_CHARS = 1000;
    private static final int MAX_QUOTED_PREVIEW_CHARS = 500;
    private static final int MAX_QUOTED_PROMPT_CHARS = 1000;
    private static final int MAX_REQUEST_ID_CHARS = 64;
    private static final long AI_WAIT_SECONDS = 20;
    private static final String NOT_ENABLED =
            "AI 助教未启用：需要 AI_SCORING_ENABLED=true 与 AI_PROVIDER=openai-compatible。";

    private final TutorRepository repository;
    private final AssessmentProblemService problems;
    private final TutorChatAi ai;
    private final ScoringProperties aiProperties;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final Semaphore aiSlots;
    private final TutorCancellationRegistry cancellation;

    public TutorChatServiceImpl(
            TutorRepository repository,
            AssessmentProblemService problems,
            TutorChatAi ai,
            ScoringProperties aiProperties,
            Clock clock,
            PlatformTransactionManager manager) {
        this(repository, problems, ai, aiProperties, clock, manager, new TutorCancellationRegistry());
    }

    @Autowired
    public TutorChatServiceImpl(
            TutorRepository repository,
            AssessmentProblemService problems,
            TutorChatAi ai,
            ScoringProperties aiProperties,
            Clock clock,
            PlatformTransactionManager manager,
            TutorCancellationRegistry cancellation) {
        this.repository = repository;
        this.problems = problems;
        this.ai = ai;
        this.aiProperties = aiProperties;
        this.clock = clock;
        this.tx = new TransactionTemplate(manager);
        this.aiSlots = new Semaphore(Math.max(2, aiProperties.getMaxConcurrency()));
        this.cancellation = cancellation;
    }

    @Override
    public Map<String, Object> chat(Map<String, Object> request, SessionPrincipal actor) {
        long memberId = requireMember(actor);
        var body = request == null ? Map.<String, Object>of() : request;
        String message = text(body.get("message"));
        if (message.isBlank())
            throw new ApiException(400, ErrorCode.INVALID_REQUEST, "message is required");
        String question = cap(message, MAX_MESSAGE_CHARS);
        Long conversationIdParam = parseOptionalId(body.get("conversationId"), "conversationId");
        Long quotedMessageId = parseOptionalId(body.get("quotedMessageId"), "quotedMessageId");
        if (quotedMessageId != null && conversationIdParam == null) {
            throw new ApiException(
                    400, ErrorCode.INVALID_REQUEST, "quotedMessageId requires conversationId");
        }
        String requestId = parseOptionalRequestId(body.get("requestId"));
        TutorCancellationRegistry.ActiveCall call =
                requestId == null ? null : cancellation.begin(actor.userId(), requestId);
        if (call != null && call.isCancelled()) {
            return cancelledResponse(null, null, null, null);
        }

        var resolved = conversation(body, conversationIdParam, actor, memberId, question);
        var conversation = resolved.conversation();

        QuotedResolved quoted = resolveQuote(conversation.id(), quotedMessageId);

        // 历史必须在写入本次提问之前读：否则提示词里会出现两条相同的问题。
        var history = history(conversation.id());
        long userMessageId = storeUserMessage(conversation.id(), question, quoted);
        if (call != null) {
            call.attachConversation(conversation.id(), userMessageId);
        }

        var input =
                new TutorChatAi.ChatInput(
                        problem(resolved.problemRow()),
                        history,
                        question,
                        quoted == null ? null : quoted.forPrompt());

        var out = new LinkedHashMap<String, Object>();
        out.put("conversationId", String.valueOf(conversation.id()));
        out.put("conversationTitle", conversation.title());
        out.put("userMessageId", String.valueOf(userMessageId));
        out.put("assistantMessageId", null);
        out.put("quotedMessage", quoted == null ? null : quoted.view());
        out.put("cancelled", false);
        out.put("promptVersion", TutorChatRubric.VERSION);
        out.put("generatedAt", TutorSupport.time(clock.instant()));

        if (call != null && call.isCancelled()) {
            return markCancelled(out);
        }

        if (!aiProperties.isEnabled() || !"openai-compatible".equals(aiProperties.getProvider())) {
            out.put("available", false);
            out.put("reply", null);
            out.put("model", null);
            out.put("error", NOT_ENABLED);
            return out;
        }

        boolean acquired;
        try {
            acquired = aiSlots.tryAcquire(AI_WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException error) {
            if (call != null && call.isCancelled()) {
                return markCancelled(out);
            }
            Thread.currentThread().interrupt();
            acquired = false;
        }
        if (call != null && call.isCancelled()) {
            if (acquired) aiSlots.release();
            return markCancelled(out);
        }
        if (!acquired) {
            out.put("available", false);
            out.put("reply", null);
            out.put("model", null);
            out.put("error", "AI 助教繁忙，请稍后重试。");
            return out;
        }
        try {
            if (call != null && !call.attachCurrentThread()) {
                return markCancelled(out);
            }
            TutorChatAi.Reply reply;
            try {
                reply = ai.chat(input);
            } finally {
                cancellation.detachThread(call);
            }
            if (call != null && call.isCancelled()) {
                return markCancelled(out);
            }
            long assistantMessageId = storeAssistant(conversation.id(), reply.content());
            if (call != null && !call.commitAssistant(assistantMessageId)) {
                deleteMessageQuietly(conversation.id(), assistantMessageId);
                return markCancelled(out);
            }
            out.put("available", true);
            out.put("reply", reply.content());
            out.put("model", reply.model());
            out.put("assistantMessageId", String.valueOf(assistantMessageId));
            return out;
        } catch (TutorChatAi.Cancelled error) {
            log.debug("AI tutor chat cancelled: {}", error.getMessage());
            return markCancelled(out);
        } catch (TutorChatAi.Unavailable error) {
            if (call != null && call.isCancelled()) {
                return markCancelled(out);
            }
            log.warn("AI tutor chat unavailable: {}", error.getMessage());
            out.put("available", false);
            out.put("reply", null);
            out.put("model", null);
            out.put("error", "AI 助教暂不可用，请稍后重试。");
            return out;
        } finally {
            aiSlots.release();
        }
    }

    @Override
    public Map<String, Object> cancel(Map<String, Object> request, SessionPrincipal actor) {
        requireMember(actor);
        var body = request == null ? Map.<String, Object>of() : request;
        String requestId = parseOptionalRequestId(body.get("requestId"));
        if (requestId == null) {
            throw new ApiException(400, ErrorCode.INVALID_REQUEST, "requestId is required");
        }
        var result = cancellation.cancel(actor.userId(), requestId);
        if (result.conversationId() != null && result.assistantMessageId() != null) {
            deleteMessageQuietly(result.conversationId(), result.assistantMessageId());
        }
        var out = new LinkedHashMap<String, Object>();
        out.put("cancelled", true);
        out.put(
                "conversationId",
                result.conversationId() == null ? null : String.valueOf(result.conversationId()));
        out.put(
                "userMessageId",
                result.userMessageId() == null ? null : String.valueOf(result.userMessageId()));
        return out;
    }

    private Map<String, Object> cancelledResponse(
            Long conversationId, String title, Long userMessageId, Map<String, Object> quotedView) {
        var out = new LinkedHashMap<String, Object>();
        out.put("conversationId", conversationId == null ? null : String.valueOf(conversationId));
        out.put("conversationTitle", title);
        out.put("userMessageId", userMessageId == null ? null : String.valueOf(userMessageId));
        out.put("assistantMessageId", null);
        out.put("quotedMessage", quotedView);
        out.put("promptVersion", TutorChatRubric.VERSION);
        out.put("generatedAt", TutorSupport.time(clock.instant()));
        return markCancelled(out);
    }

    private static Map<String, Object> markCancelled(Map<String, Object> out) {
        out.put("available", false);
        out.put("cancelled", true);
        out.put("reply", null);
        out.put("model", null);
        out.put("assistantMessageId", null);
        out.put("error", null);
        return out;
    }

    private QuotedResolved resolveQuote(long conversationId, Long quotedMessageId) {
        if (quotedMessageId == null) return null;
        var found =
                repository
                        .findMessage(conversationId, quotedMessageId)
                        .orElseThrow(() -> new ApiException(404, ErrorCode.NOT_FOUND));
        String role = TutorSupport.lower(found.role());
        if (!"user".equals(role) && !"assistant".equals(role)) {
            throw new ApiException(404, ErrorCode.NOT_FOUND);
        }
        String rawContent = text(found.content());
        if (rawContent.isBlank()) {
            throw new ApiException(404, ErrorCode.NOT_FOUND);
        }
        String preview = cap(rawContent, MAX_QUOTED_PREVIEW_CHARS);
        var forPrompt = new TutorChatAi.QuotedMessage(role, cap(rawContent, MAX_QUOTED_PROMPT_CHARS));
        var view = new LinkedHashMap<String, Object>();
        view.put("id", String.valueOf(found.id()));
        view.put("role", role);
        view.put("content", preview);
        return new QuotedResolved(found.id(), role, preview, forPrompt, view);
    }

    private record QuotedResolved(
            long id,
            String role,
            String preview,
            TutorChatAi.QuotedMessage forPrompt,
            Map<String, Object> view) {}

    /**
      * 定位会话：给了 id 就取本人的会话（别人的 id 一律 404），没给就新建。
      *
      * <p>这里只做会话本身的读写；本次提问由调用方在读完历史之后写入，
      * 避免新问题同时出现在「历史」和「本轮问题」里。题面顺带返回，避免同一题查两遍。
      */
    private Resolved conversation(
            Map<String, Object> body,
            Long conversationId,
            SessionPrincipal actor,
            long memberId,
            String question) {
        var now = clock.instant();

        if (conversationId != null) {
            var existing =
                    repository
                            .findConversation(conversationId)
                            .map(
                                    summary -> {
                                        if (summary.conversation().memberId() != memberId)
                                            throw new ApiException(404, ErrorCode.NOT_FOUND);
                                        return summary.conversation();
                                    })
                            .orElseThrow(() -> new ApiException(404, ErrorCode.NOT_FOUND));

            Long problemId = existing.problemId();
            // 题目可能已退役或被删除：老会话不该因此整段打不开，读不到题面就降级成纯知识点问答。
            Map<String, Object> problemRow = problemId == null ? null : visibleProblem(problemId, actor);
            // 只有还没绑定题目的会话才接受本次请求里的 problemId，绑定后不再切换上下文。
            if (problemId == null) {
                var requested = optionalProblem(body.get("problemId"), actor);
                if (requested != null) {
                    problemId = requested.id();
                    problemRow = requested.row();
                    repository.setConversationProblem(existing.id(), problemId, now);
                }
            }
            var conversation =
                    new TutorConversation(
                            existing.id(),
                            existing.memberId(),
                            existing.title(),
                            problemId,
                            existing.createdAt(),
                            now);
            return new Resolved(conversation, problemRow);
        }

        var requested = optionalProblem(body.get("problemId"), actor);
        Long problemId = requested == null ? null : requested.id();
        String title = TutorSupport.titleFrom(question);
        long id = repository.createConversation(memberId, title, problemId, now);
        return new Resolved(
                new TutorConversation(id, memberId, title, problemId, now, now),
                requested == null ? null : requested.row());
    }

    /** 已解析的会话与题面：题面只查一次，后续拼提示词直接用。 */
    private record Resolved(TutorConversation conversation, Map<String, Object> problemRow) {}

    /** 合法的题目 id 与它的题面行。 */
    private record ProblemRef(long id, Map<String, Object> row) {}

    private long storeUserMessage(long conversationId, String question, QuotedResolved quoted) {
        var now = clock.instant();
        Long id =
                tx.execute(
                        status -> {
                            long messageId;
                            if (quoted == null) {
                                messageId =
                                        repository.appendMessage(
                                                conversationId,
                                                "user",
                                                cap(question, MAX_CONTENT_CHARS),
                                                now);
                            } else {
                                messageId =
                                        repository.appendMessage(
                                                conversationId,
                                                "user",
                                                cap(question, MAX_CONTENT_CHARS),
                                                quoted.id(),
                                                quoted.role(),
                                                quoted.preview(),
                                                now);
                            }
                            repository.touchConversation(conversationId, now);
                            return messageId;
                        });
        return id == null ? 0L : id;
    }

    /** 只取最近若干条，且逐条截断：历史是提示词输入，不是事实来源。 */
    private List<TutorChatAi.Turn> history(long conversationId) {
        List<TutorMessage> rows = repository.recentMessages(conversationId, MAX_HISTORY_MESSAGES);
        var turns = new ArrayList<TutorChatAi.Turn>(rows.size());
        for (var row : rows) {
            String role = TutorSupport.lower(row.role());
            if (!"user".equals(role) && !"assistant".equals(role)) continue;
            String content = text(row.content());
            if (content.isBlank()) continue;
            turns.add(new TutorChatAi.Turn(role, cap(content, MAX_TURN_CHARS)));
        }
        return List.copyOf(turns);
    }

    private long storeAssistant(long conversationId, String content) {
        var now = clock.instant();
        Long id =
                tx.execute(
                        status -> {
                            long messageId =
                                    repository.appendMessage(
                                            conversationId,
                                            "assistant",
                                            cap(content, MAX_CONTENT_CHARS),
                                            now);
                            repository.touchConversation(conversationId, now);
                            return messageId;
                        });
        return id == null ? 0L : id;
    }

    private void deleteMessageQuietly(long conversationId, long messageId) {
        try {
            tx.execute(
                    status -> {
                        repository.deleteMessages(conversationId, List.of(messageId));
                        return null;
                    });
        } catch (RuntimeException error) {
            log.warn(
                    "Failed to rollback cancelled assistant message {} in conversation {}: {}",
                    messageId,
                    conversationId,
                    error.getMessage());
        }
    }

    /** problemId 可空；给了就必须是合法 id 且当前角色可见（get 内部做可见性校验）。 */
    private TutorChatAi.Problem problem(Map<String, Object> row) {
        if (row == null) return null;
        return new TutorChatAi.Problem(
                string(row.get("title")),
                string(row.get("difficulty")),
                string(row.get("description")),
                string(row.get("inputFormat")),
                string(row.get("outputFormat")),
                string(row.get("tags")),
                string(row.get("functionName")),
                join(row.get("parameterTypes")),
                string(row.get("returnType")),
                join(row.get("allowedLanguages")));
    }

    private ProblemRef optionalProblem(Object raw, SessionPrincipal actor) {
        String value = text(raw);
        if (value.isBlank()) return null;
        if (!TutorSupport.isId(value))
            throw new ApiException(400, ErrorCode.INVALID_REQUEST, "problemId is invalid");
        long problemId = Long.parseLong(value);
        return new ProblemRef(problemId, problems.get(problemId, actor));
    }

    /**
      * 会话里已绑定的题目：学生现在看不到（退役、下架、被删）时返回 null，而不是抛 404。
      *
      * <p>这与「请求里带不可见 problemId」不同：那是学生主动试探，必须 404；
      * 这里是历史上下文失效，丢掉题面继续问答才是可用行为。
      */
    private Map<String, Object> visibleProblem(long problemId, SessionPrincipal actor) {
        try {
            return problems.get(problemId, actor);
        } catch (ApiException error) {
            if (error.status() == 404) return null;
            throw error;
        }
    }

    private static Long parseOptionalId(Object raw, String field) {
        String value = text(raw);
        if (value.isBlank()) return null;
        if (!TutorSupport.isId(value))
            throw new ApiException(400, ErrorCode.INVALID_REQUEST, field + " is invalid");
        return Long.valueOf(value);
    }

    private static String parseOptionalRequestId(Object raw) {
        String value = text(raw);
        if (value.isBlank()) return null;
        if (value.length() > MAX_REQUEST_ID_CHARS) {
            throw new ApiException(400, ErrorCode.INVALID_REQUEST, "requestId is too long");
        }
        return value;
    }

    private static long requireMember(SessionPrincipal actor) {
        if (actor == null || actor.memberId() == null) throw new ApiException(403, ErrorCode.FORBIDDEN);
        return actor.memberId();
    }

    /** parameterTypes 在题库里是数组，提示词里拼成 int,int 比 [int, int] 更易读。 */
    private static String join(Object value) {
        if (value instanceof List<?> list) {
            var parts = new ArrayList<String>(list.size());
            for (Object item : list) parts.add(string(item));
            return String.join(",", parts);
        }
        return string(value);
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static String string(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static String cap(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
