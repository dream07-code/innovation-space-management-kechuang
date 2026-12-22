package io.github.dream07code.innovationspace.controller;

import io.github.dream07code.innovationspace.common.api.ApiResponse;
import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.security.CurrentUser;
import io.github.dream07code.innovationspace.security.IdempotentResponse;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.LearningProfileService;
import io.github.dream07code.innovationspace.service.TutorChatService;
import io.github.dream07code.innovationspace.service.TutorConversationService;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 助教：对话、会话管理与学习画像。
 *
 * <p>与按提交追问的 {@code /assessment-submissions/{id}/tutor} 是两条独立入口：
 * 这里不绑定提交，上下文只有会话关联的题目（可空），历史存在 tutor_message 里。
 */
@RestController
@RequestMapping("/api/v1/tutor")
public class TutorController {

    private final TutorChatService chat;
    private final TutorConversationService conversations;
    private final LearningProfileService profiles;

    public TutorController(
            TutorChatService chat,
            TutorConversationService conversations,
            LearningProfileService profiles) {
        this.chat = chat;
        this.conversations = conversations;
        this.profiles = profiles;
    }

    @PostMapping("/chat")
    public ApiResponse<Map<String, Object>> chat(
            @RequestBody Map<String, Object> request, @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(chat.chat(request, actor));
    }

    @PostMapping("/chat/cancel")
    public ApiResponse<Map<String, Object>> cancelChat(
            @RequestBody Map<String, Object> request, @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(chat.cancel(request, actor));
    }

    @GetMapping("/conversations")
    public ApiResponse<PageResult<Map<String, Object>>> conversations(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(conversations.list(actor, page, size));
    }

    @PostMapping("/conversations")
    public ResponseEntity<ApiResponse<Map<String, Object>>> createConversation(
            @RequestBody(required = false) Map<String, Object> request,
            @RequestHeader("Idempotency-Key") String key,
            @CurrentUser SessionPrincipal actor) {
        IdempotentResponse<Map<String, Object>> result =
                conversations.create(request, actor, key);
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @GetMapping("/conversations/{conversationId}/messages")
    public ApiResponse<Map<String, Object>> messages(
            @PathVariable long conversationId, @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(conversations.messages(conversationId, actor));
    }

    @PatchMapping("/conversations/{conversationId}")
    public ApiResponse<Map<String, Object>> rename(
            @PathVariable long conversationId,
            @RequestBody Map<String, Object> request,
            @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(conversations.rename(conversationId, request, actor));
    }

    @PostMapping("/conversations/{conversationId}/delete")
    public ResponseEntity<ApiResponse<Map<String, Object>>> deleteConversation(
            @PathVariable long conversationId,
            @RequestHeader("Idempotency-Key") String key,
            @CurrentUser SessionPrincipal actor) {
        IdempotentResponse<Map<String, Object>> result =
                conversations.delete(conversationId, actor, key);
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @PostMapping("/conversations/{conversationId}/recall-last")
    public ResponseEntity<ApiResponse<Map<String, Object>>> recallLast(
            @PathVariable long conversationId,
            @RequestHeader("Idempotency-Key") String key,
            @CurrentUser SessionPrincipal actor) {
        IdempotentResponse<Map<String, Object>> result =
                conversations.recallLast(conversationId, actor, key);
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @GetMapping("/profile")
    public ApiResponse<Map<String, Object>> profile(@CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(profiles.profile(actor));
    }
}
