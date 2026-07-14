# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0/).

## [Unreleased]

Initial development toward `1.0.0`. Nothing has been published to Maven Central yet; the
embedded model remains a development bootstrap pending training-data license resolution
(see [`model/MODEL_CARD.md`](model/MODEL_CARD.md)).

### Added

- **`securai-core`** — pure-Kotlin, zero-dependency on-device XSS detection engine
  targeting Android, JVM, iOS, and Linux x64:
  - `TextClassifier` interface and `Classification` result.
  - `XssClassifier` — an embedded average-word-embedding model (tokenizer + forward pass),
    decoded lazily and shared process-wide; immutable and thread-safe. Behavior is proven
    identical to the MediaPipe reference runtime by fixture parity tests.
  - `RequestInspector` with `SecuraiRequest`, `InspectionResult`, `Field`, `SecuraiPolicy`,
    and `SecuraiLogger`: body → headers → params inspection, first-threat short-circuit,
    fail-closed-by-default policy, and a body-size guard.
- **`securai-ktor`** — Ktor 3.x client plugin built on `securai-core`:
  - `Securai` plugin installed via `install(Securai) { … }`, inspecting outgoing requests
    and blocking detected payloads before any network I/O.
  - Per-request `secured { fields = … }` DSL and an `inspectAllRequests` opt-in mode.
  - Configurable `threshold`, `failClosed`, `maxBodyBytes`, `logger`, and custom
    `classifier`; `SecuraiMode.BLOCK` (synthetic `403` via `onDenied`/`DeniedResponse`) or
    `SecuraiMode.THROW` (`SecuraiBlockedException`).
  - Body snapshotting for one-shot channel bodies, `Content-Encoding` gzip/deflate
    decoding, and charset-aware decoding for inspection.
- **Model toolchain** — a self-verifying Colab export pipeline (`model-pipeline/`) with
  three assert-gates, committed build inputs in `model/`, and Gradle codegen that embeds
  the model and parity fixtures into generated Kotlin on every platform.
- **Sample app** — a Compose Multiplatform demo (`sample/`) sharing one UI across desktop,
  iOS, and Android: send a message through a Securai-guarded Ktor client and see it allowed
  or blocked. The iOS target is exported as a framework for consumption from Xcode.
- **Benchmarks** — a JVM-only kotlinx-benchmark suite (`benchmarks/`) measuring
  `classify()`, per-request inspection, end-to-end interception, and cold start.
- **API docs** — Dokka (v2) multi-module HTML site, deployed to GitHub Pages on release and
  shipped as each artifact's `-javadoc.jar`.
- **Project docs** — README (overview, threat model, quickstart, config reference,
  performance) and community health files (Contributing guide, Code of Conduct,
  issue/PR templates).
- **CI** — GitHub Actions running tests on JVM, Android host, iOS simulator, and Linux,
  plus API-compatibility and lint checks.

[Unreleased]: https://github.com/yunusemrehalil/securai-kmp/commits/main
