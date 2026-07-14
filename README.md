# Securai (Kotlin Multiplatform)

On-device ML-powered XSS detection for HTTP clients: a pure-Kotlin inference engine with
zero native dependencies, shipped as a Ktor client plugin. It inspects **outgoing**
requests and blocks those carrying a cross-site-scripting payload — before they leave the
device. Targets Android, JVM, iOS, and Linux x64.

> **Status: early development.** APIs are not stable and no artifact has been published to
> Maven Central yet. The embedded model is a development bootstrap whose training-data
> license is still being resolved (see [The model](#the-model)).

## Why

XSS payloads that flow *through* your app — a comment, a profile field, a search term that
gets forwarded to your backend or a third-party API — are a real exfiltration and
stored-XSS vector. Securai adds a lightweight, on-device filter that recognizes payload-shaped
text and stops the request client-side, as **defense in depth**:

- **On-device, zero dependencies.** `securai-core` is pure Kotlin (stdlib only) — no
  MediaPipe, no TensorFlow Lite, no native `.so`. The ~640 KB model is embedded and decoded
  in-process, so there is no runtime download and no ABI restriction.
- **Multiplatform, identical behavior.** The same tokenizer and inference run on every
  target, verified against the reference MediaPipe runtime by fixture parity tests.
- **Cheap.** ~2 µs per `classify()` and ~57 ms one-time cold start on an Apple M1 (see
  [Performance](#performance)).

| Module | Purpose |
|---|---|
| `securai-core` | Zero-dependency detection engine: tokenizer, embedded model, inference, inspection policy |
| `securai-ktor` | Ktor client plugin that inspects outgoing requests and blocks detected payloads |

## Threat model

Securai is a **client-side, outbound, defense-in-depth filter for XSS-payload-shaped text.**
Know exactly what that means before you rely on it.

**What it does:**

- Inspects the parts of an *outgoing* request you select — body, header values, query
  parameters — in the order **body → headers → params**, and blocks on the first detected
  threat before any network I/O happens.
- Runs a statistical classifier (an average-word-embedding model) that scores text for
  resemblance to known XSS payloads, using a tunable decision threshold.
- Fails closed by default: a request it cannot inspect (a classifier error, or a body over
  the size limit) is treated as a threat unless you opt into fail-open.

**What it does _not_ protect against:**

- **It is not a WAF and not a substitute for server-side defenses.** The authoritative XSS
  defenses are contextual **output encoding** and a **Content-Security-Policy** where the
  data is rendered. Securai reduces exposure; it does not replace those.
- **It only sees what this client sends.** It does not inspect responses, other clients,
  the DOM, or anything server-side. It cannot stop stored XSS that reached your backend by
  another path.
- **Only XSS-shaped payloads.** It does not detect SQL injection, SSRF, command/path
  injection, CSRF, auth flaws, or data exfiltration in general.
- **It is statistical, not a guarantee.** Expect false negatives and false positives; a
  determined adversary can craft evasions. Treat a block as a strong signal, not proof, and
  a pass as "no payload recognized," not "safe."
- **It only inspects what you opt in.** Fields not selected via `secured { }` (or all
  fields when `inspectAllRequests` is on) are never examined. Bodies are inspected as text
  via the request's charset; it does not semantically parse multipart parts or binary
  content.
- **It is not transport security.** It does not replace TLS, certificate pinning, or secret
  management.

## Quickstart

`securai-ktor` is a common-code Ktor client plugin, so the setup is identical on every
platform — only the [Ktor engine](https://ktor.io/docs/client-engines.html) differs.

**1. Add the dependency** (no stable release yet — see the status note above; until then,
build from source or use the `-SNAPSHOT` version):

```kotlin
// build.gradle.kts — in commonMain for KMP, or the platform module for single-target apps
dependencies {
    implementation("io.github.yunusemrehalil:securai-ktor:1.0.0-SNAPSHOT")
    // Pick a Ktor engine for each platform you ship:
    // Android / JVM : io.ktor:ktor-client-okhttp   (or ktor-client-cio)
    // iOS           : io.ktor:ktor-client-darwin
    // Linux         : io.ktor:ktor-client-cio
}
```

| Platform | Typical Ktor engine artifact |
|---|---|
| Android | `ktor-client-okhttp` / `ktor-client-cio` |
| JVM (desktop/server) | `ktor-client-cio` / `ktor-client-okhttp` |
| iOS | `ktor-client-darwin` |
| Linux x64 | `ktor-client-cio` |

**2. Install the plugin** on your `HttpClient` (common code):

```kotlin
import io.github.yunusemrehalil.securai.ktor.Securai
import io.ktor.client.HttpClient

val client = HttpClient(engine) {
    install(Securai) {
        threshold = 0.8f        // decision threshold in [0, 1]
        failClosed = true       // block requests we cannot inspect
    }
}
```

> **Install Securai _before_ `Auth` and `HttpRequestRetry`.** Send interceptors nest in
> installation order — the first-installed plugin runs outermost — so installing Securai
> first means a blocked request never triggers a token refresh and is never retried.

**3. Opt a request into inspection** with the per-request `secured { }` DSL:

```kotlin
import io.github.yunusemrehalil.securai.core.Field
import io.github.yunusemrehalil.securai.ktor.secured

val response = client.post("https://api.example.com/comment") {
    secured { fields = setOf(Field.BODY, Field.PARAM) }
    setBody(userComment)
}
// If the comment carries an XSS payload, `response.status` is 403 and no request is sent.
```

### `secured { }` examples

```kotlin
// Inspect everything (body, headers, and query params) — the default when no fields given:
client.post(url) {
    secured()
    setBody(payload)
}

// Inspect only the body:
client.get(url) {
    secured { fields = setOf(Field.BODY) }
}

// Inspect body + query params, but not headers:
client.post(url) {
    secured { fields = setOf(Field.BODY, Field.PARAM) }
    setBody(payload)
}
```

To inspect **every** outgoing request instead of opting in per call, set
`inspectAllRequests = true` at install time. `secured { }` then *narrows* what a given
request inspects, and `secured { fields = emptySet() }` opts a request out entirely.

### Handling a block

By default a blocked request resolves to a synthetic `403` response and the network is never
touched. You can customize the response, or switch to throwing instead:

```kotlin
install(Securai) {
    // Customize the returned response (BLOCK mode, the default):
    onDenied = { context ->
        DeniedResponse(
            status = HttpStatusCode.UnprocessableEntity,
            body = """{"error":"blocked","field":"${context.result.offendingField}"}"""
                .encodeToByteArray(),
        )
    }
}

// …or make blocked requests throw SecuraiBlockedException instead of returning a response:
install(Securai) { mode = SecuraiMode.THROW }
```

## Configuration reference

Install-time options on `install(Securai) { … }`:

| Option | Type | Default | Description |
|---|---|---|---|
| `threshold` | `Float` | `0.8` | Decision threshold in `[0, 1]`; a value is a threat when its threat score `≥ threshold`. Lower catches more, with more false positives. Ignored when a custom `classifier` is set. |
| `failClosed` | `Boolean` | `true` | How to resolve an inspection error (classifier exception, or oversize body): `true` blocks, `false` allows. |
| `maxBodyBytes` | `Long` | `1 MiB` | Largest body inspected, in UTF-8 bytes. A larger body is treated as un-inspectable and resolved per `failClosed`, never buffered unbounded. |
| `logger` | `SecuraiLogger` | `SecuraiLogger.None` | Diagnostics sink; e.g. `SecuraiLogger { println(it) }`. |
| `inspectAllRequests` | `Boolean` | `false` | Inspect every request (`true`) vs. only those that opt in via `secured { }` (`false`). |
| `classifier` | `TextClassifier?` | `null` → `XssClassifier(threshold)` | Swap the model or inject a fake in tests. Owns its own thresholding. |
| `mode` | `SecuraiMode` | `BLOCK` | `BLOCK` returns the `onDenied` response; `THROW` throws `SecuraiBlockedException`. |
| `onDenied` | `(DeniedContext) -> DeniedResponse` | `{ DeniedResponse() }` (403) | Builds the response for a blocked request. Receives the method, URL, and `InspectionResult`. Not called in `THROW` mode. |

Per-request DSL (`secured { }`): `fields: Set<Field>`, default `setOf(Field.ALL)`.
`Field` is one of `BODY`, `HEADER`, `PARAM`, `ALL`.

The engine is also usable directly, without Ktor:

```kotlin
val classifier = XssClassifier(threshold = 0.8f)
classifier.classify("<script>alert('xss')</script>").isThreat   // true

val inspector = RequestInspector(classifier)   // optional SecuraiPolicy for fail-closed / size limit
inspector.inspect(
    SecuraiRequest(body = payload),
    fields = setOf(Field.BODY),
).threat
```

`XssClassifier` is immutable and thread-safe: the embedded model decodes lazily on first use
and is shared process-wide, so constructing instances is cheap and `classify()` is callable
from any thread or dispatcher.

## Performance

Securai runs entirely on-device, so the cost that matters is the microseconds it adds to
each request and the one-time cost of loading the model. Both are measured with
[kotlinx-benchmark](https://github.com/Kotlin/kotlinx-benchmark) on the JVM target; the
suite lives in [`benchmarks/`](benchmarks).

| Operation | Time | What it covers |
|---|---:|---|
| `classify()` — XSS payload, 29 chars | **~2.0 µs** | tokenize + forward pass |
| `classify()` — benign comment, 54 chars | **~2.2 µs** | detection is not slower than allowing |
| `classify()` — input filling the 256-token window | **~7.4 µs** | worst case: cost is capped at `seqLen = 256` |
| `inspect()` one request (core, body field) | **~2.4 µs** | the CPU Securai adds per request, transport-free |
| Intercepted request, **blocked** end-to-end | **~14 µs** | full Ktor Send hook → synthetic `403`, no network |
| **Cold start** — first `classify()` in a fresh JVM | **~57 ms** | one-time model decode + parse + first inference |

Numbers are the median per operation; cold start is the median of 10 fresh JVMs (range
53–65 ms). Measured on an Apple M1 (8 GB) with Microsoft OpenJDK 21 — treat them as
indicative of a modest machine, not a spec.

**On the allow path**, the plugin adds a single `classify()` (~2 µs for a typical body)
plus body buffering and a `Dispatchers.Default` hop. In these runs that overhead sat
inside the measurement noise of the request's own ~35 µs client round-trip — i.e.
negligible next to real network I/O.

### Reproducing

```sh
./gradlew :benchmarks:mainBenchmark    # classify(), inspect(), and intercept benchmarks
./gradlew :benchmarks:coldInit         # cold start, averaged over fresh JVMs
```

Cold start is measured in separate processes on purpose: the embedded model decodes once
per JVM through a lazy holder that cannot be reset, so an honest sample needs a cold JVM
rather than a warmed benchmark iteration.

## The model

The classifier is a MediaPipe Model Maker `average_word_embedding` network
(Embedding → global average pool → dense → dense → softmax), re-exported to a compact
binary embedded in `securai-core`. Architecture, tokenizer, training recipe, metrics, and
data provenance are documented in the [model card](model/MODEL_CARD.md); the export
pipeline is in [`model-pipeline/`](model-pipeline).

> ⚠️ **The current weights are a development bootstrap.** The training dataset's license is
> "Unknown" on Kaggle, so the embedded model is not yet cleared for redistribution. Before
> any Maven Central release the model will be retrained on a clearly licensed corpus; see
> the [model card](model/MODEL_CARD.md) for details.

## Building

```sh
./gradlew build                     # everything the host can build
./gradlew jvmTest                   # JVM unit tests
./gradlew testAndroidHostTest       # Android host (JVM) unit tests
./gradlew iosSimulatorArm64Test     # iOS simulator tests (macOS + Xcode required)
./gradlew apiCheck                  # verify the public API surface is unchanged
./gradlew dokkaGenerate             # build the API docs site → build/dokka/html
```

API documentation is generated with [Dokka](https://kotlinlang.org/docs/dokka-introduction.html)
and published to GitHub Pages on each release.

## Sample app

[`sample/`](sample) is a Compose Multiplatform demo — one shared UI on desktop, iOS, and
Android — that sends a message through a Securai-guarded Ktor client and shows whether it
was allowed (sent) or blocked (an XSS payload caught on-device, nothing sent). Run the
desktop version with `./gradlew :sample:run`; see [sample/README.md](sample/README.md) for
Android and iOS.

## Contributing

Contributions are welcome — see [CONTRIBUTING.md](CONTRIBUTING.md) for how to build, test,
regenerate the model, and open a pull request, and please review the
[Code of Conduct](CODE_OF_CONDUCT.md). Notable changes are tracked in
[CHANGELOG.md](CHANGELOG.md).

## License

Apache License 2.0 — see [LICENSE](LICENSE).
