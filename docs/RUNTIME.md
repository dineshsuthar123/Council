# Runtime Routing and Budgets

Council uses task-aware routing plus bounded execution so interactive requests do
not wait for every possible provider when the marginal value is low.

## Research Mode

Research mode is enabled by `council.research.enabled=true`. Live external
research requires `TAVILY_API_KEY`, but Council can also build evidence packs
from source material pasted directly into the prompt.

```bash
TAVILY_API_KEY=tvly-...
```

`COUNCIL_RESEARCH_MODE` controls retrieval posture:

| Mode | Behavior |
| --- | --- |
| `auto` | `local_only` becomes `prompt_only`; other provider modes become `mixed`. |
| `prompt_only` | Parse prompt-provided sources only. No Tavily/search call is made. |
| `external` | Use external research when configured. |
| `mixed` | Combine prompt-provided sources with external search when allowed. |

`local_only` defaults to prompt-only behavior so a no-credit/offline run does
not unexpectedly call Tavily. To permit external research in local mode, set
`COUNCIL_RESEARCH_MODE=mixed` and `COUNCIL_EXTERNAL_RESEARCH_ENABLED=true`.
The effective mode and external-skip reason are returned from `/api/v1/health`
and persisted on the `ResearchPack`.

## Default Budgets

Configured under `council.orchestrator`:

| Task type | Request | Draft phase | Provider deadline | Draft fan-out | Early-stop threshold |
| --- | ---: | ---: | ---: | ---: | ---: |
| `GENERAL_REASONING` | 45s | 18s | 12s | 2 | 0.84 |
| `CODING` | 60s | 22s | 15s | 2 | 0.86 |
| `DEBUGGING` | 70s | 25s | 18s | 3 | 0.86 |
| `SYSTEM_DESIGN` | 90s | 30s | 22s | 3 | 0.88 |
| `BACKEND_ARCHITECTURE` | 90s | 30s | 22s | 3 | 0.88 |

Global fallback flags:

- `request-timeout-seconds`: overall wall-clock request budget.
- `draft-timeout-seconds`: maximum draft phase duration.
- `per-provider-deadline-seconds`: cap for any single draft provider.
- `early-stop-enabled`: enables cancellation of pending drafts.
- `early-stop-quality-threshold`: confidence threshold for stopping once a
  sufficient draft has arrived.
- `early-stop-min-improvement`: minimum expected improvement needed to keep
  waiting on pending providers.

## Routing Decisions

When routing is enabled, draft providers are selected by:

1. DRAFT role eligibility.
2. Enabled state and circuit-breaker cooldown state.
3. Concurrency availability.
4. Task-aware ordering.
5. Model diversity.
6. Task-specific `max-draft-providers` cap.
7. Configured fallback providers if the selected set is too small.

General and coding prompts use smaller fan-out for latency. Debugging and
architecture prompts keep deeper fan-out because disagreement and failure-mode
coverage matter more.

## Provider Modes

`COUNCIL_PROVIDER_MODE` controls which provider families can receive generation
requests:

| Mode | Behavior |
| --- | --- |
| `local_only` | Only `ollama-*` providers are selected. Hosted providers are not attempted. |
| `free_first` | Default. Local Ollama providers are tried first; hosted providers are reserved for configured escalation paths. |
| `hybrid` | Local and hosted providers can run together for deeper diversity. |
| `premium` | Hosted providers are preferred; local providers can still act as cheap critics or summarizers. |

The selected mode is persisted in trace run diagnostics and surfaced in health
and provider status responses.

## Local Execution Policy

Local models share one workstation's CPU/GPU memory, so Council does not treat
them like hosted APIs. The local execution policy is controlled by:

```bash
COUNCIL_LOCAL_EXECUTION_MODE=sequential
COUNCIL_LOCAL_MAX_CONCURRENCY=1
COUNCIL_LOCAL_COHORT_SIZE=1
COUNCIL_LOCAL_BETWEEN_MODEL_DELAY_MS=1000
```

| Execution mode | Use case |
| --- | --- |
| `sequential` | Default for `local_only`; safest for laptops and small GPUs. |
| `small_cohort` | Default for non-local-only modes; runs a small local batch before escalation. |
| `parallel` | For machines that can hold several local models concurrently. |

If a local model times out, provider outcomes include a safe remediation message
pointing operators to `COUNCIL_LOCAL_EXECUTION_MODE=sequential`,
`COUNCIL_LOCAL_MAX_CONCURRENCY=1`, and the local provider deadline knobs.

## Ollama Local Provider Family

Council can run without paid API credits by using Ollama's local `/api/chat`
endpoint. Four logical providers are configured:

| Provider id | Default model | Role |
| --- | --- | --- |
| `ollama-qwen-coder` | `qwen2.5-coder:7b` | Coding, backend drafts, pseudocode |
| `ollama-deepseek` | `deepseek-r1:8b` | Reasoning critic, invariant review, hard drafts |
| `ollama-llama` | `llama3.1:8b` | General reasoning and balanced drafts |
| `ollama-gemma` | `gemma3:4b` | Summarization and fast cheap drafts |

Install and pull the models:

```bash
ollama pull qwen2.5-coder:7b
ollama pull deepseek-r1:8b
ollama pull llama3.1:8b
ollama pull gemma3:4b
```

Use this when Spring Boot runs directly on the host:

```bash
COUNCIL_PROVIDER_MODE=local_only
OLLAMA_ENABLED=true
OLLAMA_BASE_URL=http://localhost:11434
```

Use this when Council runs inside Docker Compose and Ollama runs on the Windows
host:

