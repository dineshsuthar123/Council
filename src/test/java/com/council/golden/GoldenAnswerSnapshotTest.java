package com.council.golden;

import com.council.orchestrator.FinalAnswerTestSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;

class GoldenAnswerSnapshotTest {

    @Test
    @DisplayName("Golden final-answer scenarios preserve semantic structure")
    void goldenFinalAnswerScenariosPreserveSemanticStructure() {
        for (GoldenAnswerScenario scenario : GoldenAnswerFixtures.all()) {
            String answer = scenario.hasStrongDraft()
                    ? scenario.strongDraft()
                    : FinalAnswerTestSupport.compose(
                    scenario.prompt(), scenario.weakDraft(), scenario.researchPack());

            GoldenAnswerAssertions.assertScenario(scenario, answer);
        }
    }

    @Test
    @DisplayName("Golden assertion helpers catch missing structure and unsafe leakage")
    void assertionHelpersCatchMissingStructure() {
        String answer = """
                ### Decision
                Use the safe option [S1].

                ### Concrete Algorithm
                ```text
                return safe_result
                ```
                """;

        GoldenAnswerAssertions.assertContainsHeadings(answer, java.util.List.of("### Decision"));
        GoldenAnswerAssertions.assertContainsCitations(answer, "S1");
        GoldenAnswerAssertions.assertContainsCodeBlock(answer);

        assertThrows(AssertionError.class,
                () -> GoldenAnswerAssertions.assertContainsHeadings(answer, java.util.List.of("### Tradeoffs")));
        assertThrows(AssertionError.class,
                () -> GoldenAnswerAssertions.assertContainsCitations(answer, "S2"));
        assertThrows(AssertionError.class,
                () -> GoldenAnswerAssertions.assertDoesNotContainAny(answer, java.util.List.of("safe option")));
        assertThrows(AssertionError.class,
                () -> GoldenAnswerAssertions.assertNoUnsafeDraftContext("### Draft Context\nunsafe"));
    }
}
