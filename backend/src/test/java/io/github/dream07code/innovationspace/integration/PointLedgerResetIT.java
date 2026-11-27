package io.github.dream07code.innovationspace.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.dream07code.innovationspace.service.PointLedgerService;
import io.github.dream07code.innovationspace.service.support.InactivityPolicy;
import io.github.dream07code.testsupport.MysqlTestSupport;
import io.github.dream07code.testsupport.OwnedDataSourceConfiguration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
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
 * 积分冲正的幂等与历史保留：同一规则重复冲正不得双重扣分，不同规则只补冲新流水，
 * 冲正不删除原始记录，净额归零。手工建数据源会绕过真实 Mapper 配置，这里直接用
 * 应用上下文里的 Bean（与生产同一条路径）。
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
class PointLedgerResetIT {

    @Container
    static final MySQLContainer MYSQL = MysqlTestSupport.newMysqlContainer();

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry registry) {
        MysqlTestSupport.registerMigratedDataSource(registry, MYSQL);
    }

    @Autowired PointLedgerService points;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void seed() {
        MysqlTestSupport.migrate(MYSQL);
        jdbc.update("INSERT INTO member(id,student_no,direction_id,name,joined_at,membership_started_at,created_at,updated_at) VALUES(10,'MOCK010',1,'合成同学',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6),UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
        jdbc.update("INSERT INTO app_user(id,member_id,account,password_hash,role,must_change_password,status,display_name,created_at,updated_at) VALUES(10,10,'MOCK010','hash','STUDENT',false,'ENABLED','合成同学',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
        jdbc.update("INSERT INTO report(id,member_id,direction_id,report_type,report_date,status,current_version,score_status,created_at,updated_at) VALUES(20,10,1,'DAILY','2026-10-10','SUBMITTED',1,'SCORED',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
        jdbc.update("INSERT INTO report(id,member_id,direction_id,report_type,week_start,week_end,status,current_version,score_status,created_at,updated_at) VALUES(21,10,1,'WEEKLY','2026-10-05','2026-10-11','SUBMITTED',1,'SCORED',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
        jdbc.update("INSERT INTO report_version(id,report_id,version,content_json,content_hash,edited_by,created_at) VALUES(30,20,1,'{}',UNHEX(SHA2('{}',256)),10,UTC_TIMESTAMP(6))");
        jdbc.update("INSERT INTO report_version(id,report_id,version,content_json,content_hash,edited_by,created_at) VALUES(31,21,1,'{}',UNHEX(SHA2('{}',256)),10,UTC_TIMESTAMP(6))");
        insertLedger(40, 20, 30, 2, "2026-09-30 15:00:00", "original-40");
        insertLedger(41, 20, 30, 1, "2026-10-01 01:00:00", "original-41");
        insertLedger(42, 21, 31, 3, "2026-10-02 01:00:00", "original-42");
        jdbc.update("INSERT INTO point_ledger(id,member_id,report_id,report_version_id,delta,source,business_effective_at,recorded_at,rule_version,event_key) VALUES(43,10,20,30,2,'AI_ADJUSTMENT','2026-10-02 02:00:00','2026-10-02 02:00:00','v1','original-43')");
    }

    @Test
    void zeroesEveryNetWithoutDeletingHistory() {
        assertEquals(4, points.reverseNonZeroEntries(10, InactivityPolicy.RULE_VERSION, Instant.parse("2026-10-16T00:00:00Z")));
        assertEquals(0, points.reverseNonZeroEntries(10, InactivityPolicy.RULE_VERSION, Instant.parse("2026-10-17T00:00:00Z")));
        // 不同规则（如管理员清零）再次冲正：只补冲尚未冲正的新流水，不得双重扣分。
        assertEquals(0, points.reverseNonZeroEntries(10, "ADMIN_POINTS_RESET_V1", Instant.parse("2026-10-18T00:00:00Z")));
        jdbc.update("INSERT INTO point_ledger(member_id,report_id,report_version_id,delta,source,business_effective_at,recorded_at,rule_version,event_key) VALUES(10,20,30,5,'MANUAL_ADJUSTMENT','2026-10-18 03:00:00','2026-10-18 03:00:00','MANUAL_ADMIN_ADD_V1','late-44')");
        assertEquals(1, points.reverseNonZeroEntries(10, "ADMIN_POINTS_RESET_V1", Instant.parse("2026-10-19T00:00:00Z")));
        assertEquals(0, points.reverseNonZeroEntries(10, InactivityPolicy.RULE_VERSION, Instant.parse("2026-10-20T00:00:00Z")));

        // 4 条原始流水 + 后补的 late-44（及各自冲正），历史全部保留。
        assertEquals(5, jdbc.queryForObject("SELECT COUNT(*) FROM point_ledger WHERE source<>'REVERSAL'", Integer.class));
        assertEquals(5, jdbc.queryForObject("SELECT COUNT(*) FROM point_ledger WHERE source='REVERSAL'", Integer.class));
        assertEquals(0, points.sourceNet(10, "AI_ADJUSTMENT"));
        assertEquals(0, jdbc.queryForObject("SELECT COALESCE(SUM(delta),0) FROM point_ledger WHERE member_id=10", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT COALESCE(SUM(delta),0) FROM point_ledger WHERE report_id=20", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT COALESCE(SUM(delta),0) FROM point_ledger WHERE report_id=21", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT COALESCE(SUM(delta),0) FROM point_ledger WHERE business_effective_at<'2026-10-01 16:00:00'", Integer.class));
    }

    private void insertLedger(long id, long reportId, long versionId, int delta, String effectiveAt, String eventKey) {
        jdbc.update(
                "INSERT INTO point_ledger(id,member_id,report_id,report_version_id,delta,source,business_effective_at,recorded_at,rule_version,event_key) VALUES(?,?,?, ?,?,'SUBMISSION_BASE',?,?,'v1',?)",
                id, 10, reportId, versionId, delta, effectiveAt, effectiveAt, eventKey);
    }
}
