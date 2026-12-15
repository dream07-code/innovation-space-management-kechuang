package io.github.dream07code.innovationspace.integration;

import io.swagger.v3.core.util.Yaml;
import io.swagger.v3.oas.models.OpenAPI;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OJApiContractIT {
    @Test
    void ojContractMatchesImplementationAndSupportsFrontendParallelDevelopment() throws Exception {
        OpenAPI api;
        try (var stream = getClass().getResourceAsStream("/api-contract.yaml")) {
            api = Yaml.mapper().readValue(stream, OpenAPI.class);
        }

        // OJ 端点均已实现：契约如实标 implemented（设计先行的 planned 阶段已结束）。
        for (String path : new String[] {
                "/api/v1/assessments",
                "/api/v1/assessments/{assessmentId}",
                "/api/v1/assessments/{assessmentId}/publish",
                "/api/v1/assessments/{assessmentId}/close",
                "/api/v1/assessment-problems",
                "/api/v1/assessment-problems/import",
                "/api/v1/assessment-problems/{problemId}/practice-test-cases",
                "/api/v1/assessment-problems/{problemId}/practice-run",
                "/api/v1/assessment-problems/{problemId}/trial-run",
                "/api/v1/assessment-problems/{problemId}",
                "/api/v1/assessment-problems/{problemId}/test-cases",
                "/api/v1/assessment-problems/{problemId}/retire",
                "/api/v1/assessment-problems/{problemId}/delete",
                "/api/v1/assessments/{assessmentId}/submissions",
                "/api/v1/assessment-submissions",
                "/api/v1/assessment-submissions/{submissionId}",
                "/api/v1/assessment-submissions/{submissionId}/code",
                "/api/v1/assessment-submissions/{submissionId}/report",
                "/api/v1/practice-attempts/{attemptId}/report",
                "/api/v1/practice-attempts/{attemptId}",
                "/api/v1/assessment-submissions/{submissionId}/reviews",
                "/api/v1/tutor/chat",
                "/api/v1/tutor/conversations",
                "/api/v1/tutor/conversations/{conversationId}",
                "/api/v1/tutor/conversations/{conversationId}/messages",
                "/api/v1/tutor/conversations/{conversationId}/delete",
                "/api/v1/tutor/profile",
                "/api/v1/assessments/{assessmentId}/results"
        }) {
            assertNotNull(api.getPaths().get(path), path);
            assertTrue(
                    api.getPaths().get(path).readOperations().stream()
                            .allMatch(operation -> "implemented".equals(operation.getExtensions().get("x-implementation-status"))),
                    path);
        }

        for (String schema : new String[] {
                "Assessment",
                "AssessmentProblem",
                "AssessmentSubmission",
                "OjJudgeResult",
                "OjTestCaseResult",
                "OjSampleCase",
                "AssessmentReview",
                "AssessmentResult",
                "CreateAssessmentRequest",
                "UpdateAssessmentRequest",
                "CreateAssessmentProblemRequest",
                "UpdateAssessmentProblemRequest",
                "ImportAssessmentProblemsRequest",
                "AssessmentProblemImportResponse",
                "AssessmentProblemImportResult",
                "AssessmentProblemImportError",
                "AssessmentProblemTestCaseInput",
                "AssessmentProblemTestCase",
                "AssessmentProblemTestCasesResponse",
                "AssessmentProblemPracticeTestCasesResponse",
                "CreateOjPracticeRunRequest",
                "OjPracticeTestCaseResult",
                "OjPracticeRunResult",
                "OjPracticeRunResponse",
                "PracticeAttemptDetailResponse",
                "CreateAssessmentSubmissionRequest",
                "CreateAssessmentReviewRequest",
                "AssessmentResponse",
                "AssessmentPageResponse",
                "AssessmentProblemResponse",
                "AssessmentProblemPageResponse",
                "AssessmentSubmissionResponse",
                "AssessmentSubmissionPageResponse",
                "AssessmentReviewPageResponse",
                "AssessmentResultPageResponse",
                "SubmissionReportResponse",
                "TutorChatRequest",
                "TutorChatResponse",
                "TutorConversation",
                "TutorMessage",
                "CreateTutorConversationRequest",
                "UpdateTutorConversationRequest",
                "TutorConversationResponse",
                "TutorConversationListResponse",
                "TutorConversationMessagesResponse",
                "TutorConversationDeleteResponse",
                "TutorProfileOverview",
                "TutorWeakPoint",
                "TutorRecommendation",
                "TutorProfileResponse"
        }) {
            assertNotNull(api.getComponents().getSchemas().get(schema), schema);
        }

        // 批改报告是只读聚合：只回错因/建议与判题快照，不回完整代码、私有测试数据或模型原始输出。
        var report = api.getComponents().getSchemas().get("SubmissionReportResponse");
        var reportData = ((io.swagger.v3.oas.models.media.ObjectSchema) report.getProperties().get("data"));
        assertTrue(reportData.getProperties().containsKey("ai"));
        assertTrue(reportData.getProperties().containsKey("recommendation"));
        assertTrue(reportData.getRequired().contains("source"), "报告需标明来源（提交/练习）");
        assertFalse(reportData.getProperties().containsKey("code"));
        assertFalse(reportData.getProperties().containsKey("rawResponse"));

        // 助教会话落库：请求只带 conversationId，历史由服务端按会话取，不再接受前端上传。
        var tutorChat = api.getComponents().getSchemas().get("TutorChatRequest");
        assertTrue(tutorChat.getProperties().containsKey("conversationId"));
        assertFalse(tutorChat.getProperties().containsKey("history"), "历史改为服务端按会话读取");
        var tutorChatData =
                ((io.swagger.v3.oas.models.media.ObjectSchema)
                        api.getComponents().getSchemas().get("TutorChatResponse").getProperties().get("data"));
        assertTrue(tutorChatData.getRequired().contains("conversationId"));
        // 画像只回聚合数字与推荐，不回题面、代码或模型原始输出。
        var profileData =
                ((io.swagger.v3.oas.models.media.ObjectSchema)
                        api.getComponents().getSchemas().get("TutorProfileResponse").getProperties().get("data"));
        assertTrue(profileData.getRequired().containsAll(
                java.util.Set.of("hasData", "overview", "weakPoints", "recommendations")));

        var createProblem = api.getComponents().getSchemas().get("CreateAssessmentProblemRequest");
        assertTrue(createProblem.getRequired().contains("assessmentTestCases"));
        assertTrue(createProblem.getProperties().containsKey("practiceTestCases"));
        // 新建题目只允许函数传参判题。
        assertEquals(
                java.util.List.of("FUNCTION"),
                ((io.swagger.v3.oas.models.media.StringSchema) createProblem.getProperties().get("judgeMode"))
                        .getEnum());
        var problemTestCases = api.getComponents().getSchemas().get("AssessmentProblemTestCasesResponse");
        var problemTestCasesData =
                ((io.swagger.v3.oas.models.media.ObjectSchema)
                                problemTestCases.getProperties().get("data"))
                        .getRequired();
        assertTrue(problemTestCasesData.contains("assessmentTestCases"));
        assertTrue(problemTestCasesData.contains("practiceTestCases"));

        var submission = api.getComponents().getSchemas().get("AssessmentSubmission");
        assertTrue(submission.getProperties().containsKey("id"));
        assertEquals("string", ((io.swagger.v3.oas.models.media.StringSchema) submission.getProperties().get("id")).getType());
        var judge = api.getComponents().getSchemas().get("OjJudgeResult");
        assertTrue(judge.getProperties().containsKey("testCaseResults"));
        assertFalse(judge.getProperties().containsKey("input"));
        assertFalse(judge.getProperties().containsKey("expectedOutput"));
        assertFalse(judge.getProperties().containsKey("stdout"));
        assertFalse(judge.getProperties().containsKey("stderr"));

        assertFalse(submission.getProperties().containsKey("code"));
        assertFalse(submission.getProperties().containsKey("privateTestData"));
        assertTrue(api.getComponents().getSchemas().get("CreateAssessmentSubmissionRequest").getProperties().containsKey("code"));

        var result = api.getComponents().getSchemas().get("AssessmentResult");
        assertTrue(result.getProperties().containsKey("autoScore"));
        assertFalse(result.getProperties().containsKey("aiScore"));
        assertTrue(result.getProperties().containsKey("humanScore"));
        assertTrue(result.getProperties().containsKey("finalScore"));
        assertFalse(result.getProperties().containsKey("points"));

        var cwd = Path.of("").toAbsolutePath();
        var root = cwd.endsWith("backend") ? cwd.getParent() : cwd;
        assertEquals(-1, Files.mismatch(root.resolve("docs/api/openapi.yaml"), root.resolve("backend/src/main/resources/api-contract.yaml")));
    }
}
