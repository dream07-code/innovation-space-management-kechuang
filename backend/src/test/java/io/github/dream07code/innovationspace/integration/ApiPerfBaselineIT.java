package io.github.dream07code.innovationspace.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.dream07code.innovationspace.security.SessionService;
import io.github.dream07code.testsupport.MysqlTestSupport;
import io.github.dream07code.testsupport.OwnedDataSourceConfiguration;
import io.github.dream07code.testsupport.SqlCountConfiguration;
import io.github.dream07code.testsupport.SqlCounter;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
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
 * 响应速度基线：给主要列表接口数 SQL 条数、量耗时。重构前后各跑一遍，对比同一组数字。
 *
 * <p>数据量刻意压到一页满（50 场考核、60 名成员、40 份日报……），让"每条记录再查几次"
 * 的 N+1 模式在 SQL 计数上直接显形。
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "app.membership.auto-removal-enabled=false",
            "app.ai.worker-scheduling-enabled=false",
            "app.oj.provider=mock"
        })
@Import({OwnedDataSourceConfiguration.class, SqlCountConfiguration.class})
@DirtiesContext
@Testcontainers
class ApiPerfBaselineIT {

    @Container
    static final MySQLContainer MYSQL = MysqlTestSupport.newMysqlContainer();

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry registry) {
        MysqlTestSupport.registerMigratedDataSource(registry, MYSQL);
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired SessionService sessions;
    @Autowired SqlCounter sql;
    @Value("${local.server.port}") int port;
    String token;

    @BeforeEach
    void seed() {
        MysqlTestSupport.migrate(MYSQL);
        for (String table :
                new String[] {
                    "assessment_item",
                    "assessment_submission_code",
                    "oj_judge_result",
                    "assessment_result",
                    "assessment_submission",
                    "assessment",
                    "quiz_question",
                    "assessment_problem",
                    "point_ledger",
                    "report_version",
                    "report",
                    "api_idempotency",
                    "leader_direction_scope",
                    "auth_session",
                    "audit_log",
                    "app_user",
                    "member"
                }) {
            jdbc.update("DELETE FROM " + table);
        }
        jdbc.update(
                "INSERT INTO app_user(id,member_id,account,password_hash,role,must_change_password,status,display_name,created_at,updated_at)"
                        + " VALUES(900,NULL,'perf-admin','hash','COLLEGE_ADMIN',false,'ENABLED','管理员',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
        seedMembers(60);
        seedProblems(30);
        seedQuizQuestions(30);
        seedAssessments(50);
        seedSubmissions(30);
        seedReports(40);
        token = sessions.issue(900).accessToken();
    }

    @Test
    void listEndpointsSqlCountAndLatency() throws Exception {
        measure("assessments", "/api/v1/assessments?page=1&size=20");
        measure("assessment-problems", "/api/v1/assessment-problems?page=1&size=20");
        measure("assessment-submissions", "/api/v1/assessment-submissions?page=1&size=20&assessmentId=1");
        measure("quiz-questions", "/api/v1/quiz-questions?page=1&size=20");
        measure("daily-reports", "/api/v1/daily-reports?page=1&size=20");
        measure("members", "/api/v1/members?page=1&size=50");
    }

    private void measure(String name, String path) throws Exception {
        send(path); // 预热：类加载、连接池、JIT
        long bestSql = Long.MAX_VALUE;
        long bestMs = Long.MAX_VALUE;
        for (int i = 0; i < 3; i++) {
            sql.reset();
            long start = System.nanoTime();
            HttpResponse<String> response = send(path);
            long ms = (System.nanoTime() - start) / 1_000_000;
            assertEquals(200, response.statusCode(), name + " 应返回 200");
            bestSql = Math.min(bestSql, sql.count());
            bestMs = Math.min(bestMs, ms);
        }
        System.out.printf("PERF|%s|sql=%d|ms=%d%n", name, bestSql, bestMs);
    }

    private HttpResponse<String> send(String path) throws Exception {
        try (HttpClient client = HttpClient.newHttpClient()) {
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                    .header("Authorization", "Bearer " + token)
                    .GET()
                    .build();
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        }
    }

    private void seedMembers(int count) {
        StringBuilder values = new StringBuilder();
        for (int i = 1; i <= count; i++) {
            if (i > 1) {
                values.append(',');
            }
            values.append('(').append(i).append(",'PERF").append(String.format("%03d", i))
                    .append("',1,'学生").append(i).append("',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6),UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
        }
        jdbc.update("INSERT INTO member(id,student_no,direction_id,name,joined_at,membership_started_at,created_at,updated_at) VALUES" + values);
        StringBuilder users = new StringBuilder();
        for (int i = 1; i <= count; i++) {
            if (i > 1) {
                users.append(',');
            }
            users.append('(').append(i).append(',').append(i).append(",'PERF").append(String.format("%03d", i))
                    .append("','hash','STUDENT',false,'ENABLED','学生").append(i)
                    .append("',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
        }
        jdbc.update("INSERT INTO app_user(id,member_id,account,password_hash,role,must_change_password,status,display_name,created_at,updated_at) VALUES" + users);
    }

    private void seedProblems(int count) {
        StringBuilder values = new StringBuilder();
        for (int i = 1; i <= count; i++) {
            if (i > 1) {
                values.append(',');
            }
            String difficulty = i % 3 == 0 ? "HARD" : i % 3 == 1 ? "EASY" : "MEDIUM";
            values.append("('题目标题").append(i).append("','摘要','描述','输入','输出','[]','").append(difficulty)
                    .append("','[\"数组\"]',1000,131072,'[\"java\"]',900,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
        }
        jdbc.update(
                "INSERT INTO assessment_problem(title,summary,description,input_format,output_format,examples,difficulty,tags,time_limit_ms,memory_limit_kb,allowed_languages,created_by,created_at,updated_at) VALUES"
                        + values);
    }

    private void seedQuizQuestions(int count) {
        StringBuilder values = new StringBuilder();
        for (int i = 1; i <= count; i++) {
            if (i > 1) {
                values.append(',');
            }
            String type = i % 2 == 0 ? "SINGLE_CHOICE" : "FILL_BLANK";
            values.append("('").append(type).append("','客观题题干").append(i)
                    .append("','[\"A\",\"B\"]','\"A\"','解析','[\"基础\"]','PUBLISHED',900,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
        }
        jdbc.update(
                "INSERT INTO quiz_question(type,stem,options,answer,analysis,tags,status,created_by,created_at,updated_at) VALUES"
                        + values);
    }

    private void seedAssessments(int count) {
        StringBuilder values = new StringBuilder();
        for (int i = 1; i <= count; i++) {
            if (i > 1) {
                values.append(',');
            }
            values.append("('考核").append(i).append("','描述',1,'PUBLISHED',UTC_TIMESTAMP(6),DATE_ADD(UTC_TIMESTAMP(6), INTERVAL 2 HOUR),'[\"java\"]',900,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
        }
        jdbc.update(
                "INSERT INTO assessment(title,description,direction_id,status,start_at,end_at,allowed_languages,created_by,created_at,updated_at) VALUES"
                        + values);
        StringBuilder items = new StringBuilder();
        for (int i = 1; i <= count; i++) {
            for (int position = 1; position <= 4; position++) {
                if (i > 1 || position > 1) {
                    items.append(',');
                }
                boolean program = position % 2 == 1;
                long ref = program ? ((i + position) % 30) + 1 : ((i + position) % 30) + 1;
                items.append('(').append(i).append(',').append(position).append(',')
                        .append(program ? "'PROGRAM'" : "'QUIZ'").append(',')
                        .append(program ? ref : "NULL").append(',')
                        .append(program ? "NULL" : ref).append(",10)");
            }
        }
        jdbc.update(
                "INSERT INTO assessment_item(assessment_id,position,item_type,problem_id,question_id,score) VALUES" + items);
    }

    private void seedSubmissions(int count) {
        StringBuilder values = new StringBuilder();
        for (int i = 1; i <= count; i++) {
            if (i > 1) {
                values.append(',');
            }
            values.append("(1,").append((i % 30) + 1).append(',').append((i % 60) + 1)
                    .append(",'java','JUDGED',1,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
        }
        jdbc.update(
                "INSERT INTO assessment_submission(assessment_id,problem_id,member_id,language,status,version,submitted_at,updated_at) VALUES"
                        + values);
        StringBuilder verdicts = new StringBuilder();
        StringBuilder results = new StringBuilder();
        for (int i = 1; i <= count; i++) {
            if (i > 1) {
                verdicts.append(',');
                results.append(',');
            }
            verdicts.append('(').append(i).append(",'ACCEPTED',5,5,100,20480,UTC_TIMESTAMP(6))");
            results.append('(').append(i).append(",'ACCEPTED',5,5,100,20480,NULL,NULL,80,'AUTO','COMPLETE',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
        }
        jdbc.update(
                "INSERT INTO oj_judge_result(submission_id,verdict,passed_test_cases,total_test_cases,time_ms,memory_kb,created_at) VALUES"
                        + verdicts);
        jdbc.update(
                "INSERT INTO assessment_result(submission_id,technical_verdict,passed_test_cases,total_test_cases,time_ms,memory_kb,auto_score,human_score,final_score,score_source,result_status,published_at,updated_at) VALUES"
                        + results);
    }

    private void seedReports(int count) {
        StringBuilder values = new StringBuilder();
        for (int i = 1; i <= count; i++) {
            if (i > 1) {
                values.append(',');
            }
            values.append('(').append(i).append(",1,'DAILY',DATE_ADD(UTC_TIMESTAMP(6), INTERVAL -").append(i % 20)
                    .append(" DAY),'SUBMITTED',1,UTC_TIMESTAMP(6),'SCORED',2,'达标',2,UTC_TIMESTAMP(6),'v2',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
        }
        jdbc.update(
                "INSERT INTO report(member_id,direction_id,report_type,report_date,status,current_version,first_submitted_at,score_status,final_score,score_reason,awarded_points,editable_until,rubric_version,created_at,updated_at) VALUES"
                        + values);
        StringBuilder versions = new StringBuilder();
        for (int i = 1; i <= count; i++) {
            if (i > 1) {
                versions.append(',');
            }
            versions.append('(').append(i).append(",1,'{}',UNHEX(REPEAT('ab',32)),900,UTC_TIMESTAMP(6),TRUE)");
        }
        jdbc.update(
                "INSERT INTO report_version(report_id,version,content_json,content_hash,edited_by,created_at,is_current) VALUES"
                        + versions);
    }
}
