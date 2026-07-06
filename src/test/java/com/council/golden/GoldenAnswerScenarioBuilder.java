package com.council.golden;

import com.council.research.ResearchPack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class GoldenAnswerScenarioBuilder {

    private String name;
    private String prompt;
    private String weakDraft = "";
    private String strongDraft = "";
    private ResearchPack researchPack = ResearchPack.notRequired();
    private final List<String> requiredHeadings = new ArrayList<>();
    private final List<String> requiredPhrases = new ArrayList<>();
    private final List<List<String>> requiredAnyPhrases = new ArrayList<>();
    private final List<String> forbiddenPhrases = new ArrayList<>();
    private final List<String> requiredCitations = new ArrayList<>();
    private final List<String> forbiddenCitations = new ArrayList<>();
    private int finalRecommendationMinSentences;
    private int finalRecommendationMaxSentences;
    private boolean requiresFinalRecommendationContract;
    private boolean requiresCodeBlock;
    private final List<String> pseudocodeKeywords = new ArrayList<>();
    private boolean noUnsafeDraftContext = true;
    private boolean expectNoInvariantViolations;
    private final Map<String, Double> expectedMinimumQualityDimensions = new LinkedHashMap<>();

    private GoldenAnswerScenarioBuilder(String name) {
        this.name = name;
    }

    public static GoldenAnswerScenarioBuilder scenario(String name) {
        return new GoldenAnswerScenarioBuilder(name);
    }

    public GoldenAnswerScenarioBuilder prompt(String prompt) {
        this.prompt = prompt;
        return this;
    }

    public GoldenAnswerScenarioBuilder weakDraft(String weakDraft) {
        this.weakDraft = weakDraft;
        return this;
    }

    public GoldenAnswerScenarioBuilder strongDraft(String strongDraft) {
        this.strongDraft = strongDraft;
        return this;
    }

    public GoldenAnswerScenarioBuilder researchPack(ResearchPack researchPack) {
        this.researchPack = researchPack;
        return this;
    }

    public GoldenAnswerScenarioBuilder requiredHeadings(String... headings) {
        requiredHeadings.addAll(List.of(headings));
        return this;
    }

    public GoldenAnswerScenarioBuilder requiredPhrases(String... phrases) {
        requiredPhrases.addAll(List.of(phrases));
        return this;
    }

    public GoldenAnswerScenarioBuilder requiredAny(String... phrases) {
        requiredAnyPhrases.add(List.of(phrases));
        return this;
    }

    public GoldenAnswerScenarioBuilder forbiddenPhrases(String... phrases) {
        forbiddenPhrases.addAll(List.of(phrases));
        return this;
    }

    public GoldenAnswerScenarioBuilder requiredCitations(String... citations) {
        requiredCitations.addAll(List.of(citations));
        return this;
    }

    public GoldenAnswerScenarioBuilder forbiddenCitations(String... citations) {
        forbiddenCitations.addAll(List.of(citations));
        return this;
    }

    public GoldenAnswerScenarioBuilder finalRecommendationSentences(int min, int max) {
        this.requiresFinalRecommendationContract = true;
        this.finalRecommendationMinSentences = min;
        this.finalRecommendationMaxSentences = max;
        return this;
    }

    public GoldenAnswerScenarioBuilder requiresCodeBlock(String... keywords) {
        this.requiresCodeBlock = true;
        pseudocodeKeywords.addAll(List.of(keywords));
        return this;
    }

    public GoldenAnswerScenarioBuilder allowDraftContext() {
        this.noUnsafeDraftContext = false;
        return this;
    }

    public GoldenAnswerScenarioBuilder expectNoInvariantViolations() {
        this.expectNoInvariantViolations = true;
        return this;
    }

    public GoldenAnswerScenarioBuilder expectedMinimumQualityDimension(String dimension, double minimum) {
        this.expectedMinimumQualityDimensions.put(dimension, minimum);
        return this;
    }

    public GoldenAnswerScenario build() {
        return new GoldenAnswerScenario(name, prompt, weakDraft, strongDraft, researchPack,
                requiredHeadings, requiredPhrases, requiredAnyPhrases, forbiddenPhrases,
                requiredCitations, forbiddenCitations, finalRecommendationMinSentences,
                finalRecommendationMaxSentences, requiresFinalRecommendationContract, requiresCodeBlock,
                pseudocodeKeywords, noUnsafeDraftContext, expectNoInvariantViolations,
                expectedMinimumQualityDimensions);
    }
}
