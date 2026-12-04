package io.github.dream07code.innovationspace.integration;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dream07code.testsupport.MysqlTestSupport;
import io.github.dream07code.testsupport.PackagedJar;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

/**
 * 迁移可重复执行、且不seed任何个人信息；维护模式（migrate）只跑迁移不起 Web。
 *
 * <p>迁移条数不写死常量：与 db/migration 下的脚本数比对，漏执行、重复执行、版本冲突都会暴露，
 * 同时不需要每加一个迁移就回来改数字。
 */
@Testcontainers
class FlywayMigrationIT {
    @Container static final MySQLContainer MYSQL = MysqlTestSupport.newMysqlContainer();

    private static final Path MIGRATION_DIR = Path.of("src", "main", "resources", "db", "migration");
    private static final Path APP_JAR = PackagedJar.path();

    @Test
    void explicitMigrationIsRepeatableAndSeedsNoPersonalData() throws Exception {
        MysqlTestSupport.migrate(MYSQL);
        MysqlTestSupport.migrate(MYSQL); // 第二次必须 no-op：脚本不能是重跑就炸的写法
        try (var connection =
                        DriverManager.getConnection(
                                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
                var statement = connection.createStatement()) {
            for (var table :
                    new String[] {"member", "app_user", "auth_session", "audit_log", "api_idempotency"}) {
                assertEquals(0, count(statement, "SELECT COUNT(*) FROM " + table), table + " 不应有种子数据");
            }
            assertEquals(7, count(statement, "SELECT COUNT(*) FROM direction"), "方向种子应为 7 条");
            assertEquals(1, count(statement, "SELECT COUNT(*) FROM bootstrap_lock"));
            for (var index : new String[] {"idx_report_member_activity", "idx_member_auto_removal"}) {
                assertTrue(
                        count(
                                        statement,
                                        "SELECT COUNT(*) FROM information_schema.statistics"
                                                + " WHERE table_schema=DATABASE() AND index_name='"
                                                + index
                                                + "'")
                                > 0,
                        "缺少索引 " + index);
            }
            assertEquals(
                    scriptCount(),
                    count(statement, "SELECT COUNT(*) FROM flyway_schema_history WHERE success=1"),
                    "flyway 应恰好应用 db/migration 下的全部脚本");
        }
    }

    @Test
    void executableMaintenanceModeDoesNotStartHttpOrCreateUsers() throws Exception {
        var log = Path.of("target/migration-command.log");
        var processBuilder =
                new ProcessBuilder(
                        javaExecutable(), "-jar", APP_JAR.toString(), "--app.migration.mode=migrate");
        var env = processBuilder.environment();
        env.clear();
        env.put("DB_HOST", MYSQL.getHost());
        env.put("DB_PORT", MYSQL.getMappedPort(3306).toString());
        env.put("DB_NAME", MYSQL.getDatabaseName());
        env.put("DB_USERNAME", MYSQL.getUsername());
        env.put("DB_PASSWORD", MYSQL.getPassword());
        var process = processBuilder.redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try {
            assertTrue(process.waitFor(45, TimeUnit.SECONDS), "维护模式应在超时前退出");
            assertEquals(0, process.exitValue());
            var output = Files.readString(log);
            assertFalse(output.contains("Tomcat started"), "维护模式不应启动 Web 容器");
            // 迁移未完成时表还不存在，后台 worker 若启动就会刷 "table doesn't exist"。
            assertFalse(output.contains("Background scheduling enabled"), "维护模式不应启动后台调度");
            assertFalse(output.contains(MYSQL.getPassword()), "日志不能泄露数据库密码");
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }

    @Test
    void systemPropertyMaintenanceModeAndConflictingModesAreSafe() throws Exception {
        for (boolean conflict : new boolean[] {false, true}) {
            var log = Path.of("target/maintenance-mode-" + conflict + ".log");
            var args = new ArrayList<String>();
            args.add(javaExecutable());
            args.add("-Dapp.migration.mode=migrate");
            args.add("-jar");
            args.add(APP_JAR.toString());
            if (conflict) args.add("--app.bootstrap.mode=admin");
            var builder = new ProcessBuilder(args);
            var env = builder.environment();
            env.clear();
            env.put("DB_HOST", MYSQL.getHost());
            env.put("DB_PORT", MYSQL.getMappedPort(3306).toString());
            env.put("DB_NAME", MYSQL.getDatabaseName());
            env.put("DB_USERNAME", MYSQL.getUsername());
            env.put("DB_PASSWORD", MYSQL.getPassword());
            env.put("ADMIN_ACCOUNT", "synthetic-admin");
            env.put("ADMIN_PASSWORD", "Synthetic-bootstrap12!");
            env.put("ADMIN_DISPLAY_NAME", "Synthetic Admin");
            var process = builder.redirectErrorStream(true).redirectOutput(log.toFile()).start();
            try {
                assertTrue(
                        process.waitFor(20, TimeUnit.SECONDS),
                        "maintenance must exit without Web listener");
                // 同时声明迁移与建号两种模式属于配置冲突：必须显式失败，不能猜一个继续跑。
                if (conflict) assertNotEquals(0, process.exitValue());
                else assertEquals(0, process.exitValue());
                assertFalse(Files.readString(log).contains("Tomcat started"));
            } finally {
                if (process.isAlive()) process.destroyForcibly();
            }
        }
    }

    @Test
    void configurationFileMaintenanceAndCommandLineOverrideUseOneResolvedMode() throws Exception {
        var config = Path.of("target/maintenance-config.yaml").toAbsolutePath();
        Files.writeString(config, "app:\n  migration:\n    mode: migrate\n");
        var log = Path.of("target/maintenance-config.log");
        var args = new ArrayList<String>();
        args.add(javaExecutable());
        args.add("-jar");
        args.add(APP_JAR.toString());
        args.add("--spring.config.additional-location=" + config.toUri());
        var builder = new ProcessBuilder(args);
        var env = builder.environment();
        env.clear();
        env.put("DB_HOST", MYSQL.getHost());
        env.put("DB_PORT", MYSQL.getMappedPort(3306).toString());
        env.put("DB_NAME", MYSQL.getDatabaseName());
        env.put("DB_USERNAME", MYSQL.getUsername());
        env.put("DB_PASSWORD", MYSQL.getPassword());
        var process = builder.redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try {
            assertTrue(process.waitFor(25, TimeUnit.SECONDS));
            assertEquals(0, process.exitValue());
            assertFalse(Files.readString(log).contains("Tomcat started"));
        } finally {
            if (process.isAlive()) process.destroyForcibly();
            Files.deleteIfExists(config);
        }
    }

    /** db/migration 下的迁移脚本数（.sql；含 repeatable 与版本化迁移）。 */
    private static int scriptCount() throws Exception {
        try (var files = Files.list(MIGRATION_DIR)) {
            return (int) files.filter(path -> path.getFileName().toString().endsWith(".sql")).count();
        }
    }

    private static String javaExecutable() {
        return Path.of(System.getProperty("java.home"), "bin", "java").toString();
    }

    private static int count(Statement statement, String sql) throws Exception {
        try (var result = statement.executeQuery(sql)) {
            result.next();
            return result.getInt(1);
        }
    }
}
