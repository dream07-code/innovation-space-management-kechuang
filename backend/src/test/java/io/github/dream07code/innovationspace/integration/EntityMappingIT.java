package io.github.dream07code.innovationspace.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.github.dream07code.innovationspace.common.util.Jsons;
import io.github.dream07code.innovationspace.entity.Assessment;
import io.github.dream07code.innovationspace.mapper.AssessmentMapper;
import io.github.dream07code.innovationspace.mapper.MappingProbeMapper;
import io.github.dream07code.testsupport.MysqlTestSupport;
import io.github.dream07code.testsupport.OwnedDataSourceConfiguration;
import java.time.LocalDateTime;
import java.util.List;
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
 * 分层重构的地基验证：实体经 BaseMapper 读写、UTC 时间回读、XML 列别名映射到 record、分页插件。
 * 这几条成立，业务切片才能放心按约定写 Mapper / VO。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "app.membership.auto-removal-enabled=false",
    "app.ai.worker-scheduling-enabled=false"})
@Import(OwnedDataSourceConfiguration.class)
@DirtiesContext
@Testcontainers
class EntityMappingIT {

    @Container
    static final MySQLContainer MYSQL = MysqlTestSupport.newMysqlContainer();

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry registry) {
        MysqlTestSupport.registerMigratedDataSource(registry, MYSQL);
    }

    @Autowired AssessmentMapper assessments;
    @Autowired MappingProbeMapper probe;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void seedCreator() {
        // direction 1/2 来自 V2 种子；assessment.created_by 外键指向 app_user，先造一个管理员。
        jdbc.update("DELETE FROM assessment");
        jdbc.update("DELETE FROM app_user WHERE id = 1");
        jdbc.update(
                "INSERT INTO app_user(id,member_id,account,password_hash,role,must_change_password,status,display_name,created_at,updated_at)"
                        + " VALUES(1,NULL,'probe-admin','hash','COLLEGE_ADMIN',false,'ENABLED','探针',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
    }

    @Test
    void entityRoundTripKeepsUtcTimeAndJsonColumn() {
        LocalDateTime start = LocalDateTime.of(2026, 11, 26, 14, 0, 0);
        Assessment assessment = new Assessment();
        assessment.setTitle("探针考核");
        assessment.setDescription("验证映射");
        assessment.setDirectionId(1L);
        assessment.setStatus("DRAFT");
        assessment.setPointsEnabled(true);
        assessment.setStartAt(start);
        assessment.setEndAt(start.plusHours(2));
        assessment.setAllowedLanguages("[\"java\",\"python\"]");
        assessment.setVersion(1L);
        assessment.setCreatedBy(1L);
        assessment.setCreatedAt(start);
        assessment.setUpdatedAt(start);

        assessments.insert(assessment);
        assertNotNull(assessment.getId(), "自增主键应回填");

        Assessment loaded = assessments.selectById(assessment.getId());
        assertEquals("探针考核", loaded.getTitle());
        assertEquals(start, loaded.getStartAt(), "库内 UTC 时间应原样读回，不受会话时区影响");
        // MySQL 会把 JSON 列规范化（元素间多一个空格），所以 JSON 列只能解析后比较，不能按原文比对。
        assertEquals(List.of("java", "python"), Jsons.toStringList(loaded.getAllowedLanguages()));
        assertEquals(Boolean.TRUE, loaded.getPointsEnabled());
    }

    @Test
    void xmlSelectMapsAliasesOntoRecord() {
        long id = seedAssessment(1L);
        MappingProbeMapper.Summary summary = probe.selectSummary(id);
        assertNotNull(summary);
        assertEquals(id, summary.id());
        assertEquals("映射探针", summary.title());
        assertEquals("DRAFT", summary.status());
        assertEquals(LocalDateTime.of(2026, 11, 26, 14, 0, 0), summary.startAt());
        assertEquals("AI 全栈", summary.directionName(), "JOIN 出来的列应按别名落到 record 字段");
    }

    @Test
    void lambdaWrapperAndPaginationWork() {
        seedAssessment(1L);
        seedAssessment(2L);
        Page<Assessment> page = assessments.selectPage(
                Page.of(1, 1),
                new LambdaQueryWrapper<Assessment>().eq(Assessment::getStatus, "DRAFT").orderByDesc(Assessment::getId));
        assertEquals(1, page.getRecords().size());
        assertTrue(page.getTotal() >= 2, "分页插件应给出过滤后的总数");
    }

    private long seedAssessment(long directionId) {
        LocalDateTime start = LocalDateTime.of(2026, 11, 26, 14, 0, 0);
        jdbc.update(
                "INSERT INTO assessment(title,description,direction_id,status,points_enabled,start_at,end_at,allowed_languages,version,created_by,created_at,updated_at)"
                        + " VALUES(?,?,?,'DRAFT',TRUE,?,?, '[\"java\"]',1,1,?,?)",
                "映射探针",
                "验证 XML 映射",
                directionId,
                start,
                start.plusHours(1),
                start,
                start);
        Long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        return id == null ? 0L : id;
    }

}
