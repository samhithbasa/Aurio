package com.samhith.aurio.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.lang.ref.SoftReference
import java.util.concurrent.ConcurrentHashMap

private val loaded = ConcurrentHashMap<String, SoftReference<ImageBitmap>>()

private fun decode(context: Context, name: String): ImageBitmap? = runCatching {
    context.assets.open(name).use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
}.getOrNull()?.also { loaded[name] = SoftReference(it) }

/** One of the app's own pictures. It is opened off the main thread, so a screen never freezes, and kept for the next screen. */
@Composable
fun rememberAssetImage(name: String): ImageBitmap? {
    val context = LocalContext.current.applicationContext
    val image by produceState(loaded[name]?.get(), name) {
        if (value == null) value = withContext(Dispatchers.IO) { decode(context, name) }
    }
    return image
}
