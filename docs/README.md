# Council Documentation

This directory contains the durable documentation for Council. Root-level
Markdown is intentionally kept small so contributors can find product docs,
runtime docs, and contribution rules without sorting through generated reports.

## Start Here

- `../README.md`: project overview, quick setup, public endpoints, and current progress.
- `../CONTRIBUTING.md`: local development, deterministic tests, provider test strategy, and PR workflow.

## Architecture And API

- `ARCHITECTURE.md`: package layout, data flow, routing, resilience, persistence, and scaling notes.
- `API.md`: REST endpoints, request/response shapes, status codes, and examples.

## Runtime And Operations

- `RUNTIME.md`: provider modes, local Ollama mode, routing budgets, early stop, degraded mode, and health diagnostics.
- `TRACE_OPERATIONS.md`: trace redaction, retention, export outbox, debug artifacts, and operator UX.

## Quality And CI

- `EVALUATOR.md`: deterministic scoring, invariant critic, mutation harness, and score caps.
- `CI.md`: GitHub Actions, deterministic test isolation, coverage gates, SBOM, dependency review, and live-test policy.
