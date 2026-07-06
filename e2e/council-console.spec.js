const { test, expect } = require("@playwright/test");
const axeModule = require("@axe-core/playwright");

const AxeBuilder = axeModule.default || axeModule.AxeBuilder;
const TRACE_ID = "11111111-2222-3333-4444-555555555555";

test.beforeEach(async ({ page }) => {
  await page.addInitScript(() => {
    window.EventSource = undefined;
  });
  await page.route("**/api/v1/**", async (route) => {
    const request = route.request();
    const url = new URL(request.url());
    const path = url.pathname;

    if (path === "/api/v1/health") {
      return json(route, {
        status: "UP",
        routingEnabled: true,
        providerMode: "free_first",
        localExecutionMode: "small_cohort",
        configuredProviders: ["groq", "nvidia", "ollama-qwen-coder"],
        routableProviders: ["ollama-qwen-coder", "groq", "nvidia"],
        usableProviders: ["groq", "nvidia"],
        availableProviders: ["groq", "nvidia"],
        unusableProviders: [],
        providerHealthSummary: { configured: 3, routable: 3, usable: 2, unusable: 0 },
        research: { enabled: true, available: false, provider: "tavily" }
      });
    }

    if (path === "/api/v1/reason" && request.method() === "POST") {
      return json(route, finalResponse());
    }

    if (!request.headers().authorization) {
      return json(route, { error: "UNAUTHORIZED", message: "Authentication is required." }, 401);
    }

    if (path === "/api/v1/providers/status") {
      return json(route, [
        {
          provider: "groq",
          model: "llama-3.3-70b",
          enabled: true,
          coolingDown: false,
          recentFailureRate: 0.02,
          totalSuccesses: 120,
          totalFailures: 3,
          roles: ["DRAFT", "SYNTHESIS"],
          availableConcurrencyPermits: 4,
          availableForRouting: true,
          timeoutMsConfigured: 60000,
          timeoutSource: "DEFAULT",
          preflightStatus: "PASSED",
          preflightLatencyMs: 122
        },
        {
          provider: "blackbox-gpt55-pro",
          model: "blackboxai/openai/gpt-5.4-pro",
          enabled: true,
          coolingDown: true,
          cooldownUntil: "2026-06-18T10:00:00Z",
          consecutive429Count: 2,
          recentFailureRate: 0.34,
          totalSuccesses: 19,
          totalFailures: 10,
          roles: ["DRAFT"],
          availableConcurrencyPermits: 0,
          availableForRouting: false,
          timeoutMsConfigured: 90000,
          timeoutSource: "PROVIDER_OVERRIDE",
          preflightStatus: "FAILED",
          preflightFailureCategory: "MODEL_NOT_FOUND_OR_UNAVAILABLE",
          preflightSafeMessage: "Model may be unavailable for this account or model ID may be invalid.",
          configWarnings: ["Provider id/display name suggests GPT-5.5 Pro but configured model is GPT-5.4 Pro."]
        }
      ]);
    }

    if (path === "/api/v1/providers/scorecards") {
      return json(route, [
        { provider: "groq", successRate: 0.98, p95LatencyMs: 1200, avgLatencyMs: 840, avgConfidence: 0.87 },
        { provider: "nvidia", successRate: 0.66, p95LatencyMs: 20000, avgLatencyMs: 9500, avgConfidence: 0.76 }
      ]);
    }

    if (path === "/api/v1/traces") {
      return json(route, {
        content: [
          {
            traceId: TRACE_ID,
            status: "COMPLETED",
            userQuery: "URL shortener deletion prompt",
            finalAnswer: "Return 404/410.",
            finalConfidence: 0.86,
            usedProviders: ["groq"],
            failedProviders: ["nvidia", "openrouter-qwen"],
            totalLatencyMs: 1234
          }
        ],
        totalElements: 1,
        number: 0,
        size: 8
      });
    }

    if (path === `/api/v1/traces/${TRACE_ID}/debug`) {
      return json(route, traceDebug());
    }

    return json(route, { error: "NOT_FOUND", message: `No fixture for ${path}` }, 404);
  });
});

test("homepage renders locked operator surfaces and passes critical accessibility checks", async ({ page }) => {
  await page.goto("/");

  await expect(page.getByRole("heading", { name: "Council operator console" })).toBeVisible();
  await expect(page.getByText("Admin access required").first()).toBeVisible();
  await expect(page.locator("#research-mode")).toHaveText("No key");
  await expect(page.locator("#configured-count")).toHaveText("3");
  await expect(page.locator("#routable-count")).toHaveText("3");
  await expect(page.locator("#available-count")).toHaveText("2");
  await expect(page.locator("#unusable-count")).toHaveText("0");

  const results = await new AxeBuilder({ page }).analyze();
  const serious = results.violations.filter((violation) => ["critical", "serious"].includes(violation.impact));
  expect(serious).toEqual([]);
});

