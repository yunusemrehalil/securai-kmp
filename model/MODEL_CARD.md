# Securai XSS model card

## Model
- Architecture: MediaPipe Model Maker `average_word_embedding` classifier
  (Embedding[10003,16] → GlobalAveragePooling1D → Dense(16, relu) → Dense(2) → softmax)
- Tokenizer: delimiter regex `[^\w']+` (RE2, ASCII `\w`), case-sensitive,
  `<START>` prepend, `<PAD>` to seq_len 256, `<UNKNOWN>` fallback
- Labels: `['0', '1']` (threat = `"1"`)
- Source model sha256: `5cbc54d2bd52daa69f96bac6efc60cf884a574d9bdfba12814e0979b967e5f23`
- Model version: 1.0.0
- Trained: ~early 2025 (MediaPipe Model Maker 0.2.1.4, TensorFlow 2.15.0).
  Re-exported to `model.bin`/`vocab.txt` on 2026-07-14 via `model-pipeline/export_model.ipynb`.

## Training
Recorded from the original training run (MediaPipe Model Maker):
- Recipe: `SupportedModels.AVERAGE_WORD_EMBEDDING_CLASSIFIER`,
  `AverageWordEmbeddingHParams(epochs=10, batch_size=32, learning_rate=0)`.
  (`learning_rate=0` is the value the training configuration set; the model trained
  regardless — Model Maker's AWE path applies its own optimizer schedule. Recorded as-is.)
- Split: 80% train / 20% validation. Observed batch counts: 342 train, 86 val
  (≈ 10,944 / 2,752 samples).
- Final validation metrics (epoch 10 / `model.evaluate`, at the default 0.5 threshold):
  - accuracy **0.9942**, precision **1.0000**, recall **0.9890**, loss **0.0164**
  - F1 ≈ **0.9945**
- Note: metrics are at the classifier's default 0.5 decision threshold. Securai's
  runtime threshold (default 0.8) is a separate deployment knob; threshold-swept
  precision/recall can be added by re-evaluating the reference model over a labeled set.

## Data
- Source dataset (Kaggle): **Cross Site Scripting XSS Dataset for Deep Learning**,
  by Syed Saqlain Hussain — https://www.kaggle.com/datasets/syedsaqlainhussain/cross-site-scripting-xss-dataset-for-deep-learning
  - Identity corroborated by row count (~13,685 records vs. the notebook's 342+86 batches
    ≈ 13,696) and usage. CSV columns used: `input_text`, `label` (the public dataset is
    commonly documented with `Sentence`/`Label` columns — likely renamed for training).
  - Provenance per dataset description / literature: XSS payloads compiled from
    **PortSwigger** and **OWASP** cheat sheets, plus benign web-content samples.
- **Dataset license: UNKNOWN (Kaggle shows "License: Unknown").**
  ⚠️ **RELEASE BLOCKER.** Redistributing weights derived from this dataset is not
  explicitly permitted. Before any release (e.g. publishing to Maven Central), the model
  must be retrained on a clearly licensed corpus or explicit permission obtained — see
  "License status" below. Not a blocker for local development.

## License status
The dataset carries no explicit license, so the current `model.bin` is a **development
bootstrap** and is not cleared for redistribution. Before any release, one of the
following must happen:
1. Retrain on a self-built, clearly licensed corpus (e.g. MIT-licensed
   PayloadsAllTheThings, PortSwigger/OWASP cheat-sheet payloads under their respective
   terms, and a permissively licensed benign corpus) — fully reproducible and
   licensable end-to-end.
2. Obtain explicit licensing/permission for the existing dataset and its upstream sources.

Until then, the embedded model is suitable for local development and evaluation only.
