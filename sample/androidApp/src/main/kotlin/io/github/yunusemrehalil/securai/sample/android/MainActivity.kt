package io.github.yunusemrehalil.securai.sample.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.remember
import io.github.yunusemrehalil.securai.sample.App
import io.github.yunusemrehalil.securai.sample.securaiClient
import io.ktor.client.engine.okhttp.OkHttp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            App(remember { securaiClient(OkHttp) })
        }
    }
}
