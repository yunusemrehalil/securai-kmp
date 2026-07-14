# model-pipeline

Reproducible, self-verifying export of the Securai model into the library's build
inputs. The notebook is the **single source of truth**: it reads all configuration from
the model's own embedded metadata, proves correctness through three assert-gates, and
only then writes artifacts — nothing is assumed, nothing is patched after the fact.

## Run

1. Open [`export_model.ipynb`](export_model.ipynb) in Google Colab.
2. Upload your trained `xss_model.tflite` when prompted (cell 2).
3. **Runtime → Run all.** The run must be fully green:
   - **Gate A (graph):** extracted weights + NumPy forward pass ≡ raw TFLite
     interpreter on 100+ random token-id tensors.
   - **Gate B (tokenizer):** reference tokenizer (mirrors MediaPipe's
     `regex_tokenizer.cc` / `regex_preprocessor_calculator.cc`, with RE2's ASCII `\w`
     semantics) ≡ the MediaPipe `TextClassifier` oracle on validation texts including
     Turkish, emoji, CJK, mixed-case, empty, and over-length inputs.
   - **Gate C (artifacts):** the *written files* re-read from disk reproduce the
     oracle on every fixture.
4. Download `model.bin`, `vocab.txt`, `fixtures.json`, `manifest.json`, `MODEL_CARD.md`
   and commit the first four into [`../model/`](../model); complete the placeholders in
   the model card first.

A failed gate means the extraction is wrong — fix the notebook and re-run; never edit
the artifacts by hand.

## Before committing an export

- Extend `XSS_SAMPLES` (cell 7) with rows from the Kaggle **test split**.
- Fill in the model card: dataset name/URL, **license** (must permit redistributing
  derived weights — release blocker), training config, eval metrics.

## Provenance

`manifest.json` records the input model's SHA-256, all output hashes, pinned library
versions, the extracted configuration, and the measured gate deltas for every export.
