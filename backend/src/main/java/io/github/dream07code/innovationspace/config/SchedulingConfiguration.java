package io.github.dream07code.innovationspace.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 后台调度开关。
 *
 * <p>一次性维护命令（`--app.migration.mode=migrate`、管理员初始化、图片迁移）虽然不起 Web 容器，
 * 但 Spring 上下文是完整的：只要 @EnableScheduling 生效，评分 worker / 会员清理 / 答卷清扫就会
 * 立刻开始轮询。首次部署时它们会跑在**迁移完成之前**，对着还不存在的表反复报
 * "table doesn't exist"，把真正的部署错误淹没在日志里。
 *
 * <p>所以维护模式下由启动监听器把 `app.scheduling.enabled` 置为 false，这里整个配置不生效，
 * 调度线程根本不会创建。正常启动不设该属性，行为与之前完全一致。
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfiguration {

    private static final Logger log = LoggerFactory.getLogger(SchedulingConfiguration.class);

    public SchedulingConfiguration() {
        log.info("Background scheduling enabled");
    }
}
