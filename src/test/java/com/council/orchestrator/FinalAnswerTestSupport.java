package com.council.orchestrator;

import com.council.research.ResearchPack;

public final class FinalAnswerTestSupport {

    private FinalAnswerTestSupport() {
    }

    public static String compose(String userQuery, String answer, ResearchPack researchPack) {
        return FinalAnswerCompletenessGuard.compose(userQuery, answer, researchPack);
    }
}
