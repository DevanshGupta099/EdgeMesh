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
        val studioScrim = 0xFF050506.toInt()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(studioScrim),
            navigationBarStyle = SystemBarStyle.dark(studioScrim),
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
