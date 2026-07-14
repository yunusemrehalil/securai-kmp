package io.github.yunusemrehalil.securai.sample

import androidx.compose.runtime.remember
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import io.ktor.client.engine.okhttp.OkHttp

fun main() =
    application {
        Window(onCloseRequest = ::exitApplication, title = "Securai Demo") {
            App(remember { securaiClient(OkHttp) })
        }
    }
