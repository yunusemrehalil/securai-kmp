# Model artifacts

Build inputs produced — and **proven** through three assert-gates — by
[`../model-pipeline/export_model.ipynb`](../model-pipeline/export_model.ipynb).
Never edit these by hand; re-run the notebook instead.

| File | Consumed by |
|---|---|
| `model.bin` | `:securai-core:generateModelData` → `ModelData.kt` (commonMain) |
| `vocab.txt` | `:securai-core:generateModelData` → `ModelData.kt` (commonMain) |
| `fixtures.json` | `:securai-core:generateFixtures` → `FixturesData.kt` (commonTest) |
| `manifest.json` | provenance record (hashes, versions, gate results) — not embedded |
| `MODEL_CARD.md` | documentation — not embedded |

They are **committed to the repo**: the Gradle build embeds them into generated Kotlin
so the model ships inside the library on every platform — klibs cannot carry resource
files to iOS consumers, so code-generation is the only mechanism that works identically
on Android, JVM, and iOS.

All multi-byte numbers below are **little-endian**; floats are IEEE-754 `float32`.

---

## `model.bin` — format `SCRA1`

An `average_word_embedding` text classifier (MediaPipe Model Maker architecture):
`Embedding → GlobalAveragePooling1D → Dense(relu) → Dense → softmax`.

```
offset  type            field
0       u8[5]           magic = "SCRA1"
5       u32             vocabSize      V   (10003)
9       u32             embedDim       D   (16)
13      u32             seqLen         S   (256)
17      u32             numClasses     C   (2)
21      f32[V*D]        embedding      row-major [V, D]; row v = embedding of token id v
...     f32[D*D]        dense1_weight  row-major [D, D]  (hidden layer, ReLU)
...     f32[D]          dense1_bias    [D]
...     f32[C*D]        dense2_weight  row-major [C, D]  (output layer)
...     f32[C]          dense2_bias    [C]
```

**Weight orientation** is `[out, in]` row-major — the native TFLite `FULLY_CONNECTED`
layout — so the forward pass is `y[o] = bias[o] + Σ_i weight[o][i] * x[i]` with no
transpose.

**Forward pass** (what `:securai-core` implements; validated by the notebook's Gate A
on random token-id tensors and Gate C on the written file):

1. tokenize text → `S` token ids (see [tokenizer](#tokenizer))
2. `pooled[d] = mean over all S positions of embedding[id][d]` (padding rows included —
   `GlobalAveragePooling1D` does not mask)
3. `h = relu(dense1_weight · pooled + dense1_bias)`
4. `logits = dense2_weight · h + dense2_bias`
5. `scores = softmax(logits)`; threat score = `scores[1]` (label `"1"`)

## `vocab.txt`

Byte-exact copy of the model's embedded associated file. One `token<space>id` per line
(`\r` stripped), ids dense from 0. Special tokens `<PAD>`=0, `<START>`=1, `<UNKNOWN>`=2
are looked up **by name from this file** at load time (mirroring the MediaPipe runtime),
not assumed.

## <a name="tokenizer"></a>Tokenizer contract

Derived from the model's own `TFLITE_METADATA` (`RegexTokenizerOptions`) and the
MediaPipe runtime sources (`regex_tokenizer.cc`, `regex_preprocessor_calculator.cc`),
and proven against the MediaPipe `TextClassifier` oracle by the notebook's Gate B:

1. **no case folding** — the runtime tokenizer has none; this model is case-sensitive
2. split on the metadata's delimiter regex `[^\w']+` with **RE2 semantics**: `\w` is
   ASCII-only (`[0-9A-Za-z_]`), so every non-ASCII character is a delimiter. Kotlin
   must use an explicit `[^0-9A-Za-z_']+` class — never a Unicode-aware `\w`
3. drop empty tokens; map tokens to vocab ids with `<UNKNOWN>` fallback
4. prepend `<START>` (only if present in the vocab)
5. pad with `<PAD>` / truncate to `seqLen` = 256

---

## `fixtures.json` → format `SCFX1` (generated, embedded in commonTest)

`fixtures.json` entries: `{ "text", "kind" (xss|benign|edge), "tokenIds", "scores" }`,
where `tokenIds` is the proven tokenizer output and `scores` are the MediaPipe oracle's
post-softmax probabilities. `:securai-core:generateFixtures` re-encodes it into:

```
offset  type            field
0       u8[5]           magic = "SCFX1"
5       u32             count
repeat count times:
        u32             textLen
        u8[textLen]     text (UTF-8)
        u32             tokenCount
        i32[tokenCount] tokenIds
        u32             scoreCount
        f32[scoreCount] scores
```

`kind` is corpus metadata and is not encoded into the binary.
