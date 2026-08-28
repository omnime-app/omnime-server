---
name: verify
description: Verify the Omnime backend before review or commit — checks the module dependency rule (domain must not import infrastructure), then runs the full Gradle build and tests. Use after making changes across modules, or when the user asks to verify, check, or validate the build.
---

Run these in order and report each result. Do not stop at the first failure — run everything, then
summarize.

## 1. Architecture rules

One script covers the dependency rule (`domain:*` must never depend on `infrastructure:*`), Spring
leakage into domain modules, and `application.yml` growth:

```bash
scripts/check-architecture.sh
```

It exits non-zero and prints `file:line` for each violation. Report every hit, and propose the fix as
a **port in the domain module** implemented by infrastructure — never as a relaxed dependency or a
widened config file.

## 2. Build and tests

```bash
./gradlew build
```

This runs `spotlessCheck` too. If it fails only on formatting, run `./gradlew spotlessApply` and
re-run — don't hand-edit whitespace.

Testcontainers-backed tests need Docker; if one fails because Docker isn't running, say so explicitly
rather than reporting it as a code failure.

## Report

End with a short list: each check as pass/fail, and for each failure the file:line plus the smallest
fix that respects the architecture rules in AGENTS.md.