```bash
COUNCIL_PROVIDER_MODE=local_only
OLLAMA_ENABLED=true
OLLAMA_BASE_URL=http://host.docker.internal:11434
LOCAL_ONLY_REQUEST_TIMEOUT_SECONDS=180
LOCAL_ONLY_DRAFT_TIMEOUT_SECONDS=120
LOCAL_ONLY_PER_PROVIDER_DEADLINE_SECONDS=90
COUNCIL_LOCAL_EXECUTION_MODE=sequential
COUNCIL_LOCAL_MAX_CONCURRENCY=1
COUNCIL_LOCAL_COHORT_SIZE=1
COUNCIL_LOCAL_BETWEEN_MODEL_DELAY_MS=1000
```

`local_only` selects enabled Ollama logical providers, but the local execution
policy controls how many are allowed to run at the same time. The longer
`LOCAL_ONLY_*` budgets are used only in this mode and protect local CPU/GPU
inference from the 12-22 second interactive deadlines used for hosted providers.

Provider status checks `/api/tags` only. It does not run generation during
normal health checks. If a model is missing, the status includes remediation
such as:

```text
ollama pull qwen2.5-coder:7b
```

Before debugging Council provider configuration, verify that the local Ollama
daemon is healthy:

```bash
ollama list
curl http://localhost:11434/api/tags
```

When Council runs in Docker and Ollama runs on the Windows host, the container
must use `OLLAMA_BASE_URL=http://host.docker.internal:11434`; `localhost` from
inside the container points back to the container, not the host daemon.
Verify the Docker host route with:

```bash
docker run --rm curlimages/curl:8.11.1 http://host.docker.internal:11434/api/tags
```

On Windows, Ollama startup can fail before Council is involved if a log file is
locked or the process cannot write to its log directory. In that case, `ollama
list` or the `/api/tags` check fails locally as well. Restart Ollama or clear the
local permission issue first, then re-run the verification commands.

Optional live preflight can be enabled with `OLLAMA_PREFLIGHT_ENABLED=true`.
The default suite never requires Ollama. To run the gated local smoke test:

```bash
mvn test -Dlocal.provider.tests=true
```

Local model limitations are intentional and visible: latency may be higher,
answer quality may be below premium hosted models, and confidence/model
agreement should be interpreted honestly from the judge output.

## Degraded Mode

Budget stops and provider cancellations are persisted as failed `DraftResult`
entries with explicit reasons, such as:

- `Draft generation timed out after per-provider deadline`
- `Draft skipped: early stop after sufficient draft confidence ...`
- `Draft skipped: remaining providers were unlikely to materially improve ...`

Metrics are emitted through:

- `council.orchestration.budget_stops`
- `council.orchestration.degraded`

The final answer still preserves the existing quality breakdown fields:
answer quality, winner confidence, model agreement, and rubric dimensions.

Trace redaction, retention, export outbox, operator auth, and browser smoke test
expectations are documented in [TRACE_OPERATIONS.md](TRACE_OPERATIONS.md).

## Blackbox AI Provider Family

Blackbox AI is configured as a provider family under
`council.providers.blackbox`. Each enabled logical model becomes a separate
Council provider, so it participates independently in drafting, ranking,
scorecards, traces, circuit breaking, and provider diagnostics.

Start with an entry in `.env` (which is ignored by Git):

```bash
BLACKBOX_GPT55_ENABLED=true
BLACKBOX_GPT55_API_KEY=your-key-here
BLACKBOX_GPT55_MODEL=blackboxai/openai/gpt-5.5
```

The full placeholder list is in `.env.example`. One Blackbox key can be used
for multiple logical models, while separate keys may be used for intentional
quota isolation. Do not use multiple keys or accounts to bypass provider rate
limits, and never commit a real key.

The model identifiers in the default configuration are examples only. Confirm
their availability in the Blackbox account/dashboard before enabling them.
Qwen remains an OpenRouter provider unless it is explicitly available and
configured in Blackbox. An enabled Blackbox model without a key remains visible
in provider status as unavailable with `API_KEY_MISSING`; it does not fail app
startup or receive routed traffic.

### Blackbox Preflight And Timeouts

Blackbox live preflight is disabled by default so app startup, local tests, and
forked PR CI do not consume quota:

```bash
BLACKBOX_PREFLIGHT_ENABLED=false
BLACKBOX_PREFLIGHT_TIMEOUT_MS=10000
BLACKBOX_PREFLIGHT_MAX_TOKENS=8
```

Operators can trigger a bounded validation pass from the admin API:

```bash
curl -u admin:your-password -X POST http://localhost:8080/api/v1/providers/preflight
```

The preflight uses a tiny "Reply with OK." request and persists only safe
metadata: provider id, model id, status, failure category, checked-at timestamp,
latency, and config warnings. API keys, Authorization headers, prompt bodies,
and raw upstream responses are not stored or rendered.

Long-running Blackbox routes can be tuned independently:

```bash
BLACKBOX_GPT55_TIMEOUT_MS=60000
BLACKBOX_GPT55_PRO_TIMEOUT_MS=90000
BLACKBOX_CLAUDE_SONNET_TIMEOUT_MS=60000
BLACKBOX_CLAUDE_OPUS_TIMEOUT_MS=90000
BLACKBOX_GEMINI_TIMEOUT_MS=45000
BLACKBOX_NEMOTRON_TIMEOUT_MS=60000
```

Provider status and traces expose the configured timeout, timeout source, and
request-size diagnostics so a 30s timeout is distinguishable from a model ID,
quota, schema, or auth problem.
