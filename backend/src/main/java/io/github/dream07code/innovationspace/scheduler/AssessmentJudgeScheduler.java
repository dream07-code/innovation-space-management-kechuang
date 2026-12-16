package io.github.dream07code.innovationspace.scheduler;

import io.github.dream07code.innovationspace.judge.AssessmentJudgeWorker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 判题队列恢复调度：启动立即扫一次，之后周期性把数据库里 RECEIVED/JUDGING 的提交补入队列。
 *
 * <p>判题队列本身在内存里（2 线程 + 256 等待位），进程重启会丢掉等待中的任务；
 * 数据库里的提交状态才是持久化来源。启动扫描与周期扫描一起保证重启不丢、队列满时
 * 被拒绝的提交也不会被误判失败，等容量释放后继续判题。
 */
@Component
@ConditionalOnProperty(
        name = "app.scheduling.enabled",
        havingValue = "true",
        matchIfMissing = true)
public class AssessmentJudgeScheduler {
    private static final Logger log = LoggerFactory.getLogger(AssessmentJudgeScheduler.class);

    private final AssessmentJudgeWorker worker;

    public AssessmentJudgeScheduler(AssessmentJudgeWorker worker) {
        this.worker = worker;
    }

    @Scheduled(
            initialDelayString = "${app.oj.queue-sweep-initial-delay-ms:0}",
            fixedDelayString = "${app.oj.queue-sweep-interval-ms:1000}")
    public void sweep() {
        try {
            int recovered = worker.recoverPending();
            if (recovered > 0) {
                log.info("Recovered {} pending judge submission(s)", recovered);
            }
        } catch (RuntimeException error) {
            log.warn("Judge queue recovery sweep failed, will retry next tick: {}", error.getMessage());
        }
    }
}
