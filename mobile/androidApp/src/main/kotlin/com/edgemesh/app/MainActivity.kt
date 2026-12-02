package com.edgemesh.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.edgemesh.app.core.platform.initEdgeMeshAndroid

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        initEdgeMeshAndroid(applicationContext)
        val obsidianScrim = 0xFF090B0F.toInt()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(obsidianScrim),
            navigationBarStyle = SystemBarStyle.dark(obsidianScrim),
        )
        super.onCreate(savedInstanceState)

        setContent {
            App()
        }
    }
}

@Preview
@Composable
fun AppAndroidPreview() {
    App()
}