test("degraded local_only health renders counts and unusable provider reasons", async ({ page }) => {
  await page.route("**/api/v1/health", async (route) => json(route, {
    status: "DEGRADED",
    degradedReason: "Provider mode is local_only but no local providers are currently usable.",
    routingEnabled: true,
    providerMode: "local_only",
    localExecutionMode: "sequential",
    configuredProviders: ["ollama-qwen-coder", "ollama-deepseek", "ollama-llama", "ollama-gemma"],
    routableProviders: ["ollama-qwen-coder", "ollama-deepseek", "ollama-llama", "ollama-gemma"],
    usableProviders: [],
    availableProviders: [],
    unusableProviders: [
      { provider: "ollama-qwen-coder", reason: "OLLAMA_NOT_RUNNING", providerType: "LOCAL" },
      { provider: "ollama-deepseek", reason: "MODEL_NOT_INSTALLED", providerType: "LOCAL" }
    ],
    providerHealthSummary: { configured: 4, routable: 4, usable: 0, unusable: 2 },
    research: { enabled: true, available: true, mode: "prompt_only", externalAllowed: false, provider: "tavily" }
  }));

  await page.goto("/");

  await expect(page.locator("#system-status")).toContainText("DEGRADED");
  await expect(page.locator("#configured-count")).toHaveText("4");
  await expect(page.locator("#routable-count")).toHaveText("4");
  await expect(page.locator("#available-count")).toHaveText("0");
  await expect(page.locator("#unusable-count")).toHaveText("2");
  await expect(page.getByText("Provider mode is local_only but no local providers are currently usable.")).toBeVisible();
  await expect(page.getByText("ollama-qwen-coder")).toBeVisible();
  await expect(page.getByText("Ollama Not Running")).toBeVisible();
  await expect(page.getByText("ollama-deepseek")).toBeVisible();
  await expect(page.getByText("Model Not Installed")).toBeVisible();
});

test("prompt submission renders structured answer, score cards, code, and source warning", async ({ page }) => {
  await page.goto("/");

  await page.locator("#query-input").fill("URL shortener deletion consistency under Redis and replica lag");
  await page.getByRole("button", { name: "Run council" }).click();

  await expect(page.locator(".score-card").filter({ hasText: "Answer quality" })).toBeVisible();
  await expect(page.locator(".score-card").filter({ hasText: "Model agreement" })).toBeVisible();
  await expect(page.getByText("N/A")).toBeVisible();
  await expect(page.getByText("Run health: Degraded")).toBeVisible();
  await expect(page.getByText("Provider coverage")).toBeVisible();
  await expect(page.getByText("Provider outcomes")).toBeVisible();
  await expect(page.getByText("Used / valid drafts")).toBeVisible();
  await expect(page.getByText("Failed attempts")).toBeVisible();
  await expect(page.getByRole("heading", { name: "Skipped" })).toBeVisible();
  await expect(page.getByText(/Skipped: early stop after valid draft confidence/)).toBeVisible();
  await expect(page.getByText("not attempted")).toBeVisible();
  await expect(page.getByText("Quality dimensions")).toBeVisible();
  await expect(page.getByText("Final rec sentences")).toBeVisible();
  await expect(page.getByText("No source pack was available")).toBeVisible();
  await expect(page.locator("pre.code-block")).toContainText("cached == DELETED");
});

test("admin unlock shows provider failures, trace list, and trace detail scoring", async ({ page }) => {
  await page.goto("/");

  await page.locator("#admin-username").fill("admin");
  await page.locator("#admin-password").fill("secret");
  await page.getByRole("button", { name: "Unlock ops" }).click();

  await expect(page.locator("#admin-auth-status")).toHaveText("Ops unlocked");
  await expect(page.getByText("groq")).toBeVisible();
  await expect(page.getByText("preflight Passed")).toBeVisible();
  await expect(page.getByText("preflight Failed (Model Not Found Or Unavailable)")).toBeVisible();
  await expect(page.getByText("Provider id/display name suggests GPT-5.5 Pro")).toBeVisible();
  await expect(page.getByText("URL shortener deletion prompt")).toBeVisible();

  await page.getByText("URL shortener deletion prompt").click();

  await expect(page.getByRole("heading", { name: /11111111/ })).toBeVisible();
  await expect(page.getByText("Provider outcomes")).toBeVisible();
  await expect(page.getByText("Timed out at 20s deadline")).toBeVisible();
  await expect(page.locator(".failure-category").filter({ hasText: "Timeout" })).toBeVisible();
  await expect(page.getByText(/timeout 20000 ms Provider Override/)).toBeVisible();
  await expect(page.getByText("Winner confidence")).toBeVisible();
  await expect(page.getByText("Only one valid draft was available; this is selection certainty")).toBeVisible();
});

