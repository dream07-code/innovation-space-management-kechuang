package io.github.dream07code.innovationspace.security;


import io.github.dream07code.innovationspace.config.properties.RateLimitProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@org.springframework.boot.context.properties.EnableConfigurationProperties({
        RateLimitProperties.class,
        io.github.dream07code.innovationspace.config.properties.ReportProperties.class,
        io.github.dream07code.innovationspace.config.properties.PointsPolicyProperties.class})
public class PasswordConfiguration {
    @Bean
    public PasswordService passwordService() {
        return new PasswordService();
    }

    @Bean
    public TokenService tokenService() {
        return new TokenService();
    }
}
