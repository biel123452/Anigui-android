package moe.twicestans.lumetelatv

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

private val posterClient = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
    .connectTimeout(8, TimeUnit.SECONDS).callTimeout(15, TimeUnit.SECONDS).build()
private val posterCache = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount
}

private fun loadPoster(url: String, fit: Boolean): Bitmap? {
    if (!safePoster(url)) return null
    val key = "$fit:$url"
    posterCache.get(key)?.let { return it }
    return runCatching {
        posterClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) return null
            val out = ByteArrayOutputStream()
            val input = response.body?.byteStream() ?: return null
            val buffer = ByteArray(8192)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                if (out.size() + n > 3 * 1024 * 1024) return null
                out.write(buffer, 0, n)
            }
            val bytes = out.toByteArray()
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth !in 1..10000 || bounds.outHeight !in 1..10000) return null
            var sample = 1
            val maxWidth = if (fit) 1920 else 512
            val maxHeight = if (fit) 1080 else 768
            while (bounds.outWidth / sample > maxWidth || bounds.outHeight / sample > maxHeight) sample *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                ?.also { posterCache.put(key, it) }
        }
    }.getOrNull()
}

@Composable
internal fun TvPoster(url: String, modifier: Modifier = Modifier, fit: Boolean = false, showPlaceholder: Boolean = true) {
    var bitmap by remember(url, fit) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(url, fit) { bitmap = withContext(Dispatchers.IO) { loadPoster(url, fit) } }
    Box(modifier.background(if (fit) androidx.compose.ui.graphics.Color.Black else MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
        val image = bitmap
        if (image != null) Image(image.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = if (fit) ContentScale.Fit else ContentScale.Crop)
        else if (showPlaceholder) Text("Sem capa", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
