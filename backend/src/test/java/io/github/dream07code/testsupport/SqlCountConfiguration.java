package io.github.dream07code.testsupport;

import javax.sql.DataSource;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/** 给集成测试的 DataSource 套上 {@link SqlCounter}，测试里注入它就能读到 SQL 计数。 */
@TestConfiguration(proxyBeanMethods = false)
public class SqlCountConfiguration {

    @Bean
    static BeanPostProcessor sqlCountingDataSource() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                if (bean instanceof DataSource dataSource && !(bean instanceof SqlCounter)) {
                    return new SqlCounter(dataSource);
                }
                return bean;
            }
        };
    }
}
