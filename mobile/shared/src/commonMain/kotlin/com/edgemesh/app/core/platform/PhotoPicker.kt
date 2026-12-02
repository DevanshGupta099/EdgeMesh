package com.edgemesh.app.core.platform

import androidx.compose.runtime.Composable

@Composable
expect fun rememberPhotoPicker(onPhotoSelected: (ByteArray) -> Unit): () -> Unit
