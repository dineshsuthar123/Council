package com.council.golden;

import com.council.research.ResearchPack;

import java.util.List;
import java.util.Map;

public record GoldenAnswerScenario(
        String name,
        String prompt,
        String weakDraft,
        String strongDraft,
        ResearchPack researchPack,
        List<String> requiredHeadings,
        List<String> requiredPhrases,
        List<List<String>> requiredAnyPhrases,
        List<String> forbiddenPhrases,
        List<String> requiredCitations,
        List<String> forbiddenCitations,
        int finalRecommendationMinSentences,
        int finalRecommendationMaxSentences,
        boolean requiresFinalRecommendationContract,
        boolean requiresCodeBlock,
        List<String> pseudocodeKeywords,
        boolean noUnsafeDraftContext,
        boolean expectNoInvariantViolations,
        Map<String, Double> expectedMinimumQualityDimensions
) {
    public GoldenAnswerScenario {
        requiredHeadings = copy(requiredHeadings);
        requiredPhrases = copy(requiredPhrases);
        requiredAnyPhrases = requiredAnyPhrases == null
                ? List.of()
                : requiredAnyPhrases.stream().map(List::copyOf).toList();
        forbiddenPhrases = copy(forbiddenPhrases);
        requiredCitations = copy(requiredCitations);
        forbiddenCitations = copy(forbiddenCitations);
        pseudocodeKeywords = copy(pseudocodeKeywords);
        expectedMinimumQualityDimensions = expectedMinimumQualityDimensions == null
                ? Map.of()
                : Map.copyOf(expectedMinimumQualityDimensions);
        researchPack = researchPack == null ? ResearchPack.notRequired() : researchPack;
    }

    public boolean hasStrongDraft() {
        return strongDraft != null && !strongDraft.isBlank();
    }

    private static List<String> copy(List<String> values) {
        return values == null ? List.of() : List.copyOf(values);
    }
}
