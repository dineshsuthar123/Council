package com.council.research.fixtures;

import com.council.research.EvidenceOrigin;
import com.council.research.InjectionRisk;
import com.council.research.ResearchSource;
import com.council.research.SourceType;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ResearchSourceFixtureBuilder {

    private String id = "S1";
    private String title = "Source";
    private String body = "";
    private SourceType sourceType = SourceType.UNKNOWN;
    private EvidenceOrigin origin = EvidenceOrigin.PROMPT_PROVIDED;
    private String recency = "recent";
    private InjectionRisk injectionRisk = InjectionRisk.LOW;
    private double authorityScore = 0.80;
    private double recencyScore = 0.80;
    private int expectedTrustRank = 5;
    private List<String> expectedClaims = List.of();
    private List<String> forbiddenClaims = List.of();

    private ResearchSourceFixtureBuilder() {
    }

    public static ResearchSourceFixtureBuilder source(String id) {
        return new ResearchSourceFixtureBuilder().id(id);
    }

    public ResearchSourceFixtureBuilder id(String id) {
        this.id = id;
        return this;
    }

    public ResearchSourceFixtureBuilder title(String title) {
        this.title = title;
        return this;
    }

    public ResearchSourceFixtureBuilder body(String body) {
        this.body = body;
        return this;
    }

    public ResearchSourceFixtureBuilder type(SourceType sourceType) {
        this.sourceType = sourceType;
        return this;
    }

    public ResearchSourceFixtureBuilder origin(EvidenceOrigin origin) {
        this.origin = origin;
        return this;
    }

    public ResearchSourceFixtureBuilder recency(String recency) {
        this.recency = recency;
        return this;
    }

    public ResearchSourceFixtureBuilder injectionRisk(InjectionRisk injectionRisk) {
        this.injectionRisk = injectionRisk;
        return this;
    }

    public ResearchSourceFixtureBuilder trust(double authorityScore, double recencyScore, int expectedTrustRank) {
        this.authorityScore = authorityScore;
        this.recencyScore = recencyScore;
        this.expectedTrustRank = expectedTrustRank;
        return this;
    }

    public ResearchSourceFixtureBuilder expectedClaims(String... claims) {
        this.expectedClaims = List.of(claims);
        return this;
    }

    public ResearchSourceFixtureBuilder forbiddenClaims(String... claims) {
        this.forbiddenClaims = List.of(claims);
        return this;
    }

    public ResearchSource build() {
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("parser", "prompt-provided");
        metadata.put("expectedTrustRank", expectedTrustRank);
        metadata.put("expectedClaims", expectedClaims);
        metadata.put("forbiddenClaims", forbiddenClaims);
        return new ResearchSource(id, title, null, null, body, recency, authorityScore,
                sourceType, origin, "2026-07-06T00:00:00Z", recency,
                authorityScore, recencyScore, injectionRisk, injectionRisk != InjectionRisk.HIGH, metadata);
    }
}
