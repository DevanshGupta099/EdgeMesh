package com.edgemesh.app.core.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

@Composable
actual fun rememberPhotoPicker(onPhotoSelected: (ByteArray) -> Unit): () -> Unit =
    remember { {} }
