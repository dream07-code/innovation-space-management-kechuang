package io.github.dream07code.innovationspace.ai.scoring;




import io.github.dream07code.innovationspace.config.properties.ScoringProperties;
import io.github.dream07code.innovationspace.ai.scoring.ScoringProviderRegistry;
import io.github.dream07code.innovationspace.ai.scoring.ScoringInput;
import io.github.dream07code.innovationspace.ai.scoring.MockReportScoringProvider;
import org.junit.jupiter.api.Test;import static org.junit.jupiter.api.Assertions.*;
class ProviderRegistryTest { @Test void mockProviderReturnsValidScoreAndUnknownProviderFails(){var p=new ScoringProperties();p.setEnabled(true);p.setProvider("mock");p.validate();var registry=new ScoringProviderRegistry(p,java.util.List.of(new MockReportScoringProvider()));assertEquals(3,registry.provider().score(new ScoringInput("DAILY","1","rubric","content")).score());p.setProvider("unknown");assertThrows(IllegalArgumentException.class,registry::provider);}}
