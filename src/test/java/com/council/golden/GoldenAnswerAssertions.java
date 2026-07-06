package com.council.golden;

import com.council.judge.ProductionConsistencyCalibrator;
import com.council.judge.ResearchQualityCalibrator;
import com.council.judge.invariant.InvariantCriticResult;
import com.council.judge.invariant.InvariantViolationCritic;
import com.council.judge.research.FinalRecommendationContractChecker;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public final class GoldenAnswerAssertions {

    private static final Pattern FENCED_CODE = Pattern.compile("(?s)```.+?```");
    private static final FinalRecommendationContractChecker FINAL_RECOMMENDATION =
            new FinalRecommendationContractChecker();

    private GoldenAnswerAssertions() {
    }

    public static void assertScenario(GoldenAnswerScenario scenario, String answer) {
        InvariantCriticResult invariantResult = null;
        assertContainsHeadings(answer, scenario.requiredHeadings());
        assertContainsAll(answer, scenario.requiredPhrases());
        for (List<String> anchors : scenario.requiredAnyPhrases()) {
            assertContainsAny(answer, anchors);
        }
        assertDoesNotContainAny(answer, scenario.forbiddenPhrases());
        assertContainsCitations(answer, scenario.requiredCitations().toArray(String[]::new));
        for (String citation : scenario.forbiddenCitations()) {
            assertDoesNotCite(answer, citation);
        }
        if (scenario.noUnsafeDraftContext()) {
            assertNoUnsafeDraftContext(answer);
        }
        if (scenario.requiresFinalRecommendationContract()) {
            assertFinalRecommendationSentenceCount(answer,
                    scenario.finalRecommendationMinSentences(),
                    scenario.finalRecommendationMaxSentences());
        }
        if (scenario.requiresCodeBlock()) {
            assertContainsCodeBlock(answer);
            assertContainsPseudocodeKeywords(answer, scenario.pseudocodeKeywords());
        }
        if (scenario.expectNoInvariantViolations()) {
            invariantResult = invariantResult(scenario, answer);
            InvariantCriticResult checkedResult = invariantResult;
            assertFalse(checkedResult.hasViolations(), () -> scenario.name()
                    + " should not have invariant violations: " + checkedResult.violations());
        }
        if (!scenario.expectedMinimumQualityDimensions().isEmpty()) {
            invariantResult = invariantResult == null ? invariantResult(scenario, answer) : invariantResult;
            assertMinimumQualityDimensions(scenario, answer, invariantResult);
        }
    }

    public static void assertContainsHeadings(String answer, List<String> headings) {
        for (String heading : headings) {
            assertTrue(answer.contains(heading), () -> "Missing heading: " + heading + "\nAnswer:\n" + answer);
        }
    }

    public static void assertContainsAny(String answer, List<String> phrases) {
        String lower = normalize(answer);
        boolean found = phrases.stream().map(GoldenAnswerAssertions::normalize).anyMatch(lower::contains);
        assertTrue(found, () -> "Expected one of " + phrases + "\nAnswer:\n" + answer);
    }

    public static void assertContainsAll(String answer, List<String> phrases) {
        String lower = normalize(answer);
        for (String phrase : phrases) {
            assertTrue(lower.contains(normalize(phrase)), () -> "Missing phrase: " + phrase + "\nAnswer:\n" + answer);
        }
    }

    public static void assertDoesNotContainAny(String answer, List<String> phrases) {
        String lower = normalize(answer);
        for (String phrase : phrases) {
            assertFalse(lower.contains(normalize(phrase)),
                    () -> "Forbidden phrase survived: " + phrase + "\nAnswer:\n" + answer);
        }
    }

    public static void assertContainsCitations(String answer, String... sourceIds) {
        for (String sourceId : sourceIds) {
            String normalized = sourceId.startsWith("[") ? sourceId : "[" + sourceId + "]";
            assertTrue(answer.contains(normalized), () -> "Missing citation " + normalized + "\nAnswer:\n" + answer);
        }
    }

    public static void assertDoesNotCite(String answer, String sourceId) {
        String normalized = sourceId.startsWith("[") ? sourceId : "[" + sourceId + "]";
        assertFalse(answer.contains(normalized), () -> "Unexpected citation " + normalized + "\nAnswer:\n" + answer);
    }

    public static void assertFinalRecommendationSentenceCount(String answer, int min, int max) {
        String prompt = "Final recommendation must be " + min + "-" + max + " sentences.";
        FinalRecommendationContractChecker.ContractResult contract = FINAL_RECOMMENDATION.evaluate(prompt, answer);
        assertTrue(contract.satisfied(), () -> "Expected final recommendation to have " + min + "-" + max
                + " sentences, got " + contract.sentenceCount() + ": " + contract.sectionPreview());
    }

    public static void assertContainsCodeBlock(String answer) {
        assertTrue(FENCED_CODE.matcher(answer).find(), () -> "Expected fenced code block.\nAnswer:\n" + answer);
    }

    public static void assertContainsPseudocodeKeywords(String answer, List<String> keywords) {
        assertContainsAll(answer, keywords);
    }

    public static void assertNoUnsafeDraftContext(String answer) {
        assertDoesNotContainAny(answer, List.of("Draft Context", "unsafe draft", "rejected draft"));
    }

    private static void assertMinimumQualityDimensions(GoldenAnswerScenario scenario,
                                                       String answer,
                                                       InvariantCriticResult invariantResult) {
        Map<String, Double> dimensions = scenario.researchPack().required()
                ? ResearchQualityCalibrator.qualityScore(scenario.prompt(), answer, scenario.researchPack(),
                0.92, invariantResult).dimensions()
                : ProductionConsistencyCalibrator.qualityScore(answer, null, 0.92, invariantResult).dimensions();
        for (Map.Entry<String, Double> expectation : scenario.expectedMinimumQualityDimensions().entrySet()) {
            double actual = dimensions.getOrDefault(expectation.getKey(), 0.0);
            assertTrue(actual >= expectation.getValue(), () -> scenario.name() + " dimension "
                    + expectation.getKey() + " expected >= " + expectation.getValue()
                    + " but was " + actual + "; dimensions=" + dimensions);
        }
    }

    private static InvariantCriticResult invariantResult(GoldenAnswerScenario scenario, String answer) {
        return new InvariantViolationCritic().evaluate(scenario.prompt(), answer, scenario.researchPack());
    }

    private static String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }
}