function finalResponse() {
  return {
    traceId: TRACE_ID,
    finalAnswer: `### Decision
Return \`404 Not Found\` or \`410 Gone\`; never redirect a deleted alias.

### Core Safety Reasoning
Deletion tombstones beat active redirect cache entries, and replica reads are unsafe during the stated lag window.

### Tradeoffs
Deleted aliases prioritize correctness over low-latency stale availability. Analytics remains eventually consistent.

### Concrete Algorithm
\`\`\`java
if (cached == DELETED) return notFound();
return singleflight(alias, () -> primaryDb.findByAlias(alias));
\`\`\`

### Common Mistakes
- Trusting Redis TTL alone.
- Reading a lagging replica after deletion.
- Treating delayed analytics as redirect truth.`,
    judgeReason: "Only Groq produced a valid draft; answer quality is rubric-based.",
    usedProviders: ["groq"],
    failedProviders: ["nvidia", "openrouter-qwen"],
    confidence: 0.86,
    answerQuality: 0.86,
    winnerConfidence: 0.95,
    modelAgreement: null,
    runDiagnostics: {
      selectedProviders: 3,
      attemptedProviders: 2,
      validDraftProviders: 1,
      failedAttempts: 1,
      skippedProviders: 1,
      skippedEarlyStopProviders: 1,
      unavailableProviders: 0,
      providerCoverage: 0.3333,
      attemptCoverage: 0.6667,
      runHealth: "DEGRADED",
      runConfidence: 0.3333,
      degradedRunStatus: "Only 1 of 3 selected providers produced valid drafts."
    },
    providerFailures: [timeoutFailure()],
    providerOutcomes: [
      {
        providerId: "groq",
        displayName: "Groq",
        model: "llama-3.3-70b",
        status: "SUCCEEDED",
        safeMessage: "Draft succeeded.",
        attempted: true,
        validDraftProduced: true,
        latencyMs: 900,
        attemptCount: 1
      },
      {
        providerId: "nvidia",
        displayName: "NVIDIA Nemotron",
        model: "nemotron",
        status: "FAILED",
        failureCategory: "TIMEOUT",
        safeMessage: "Timed out at 20s deadline",
        attempted: true,
        validDraftProduced: false,
        latencyMs: 20000,
        attemptCount: 2,
        retryAttempted: true
      },
      {
        providerId: "blackbox-gpt55",
        displayName: "Blackbox GPT 5.5",
        model: "gpt-5.5",
        status: "SKIPPED_EARLY_STOP",
        skipReason: "Skipped: early stop after valid draft confidence 0.95 >= threshold 0.94",
        safeMessage: "Skipped: early stop after valid draft confidence 0.95 >= threshold 0.94",
        attempted: false,
        validDraftProduced: false,
        attemptCount: 0
      }
    ],
    dimensions: {
      correct_endpoint_decision: 0.92,
      deletion_safety: 0.84,
      replica_lag_awareness: 0.78,
      pseudocode: 0.75,
      final_recommendation_sentence_count: 7,
      final_recommendation_required_min: 8,
      final_recommendation_required_max: 12,
      final_recommendation_contract_satisfied: 0,
      custom_future_dimension: 0.58
    },
    research: {
      required: true,
      reason: "The prompt was treated as research-sensitive, but no source pack was returned.",
      queries: ["URL shortener deletion consistency"],
      sources: [],
      errorMessage: "TAVILY_API_KEY is not configured."
    },
    invariants: {
      evaluated: true,
      checked: ["url.tombstone_precedes_active_cache"],
      violations: [],
      overallCap: 0.85
    }
  };
}

function traceDebug() {
  return {
    ...finalResponse(),
    status: "COMPLETED",
    userQuery: "URL shortener deletion prompt",
    totalLatencyMs: 1234,
    createdAt: "2026-06-18T09:00:00Z",
    completedAt: "2026-06-18T09:00:01Z",
    totalDrafts: 3,
    successfulDrafts: 1,
    failedDrafts: 2,
    draftResults: {
      drafts: [
        {
          provider: "groq",
          model: "llama-3.3-70b",
          status: "SUCCESS",
          summary: "Tombstone-first answer succeeded.",
          latencyMs: 900
        },
        {
          provider: "nvidia",
          model: "nemotron",
          status: "FAILURE",
          errorMessage: "Timed out at 20s deadline",
          latencyMs: 20000,
          failureDetails: {
            ...timeoutFailure()
          }
        },
        {
          provider: "blackbox-gpt55",
          model: "gpt-5.5",
          status: "SKIPPED",
          outcomeStatus: "SKIPPED_EARLY_STOP",
          errorMessage: "Skipped: early stop after valid draft confidence 0.95 >= threshold 0.94",
          latencyMs: 0
        }
      ]
    },
    researchContext: finalResponse().research,
    invariantFindings: finalResponse().invariants
  };
}

function timeoutFailure() {
  return {
    providerId: "nvidia",
    displayName: "NVIDIA Nemotron",
    model: "nemotron",
    baseUrlHost: "integrate.api.nvidia.com",
    failureCategory: "TIMEOUT",
    safeMessage: "Timed out at 20s deadline",
    latencyMs: 20000,
    retryAttempted: true,
    attemptCount: 2,
    circuitBreakerState: "CLOSED",
    timeoutMsConfigured: 20000,
    timeoutSource: "PROVIDER_OVERRIDE",
    promptTokenEstimate: 900,
    requestSizeBytes: 3600
  };
}

function json(route, payload, status = 200) {
  return route.fulfill({
    status,
    contentType: "application/json",
    body: JSON.stringify(payload)
  });
}
