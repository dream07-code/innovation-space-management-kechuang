package io.github.dream07code.innovationspace.ai.scoring;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * AI 助教（独立页 + 批改报告抽屉）的同步生成取消注册表。
 *
 * <p>助教对话是同步长请求，点击「暂停」时前端会中止 HTTP 连接并额外调用取消接口：
 * 注册表按「userId + requestId」隔离（覆盖学生、方向负责人与学院管理员），
 * 一方面立刻中断正在等待上游模型的线程（触发 {@code HttpClient.sendAsync} 取消并释放并发槽位），
 * 另一方面通过原子状态机保证取消后绝不落库助教回复——即便取消请求在落库毫秒级竞态到达，
 * 也能拿到已落库的 assistantMessageId 并由服务层立即回滚删除。
 */
@Component
public class TutorCancellationRegistry {
    private static final long TTL_MS = 10 * 60 * 1000L;

    private final Map<String, ActiveCall> calls = new ConcurrentHashMap<>();

    public ActiveCall begin(long userId, String requestId) {
        prune();
        return calls.computeIfAbsent(key(userId, requestId), k -> new ActiveCall());
    }

    public CancelResult cancel(long userId, String requestId) {
        prune();
        ActiveCall call = calls.computeIfAbsent(key(userId, requestId), k -> new ActiveCall());
        return call.markCancelled();
    }

    public void detachThread(ActiveCall call) {
        if (call != null) {
            call.detachThread();
        }
    }

    private void prune() {
        long now = System.currentTimeMillis();
        calls.entrySet().removeIf(entry -> now - entry.getValue().createdAtMs >= TTL_MS);
    }

    private static String key(long userId, String requestId) {
        return userId + ":" + requestId;
    }

    public record CancelResult(
            boolean cancelled, Long conversationId, Long userMessageId, Long assistantMessageId) {}

    public static final class ActiveCall {
        private final long createdAtMs = System.currentTimeMillis();
        private boolean cancelled;
        private Thread activeThread;
        private Long conversationId;
        private Long userMessageId;
        private Long assistantMessageId;

        public synchronized boolean isCancelled() {
            return cancelled;
        }

        public synchronized void attachConversation(long conversationId, long userMessageId) {
            this.conversationId = conversationId;
            this.userMessageId = userMessageId;
        }

        /**
         * 绑定当前执行上游模型调用的工作线程；若此时已取消则直接返回 false，不再进入模型调用。
         */
        public synchronized boolean attachCurrentThread() {
            if (cancelled) {
                return false;
            }
            this.activeThread = Thread.currentThread();
            return true;
        }

        /**
         * 解除线程绑定并清理因取消产生的中断位，确保线程池复用的 Tomcat 线程不会带着脏中断状态继续执行。
         */
        public synchronized void detachThread() {
            this.activeThread = null;
            if (cancelled) {
                Thread.interrupted();
            }
        }

        /**
         * 记录已落库的助教消息 id；若落库期间已被取消则返回 false，由调用方立即删除该助教消息。
         */
        public synchronized boolean commitAssistant(long assistantMessageId) {
            if (cancelled) {
                return false;
            }
            this.assistantMessageId = assistantMessageId;
            return true;
        }

        synchronized CancelResult markCancelled() {
            this.cancelled = true;
            Thread thread = this.activeThread;
            if (thread != null) {
                thread.interrupt();
            }
            Long committedAssistant = this.assistantMessageId;
            this.assistantMessageId = null;
            return new CancelResult(true, this.conversationId, this.userMessageId, committedAssistant);
        }
    }
}
