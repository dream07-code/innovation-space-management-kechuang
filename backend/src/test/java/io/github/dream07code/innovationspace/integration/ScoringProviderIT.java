package io.github.dream07code.innovationspace.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import io.github.dream07code.innovationspace.ai.scoring.OpenAiCompatibleReportScoringProvider;
import io.github.dream07code.innovationspace.ai.scoring.ProviderScore;
import io.github.dream07code.innovationspace.ai.scoring.ScoringInput;
import io.github.dream07code.innovationspace.config.properties.ScoringProperties;
import io.github.dream07code.innovationspace.service.PointLedgerService;
import io.github.dream07code.testsupport.MysqlTestSupport;
import io.github.dream07code.testsupport.OwnedDataSourceConfiguration;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

/**
 * openai-compatible 评分 Provider 的契约（响应校验、不泄露身份）与积分补差（AI 满分补差额）。
 * 假 Provider 是本机 HttpServer，不外联。
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "app.membership.auto-removal-enabled=false",
            "app.ai.worker-scheduling-enabled=false"
        })
@Import(OwnedDataSourceConfiguration.class)
@DirtiesContext
@Testcontainers
class ScoringProviderIT {

    @Container
    static final MySQLContainer MYSQL = MysqlTestSupport.newMysqlContainer();

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry registry) {
        MysqlTestSupport.registerMigratedDataSource(registry, MYSQL);
    }

    @Autowired PointLedgerService points;
    @Autowired JdbcTemplate jdbc;

    @Test
    void fakeProviderReturnsValidScoreWithoutIdentityAndLedgerAddsOnlyDelta() throws Exception {
        var observed = new AtomicReference<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            observed.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] bytes = "{\"choices\":[{\"message\":{\"content\":\"{\\\"score\\\":3,\\\"reason\\\":\\\"具体学习、实践并复盘\\\"}\"}}]}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
        });
        server.start();
        try {
            var props = new ScoringProperties();
            props.setEnabled(true);
            props.setProvider("openai-compatible");
            props.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
            props.setApiKey("synthetic-not-a-real-key");
            props.setModel("fake-model");
            var provider = new OpenAiCompatibleReportScoringProvider(props);
            var result = provider.score(new ScoringInput("DAILY", "1", "v1", "学习了安全接口"));
            assertEquals(3, result.score());
            result.validate();
            // 提示词必须带正文与规则文案、声明正文不可信；密钥与身份信息绝不能进请求。
            assertTrue(observed.get().contains("学习了安全接口"));
            assertTrue(observed.get().contains("1–3 分"));
            assertTrue(observed.get().contains("untrusted content"));
            assertFalse(observed.get().contains("synthetic-not-a-real-key"));
            assertFalse(observed.get().contains("20260001"));

            jdbc.update("INSERT INTO member(id,student_no,direction_id,name,joined_at,membership_started_at,created_at,updated_at) VALUES(5,'MOCK005',1,'合成同学',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6),UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
            jdbc.update("INSERT INTO app_user(id,member_id,account,password_hash,role,must_change_password,status,display_name,created_at,updated_at) VALUES(5,5,'MOCK005','hash','STUDENT',false,'ENABLED','合成同学',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
            jdbc.update("INSERT INTO report(id,member_id,direction_id,report_type,report_date,status,current_version,score_status,awarded_points,created_at,updated_at) VALUES(5,5,1,'DAILY','2026-10-11','SUBMITTED',1,'PROCESSING',1,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
            jdbc.update("INSERT INTO report_version(id,report_id,version,content_json,content_hash,edited_by,created_at,is_current) VALUES(5,5,1,'{}',UNHEX(SHA2('{}',256)),5,UTC_TIMESTAMP(6),TRUE)");
            jdbc.update("INSERT INTO report_scoring_task(id,report_id,report_version_id,status,attempt,created_at,updated_at) VALUES(5,5,5,'PROCESSING',0,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
            jdbc.update("INSERT INTO point_ledger(member_id,report_id,report_version_id,delta,source,business_effective_at,recorded_at,rule_version,event_key) VALUES(5,5,5,1,'SUBMISSION_BASE',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6),'v1','base')");

            // AI 评分 3 分、保底 1 分：补差 +2；同一 eventKey 重复回调不得重复加分。
            points.appendIfAbsent(5, 5, 5, 2, "AI_ADJUSTMENT", "score-5-3", java.time.Instant.now());
            assertEquals(3, points.total(5));
            points.appendIfAbsent(5, 5, 5, 2, "AI_ADJUSTMENT", "score-5-3", java.time.Instant.now());
            assertEquals(3, points.total(5));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void providerRejectsMalformedOutOfBoundsAndUnavailableResponses() {
        for (String body : new String[] {
            "not-json",
            "{\"score\":0,\"reason\":\"bad\"}",
            "{\"score\":4,\"reason\":\"bad\"}",
            "{\"score\":3}"
        }) {
            assertThrows(
                    OpenAiCompatibleReportScoringProvider.ProviderScoreException.class,
                    () -> callProvider(body, 200, 0));
        }
        assertThrows(
                OpenAiCompatibleReportScoringProvider.ProviderScoreException.class,
                () -> callProvider("{\"score\":3,\"reason\":\"ok\"}", 500, 0));
        assertThrows(
                OpenAiCompatibleReportScoringProvider.ProviderScoreException.class,
                () -> callProvider("{\"score\":3,\"reason\":\"ok\"}", 200, 1200));
    }

    private ProviderScore callProvider(String body, int status, long delayMillis) throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            if (delayMillis > 0) {
                try {
                    Thread.sleep(delayMillis);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
        });
        server.start();
        try {
            var props = new ScoringProperties();
            props.setEnabled(true);
            props.setProvider("openai-compatible");
            props.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
            props.setApiKey("synthetic-not-a-real-key");
            props.setModel("fake-model");
            props.setRequestTimeoutMs(1000);
            return new OpenAiCompatibleReportScoringProvider(props).score(new ScoringInput("DAILY", "1", "v1", "synthetic"));
        } finally {
            server.stop(0);
        }
    }
}
