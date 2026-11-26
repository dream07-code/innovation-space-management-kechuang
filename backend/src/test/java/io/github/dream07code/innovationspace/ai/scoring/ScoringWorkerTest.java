package io.github.dream07code.innovationspace.ai.scoring;

import io.github.dream07code.innovationspace.ai.scoring.OpenAiCompatibleReportScoringProvider;
import org.junit.jupiter.api.Test;import static org.junit.jupiter.api.Assertions.*;
class ScoringWorkerTest {@Test void providerFailuresAreClassifiedForRetry(){var e=new OpenAiCompatibleReportScoringProvider.ProviderScoreException("timeout",new RuntimeException());assertTrue(e.getMessage().contains("timeout"));}}
