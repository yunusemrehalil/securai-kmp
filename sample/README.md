# Securai sample app

A small Compose Multiplatform demo: type a message, send it through a Ktor client with the
Securai plugin installed, and see whether it was **allowed** (sent, server status shown) or
**blocked** (an XSS payload detected on-device — nothing leaves the machine). One shared UI
runs on desktop, iOS, and Android.

The shared code installs Securai once and each platform only supplies its Ktor engine, so
there is no `expect`/`actual`. The demo uses `SecuraiMode.THROW`, so a block surfaces as a
`SecuraiBlockedException` rather than an HTTP status.

## Layout

| Path | Target | What it is |
|---|---|---|
| `src/commonMain` | all | the shared UI (`App.kt`) and Securai client + send logic (`SecuraiDemo.kt`) |
| `src/desktopMain` | desktop (JVM) | `main.kt` — runnable Compose window |
| `src/iosMain` | iOS | `MainViewController.kt` — the entry the iOS app calls; exported as the `SampleApp` framework |
| `androidApp/` | Android | thin `com.android.application` host (`MainActivity`) — AGP 9 disallows the Android application plugin inside a KMP module, so it lives here and depends on `:sample` |

> The sample requires `minSdk 23` (a Compose Multiplatform floor). The securai libraries
> themselves still support `minSdk 21`.

## Run it

**Desktop** (works out of the box):

```sh
./gradlew :sample:run
```

**Android** — build and install the debug APK on a device/emulator:

```sh
./gradlew :sample:androidApp:installDebug
```

**iOS** — the shared module exports a `SampleApp.framework`; build it with:

```sh
./gradlew :sample:linkDebugFrameworkIosSimulatorArm64
```

To run on a simulator/device, host it in an Xcode app (not committed — generate one with the
[Kotlin Multiplatform IDE plugin/wizard](https://kotlinlang.org/docs/multiplatform-create-first-app.html)):
embed the `SampleApp` framework and present the view controller returned by
`MainViewController()` from the sample's `iosMain`. That factory returns a
`ComposeUIViewController` hosting the same `App`.
