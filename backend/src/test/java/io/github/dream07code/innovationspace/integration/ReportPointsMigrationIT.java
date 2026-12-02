package io.github.dream07code.innovationspace.integration;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dream07code.testsupport.MysqlTestSupport;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

/** V4：报告 / 报告版本 / 评分任务 / 人工复核 / 积分流水五张表，且不 seed 任何个人数据。 */
@Testcontainers
class ReportPointsMigrationIT {
    @Container static final MySQLContainer MYSQL = MysqlTestSupport.newMysqlContainer();

    @Test
    void V4CreatesReportTaskReviewLedgerWithoutPersonalSeeds() throws Exception {
        MysqlTestSupport.migrate(MYSQL);
        try (var connection =
                        DriverManager.getConnection(
                                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
                var statement = connection.createStatement()) {
            for (String table :
                    new String[] {
                        "report", "report_version", "report_scoring_task", "report_review", "point_ledger"
                    }) {
                assertEquals(0, count(statement, table), table + " 不应有种子数据");
            }
            // 断言「V4 已成功应用」而不是「最新版本号等于某个常量」：后者每加一个迁移都要改，
            // 与本用例的关系是偶然的；真正要保证的是 V4 这张地基确实落库了。
            assertEquals(1, appliedVersion(statement, 4), "V4 应已成功应用");
            assertEquals(7, count(statement, "direction"));

            var error =
                    assertThrows(
                            SQLException.class,
                            () ->
                                    statement.executeUpdate(
                                            "INSERT INTO report(member_id,direction_id,report_type,report_date,status,"
                                                    + "current_version,created_at,updated_at) VALUES"
                                                    + " (999,1,'DAILY',CURDATE(),'DRAFT',1,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))"));
            assertEquals("23000", error.getSQLState());
            assertTrue(error.getMessage().contains("fk_report_member"), "报告必须外键约束到真实成员");
        }
    }

    private static int count(Statement statement, String table) throws Exception {
        try (var result = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
            result.next();
            return result.getInt(1);
        }
    }

    private static int appliedVersion(Statement statement, int version) throws Exception {
        try (var result =
                statement.executeQuery(
                        "SELECT COUNT(*) FROM flyway_schema_history WHERE version='"
                                + version
                                + "' AND success=1")) {
            result.next();
            return result.getInt(1);
        }
    }
}
