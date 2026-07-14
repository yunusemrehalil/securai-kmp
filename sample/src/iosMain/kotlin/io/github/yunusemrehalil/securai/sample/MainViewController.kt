package io.github.yunusemrehalil.securai.sample

import androidx.compose.runtime.remember
import androidx.compose.ui.window.ComposeUIViewController
import io.ktor.client.engine.darwin.Darwin
import platform.UIKit.UIViewController

/**
 * Entry point the iOS app calls to obtain the shared Compose UI as a `UIViewController`.
 * Exposed through the `SampleApp` framework (see this module's `binaries.framework`).
 */
@Suppress("FunctionName", "unused")
fun MainViewController(): UIViewController =
    ComposeUIViewController {
        App(remember { securaiClient(Darwin) })
    }
