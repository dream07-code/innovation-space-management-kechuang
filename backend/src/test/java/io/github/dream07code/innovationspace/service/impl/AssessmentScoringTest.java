package io.github.dream07code.innovationspace.service.impl;




import io.github.dream07code.innovationspace.judge.OjVerdict;
import io.github.dream07code.innovationspace.judge.OjJudgeResult;
import io.github.dream07code.innovationspace.enums.ReviewStatus;
import static org.junit.jupiter.api.Assertions.*;

import io.github.dream07code.innovationspace.service.impl.AssessmentEvaluationServiceImpl;
import org.junit.jupiter.api.Test;

class AssessmentScoringTest {
    @Test
    void automaticScoreIsThePassedTestCaseRatio() {
        assertEquals(100, AssessmentEvaluationServiceImpl.autoScore(judge(OjVerdict.ACCEPTED, 7, 7)));
        assertEquals(86, AssessmentEvaluationServiceImpl.autoScore(judge(OjVerdict.WRONG_ANSWER, 6, 7)));
        assertEquals(50, AssessmentEvaluationServiceImpl.autoScore(judge(OjVerdict.WRONG_ANSWER, 3, 6)));
        assertEquals(0, AssessmentEvaluationServiceImpl.autoScore(judge(OjVerdict.COMPILATION_ERROR, 0, 7)));
    }

    @Test
    void internalErrorsAndEmptyCasesDoNotGetAnAutomaticScore() {
        assertNull(AssessmentEvaluationServiceImpl.autoScore(judge(OjVerdict.INTERNAL_ERROR, 0, 7)));
        assertNull(AssessmentEvaluationServiceImpl.autoScore(judge(OjVerdict.ACCEPTED, 0, 0)));
    }

    @Test
    void finalScoreScalesAutoAndHumanByItemScore() {
        // 20 分题通过 2/3：auto=67%，final=round(20*2/3)=13。
        assertEquals(13, AssessmentEvaluationServiceImpl.scale(20, 67));
        // 7 分题人工 85：final=round(7*85/100)=6。
        assertEquals(6, AssessmentEvaluationServiceImpl.scale(7, 85));
    }

    @Test
    void itemScore100KeepsLegacyPercentageIntact() {
        assertEquals(86, AssessmentEvaluationServiceImpl.scale(100, 86));
        assertEquals(100, AssessmentEvaluationServiceImpl.scale(100, 100));
        assertEquals(0, AssessmentEvaluationServiceImpl.scale(100, 0));
    }

    @Test
    void scaleRejectsMissingRatioAsNoFinalScore() {
        assertNull(AssessmentEvaluationServiceImpl.scale(20, null));
    }

    private static OjJudgeResult judge(OjVerdict verdict, int passed, int total) {
        return new OjJudgeResult(verdict, passed, total, 12, 2048, null);
    }
}
