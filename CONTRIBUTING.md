# Contributing to Securai

Thanks for your interest in Securai! This is an on-device ML XSS detector for Kotlin
Multiplatform. Bug reports, fixes, tests, docs, and model improvements are all welcome.

By participating you agree to abide by our [Code of Conduct](CODE_OF_CONDUCT.md).
Contributions are accepted under the project's [Apache 2.0 license](LICENSE); by opening a
pull request you certify that you have the right to submit the work under that license.

## Ways to contribute

- **Report a bug** or **request a feature** via the
  [issue templates](https://github.com/yunusemrehalil/securai-kmp/issues/new/choose).
- **Improve the code or docs** with a pull request (see below).
- **Improve detection quality** by extending the model corpus and re-exporting the model
  (see [Regenerating the model](#regenerating-the-model)).

Please open an issue to discuss any substantial change before investing time in it, so we
can agree on the approach first.

## Project layout

| Path | What it is |
|---|---|
| `securai-core/` | Zero-dependency detection engine (tokenizer, embedded model, inference, inspection). Pure Kotlin, KMP. |
| `securai-ktor/` | Ktor client plugin built on `securai-core`. |
| `model/` | Committed build inputs: `model.bin`, `vocab.txt`, `fixtures.json` (+ provenance). **Generated — never hand-edited.** |
| `model-pipeline/` | The Colab notebook that produces and proves the `model/` inputs. |
| `benchmarks/` | JVM-only kotlinx-benchmark suite. Dev tooling; not published. |

## Building and testing

The project builds with the Gradle wrapper (`./gradlew`); no local Gradle install needed.
JDK 17+ is required. These are exactly the checks CI runs — run them before opening a PR:

```sh
./gradlew jvmTest                   # JVM unit tests
./gradlew testAndroidHostTest       # Android host (JVM) unit tests
./gradlew linuxX64Test              # Linux/Native tests (on a Linux host)
./gradlew iosSimulatorArm64Test     # iOS simulator tests (macOS + Xcode only)
./gradlew apiCheck                  # public API surface unchanged (see below)
./gradlew ktlintCheck               # code style
```

`./gradlew build` runs what the current host can build. The iOS test task needs macOS with
Xcode; if you're not on a Mac, that target is validated by CI.

Optional, for the relevant areas:

```sh
./gradlew :benchmarks:mainBenchmark   # run the benchmark suite (minutes)
./gradlew :benchmarks:coldInit        # measure cold-start over fresh JVMs
./gradlew dokkaGenerate               # build the API docs → build/dokka/html
```

## Code style

- Kotlin official style, enforced by **ktlint** (`ktlint_official`). Auto-format with
  `./gradlew ktlintFormat`; `ktlintCheck` must pass.
- **`explicitApi()` is on.** Every `public` declaration needs an explicit visibility and a
  KDoc comment. Keep the public surface minimal — prefer `internal` and concrete classes
  over new abstractions; abstractions should earn their place at a real variation point.
- Match the style of the surrounding code: comment density, naming, and idioms.

## Public API surface

The public API of both library modules is frozen by the
[binary-compatibility-validator](https://github.com/Kotlin/binary-compatibility-validator).
If your change intentionally alters the public API (adds, removes, or changes a `public`
declaration), regenerate the dumps and commit them with your change:

```sh
./gradlew apiDump      # updates api/*.api and api/*.klib.api
```

`apiCheck` fails in CI when the committed dumps don't match the code — that failure is the
validator asking you to review the API change and run `apiDump`, not a bug.

## Regenerating the model

The `model/` inputs (`model.bin`, `vocab.txt`, `fixtures.json`) are **generated and proven**
by [`model-pipeline/export_model.ipynb`](model-pipeline/export_model.ipynb), then embedded
into generated Kotlin by the `:securai-core:generateModelData` and `generateFixtures` Gradle
tasks. **Never edit the files in `model/` by hand** — re-run the notebook instead.

To change the model or its data:

1. Open the notebook in Google Colab and follow
   [`model-pipeline/README.md`](model-pipeline/README.md).
2. The run must be fully green on all three assert-gates:
   - **Gate A (graph):** extracted weights + NumPy forward pass ≡ the raw TFLite interpreter.
   - **Gate B (tokenizer):** the reference tokenizer ≡ the MediaPipe `TextClassifier` oracle.
   - **Gate C (artifacts):** the written files, re-read from disk, reproduce the oracle on
     every fixture.
3. Download and commit `model.bin`, `vocab.txt`, `fixtures.json`, and `manifest.json`, and
   update [`model/MODEL_CARD.md`](model/MODEL_CARD.md).

A failed gate means the extraction is wrong — fix the notebook, never the artifacts. The
model/tokenizer contract is documented in [`model/README.md`](model/README.md).

> ⚠️ The current weights are a **development bootstrap** — the training dataset's license is
> unknown, so the embedded model is not cleared for redistribution. Before any release, the
> model must be retrained on a clearly licensed corpus or explicit permission obtained; see
> the model card before opening a PR that publishes weights.

## Fixture policy

`model/fixtures.json` is the **parity contract**: each entry pairs an input with the
tokenizer's token ids and the MediaPipe oracle's post-softmax scores. The commonTest suite
asserts the pure-Kotlin engine reproduces both exactly (token-id exact match, scores within
`1e-5`) on every target, plus recall/false-positive quality gates over the corpus. This is
what catches tokenizer or inference drift across platforms.

- **Do not hand-edit `fixtures.json`.** It is regenerated by the notebook so its `tokenIds`
  and `scores` come from the proven tokenizer and the oracle, not from a person.
- To add coverage (new payloads, edge cases, locale/Unicode inputs), add rows to the
  notebook's corpus (`XSS_SAMPLES`, cell 7) and re-export so the new entries are oracle-backed.
- Never weaken a parity assertion to make a test pass. If parity legitimately needs to move,
  the model contract moves first (via a re-export), and the change is justified in the PR.

## Pull requests

1. Fork, and branch off `main` (e.g. `fix/oversize-body-guard`).
2. Keep the PR focused on one change; split unrelated work into separate PRs.
3. Add or update tests for behavior changes. New public API needs KDoc and an `apiDump`.
4. Run the checks under [Building and testing](#building-and-testing) locally; CI must be green.
5. Add a note under `## [Unreleased]` in [CHANGELOG.md](CHANGELOG.md) for anything
   user-visible.
6. Write clear commit messages (a concise imperative subject, and a body explaining *why*
   when it isn't obvious).

Maintainers review as time allows — thanks for your patience, and for contributing.
