package com.council.research.fixtures;

import com.council.research.ResearchPack;
import com.council.research.ResearchSource;

import java.util.List;

public record ResearchEvidenceFixture(
        String name,
        String prompt,
        ResearchPack pack,
        List<ResearchSource> sources,
        List<String> expectedClaims,
        List<String> forbiddenClaims
) {
    public ResearchEvidenceFixture {
        sources = sources == null ? List.of() : List.copyOf(sources);
        expectedClaims = expectedClaims == null ? List.of() : List.copyOf(expectedClaims);
        forbiddenClaims = forbiddenClaims == null ? List.of() : List.copyOf(forbiddenClaims);
    }
}
