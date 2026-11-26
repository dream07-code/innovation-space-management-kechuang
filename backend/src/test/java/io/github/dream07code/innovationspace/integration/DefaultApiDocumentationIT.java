package io.github.dream07code.innovationspace.integration;




import io.github.dream07code.testsupport.OwnedDataSourceConfiguration;
import io.github.dream07code.testsupport.MysqlTestSupport;
import io.github.dream07code.testsupport.DocumentationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.mysql.MySQLContainer;

@org.springframework.context.annotation.Import(OwnedDataSourceConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("default")
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class DefaultApiDocumentationIT {
    @Container static final MySQLContainer MYSQL = MysqlTestSupport.newMysqlContainer();
    @DynamicPropertySource static void dataSource(DynamicPropertyRegistry registry) { MysqlTestSupport.registerMigratedDataSource(registry, MYSQL); }
    @Value("${local.server.port}") private int port;
    @Test void defaultProfileDoesNotExposeDocumentationOrItsRealStaticAssets() throws Exception {
        DocumentationTestSupport.assertDocumentationDisabled(port);
    }
}
