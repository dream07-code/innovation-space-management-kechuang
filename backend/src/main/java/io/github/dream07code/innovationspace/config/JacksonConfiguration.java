package io.github.dream07code.innovationspace.config;

import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.DeserializationFeature;

/**
 * Jackson 定制：未知字段拒绝——写接口多带任何字段一律 400（契约 additionalProperties=false）。
 *
 * <p>时间字段统一输出 ISO-8601 带偏移量字符串（Jackson 默认，纳秒尾随零裁剪）。
 * 旧实现里 toString 与 ISO_OFFSET_DATE_TIME 两种格式并存（看板/人员补齐、积分裁剪），
 * 两者解析出的时刻完全相同，前端按可解析的 ISO 字符串处理，这里统一取裁剪格式。
 */
@Configuration(proxyBeanMethods = false)
public class JacksonConfiguration {

    @Bean
    public JsonMapperBuilderCustomizer strictJson() {
        return builder -> builder.enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }
}
