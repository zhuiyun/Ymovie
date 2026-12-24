package cn.feifeiduck.ducklog.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.feifeiduck.ducklog.data.*
import cn.feifeiduck.ducklog.theme.AccentColors
import cn.feifeiduck.ducklog.theme.LocalAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Request

internal fun sampleSize(width: Int, height: Int, target: Int): Int {
    require(width > 0 && height > 0 && target > 0)
    var sample = 1
    val edge = maxOf(width, height)
    while (edge / sample > target) sample *= 2
    return sample
}

private object Posters {
    private const val MAX_DOWNLOAD = 8L * 1024 * 1024
    private val client = networkClient.newBuilder().followRedirects(true).build()
    private val locks = Array(64) { Mutex() }
    private val slots = Semaphore(4)
    private val budget = minOf(24L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 8).toInt()
    private val cache = object : LruCache<String, Bitmap>(budget) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    suspend fun load(url: String, target: Int): Bitmap? = withContext(Dispatchers.IO) {
        val key = "$target:$url"
        locks[key.hashCode().and(63)].withLock {
            cache.get(key) ?: slots.withPermit {
                val candidates = buildList {
                    add(url)
                    if (url.startsWith("https://image.tmdb.org/"))
                        add(url.replaceFirst("image.tmdb.org", "media.themoviedb.org"))
                    if (url.startsWith("https://media.themoviedb.org/"))
                        add(url.replaceFirst("media.themoviedb.org", "image.tmdb.org"))
                }
                candidates.firstNotNullOfOrNull { candidate ->
                    attempt { decode(candidate, target) }.getOrNull()
                }?.also { cache.put(key, it) }
            }
        }
    }

    private suspend fun decode(url: String, target: Int): Bitmap? {
        val req = Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 (Android) Ymovie").build()
        return client.newCall(req).read { response ->
            if (!response.isSuccessful || response.body.contentLength() > MAX_DOWNLOAD) return@read null
            val source = response.body.source()
            if (source.request(MAX_DOWNLOAD + 1)) return@read null
            val bytes = source.readByteArray()
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            if (options.outWidth <= 0 || options.outHeight <= 0) return@read null
            options.inSampleSize = sampleSize(options.outWidth, options.outHeight, target)
            options.inJustDecodeBounds = false
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        }
    }
}

@Composable
fun PosterImage(url: String?, modifier: Modifier = Modifier, corner: Dp = 14.dp, title: String? = null, landscape: Boolean = false) {
    val accent = LocalAccent.current
    var target by remember { mutableIntStateOf(0) }
    Box(
        modifier.onSizeChanged {
            target = when (maxOf(it.width, it.height)) {
                0 -> 0
                in 1..160 -> 160
                in 161..320 -> 320
                in 321..640 -> 640
                else -> 1280
            }
        }.clip(RoundedCornerShape(corner)),
        contentAlignment = Alignment.Center,
    ) {
        key(url, target) {
            val bitmap by produceState<Bitmap?>(null) {
                if (!url.isNullOrBlank() && target > 0) value = Posters.load(url, target)
            }
            val loaded = bitmap
            if (loaded != null) {
                // Portrait artwork often places the subject in the upper third below the title.
                val focus = if (landscape && loaded.height > loaded.width) BiasAlignment(0f, -0.52f) else Alignment.Center
                Image(loaded.asImageBitmap(), title, alignment = focus,
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Box(Modifier.fillMaxSize().posterArt(title.orEmpty(), accent), contentAlignment = Alignment.BottomStart) {
                    if (!landscape && !title.isNullOrBlank() && target >= 320) {
                        Text(title, modifier = Modifier.padding(11.dp), color = Color.White, fontSize = 14.sp,
                            lineHeight = 19.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** A lightweight original landscape for offline artwork. Its palette is purely decorative. */
private fun Modifier.posterArt(title: String, accent: AccentColors) = drawWithCache {
    val variant = title.fold(0) { sum, c -> (sum * 31 + c.code) and 0xffff }
    val colors = when ((variant xor (variant shr 6)) % 5) {
        0 -> listOf(Color(0xFF413656), Color(0xFFB47388), Color(0xFFFFC398))
        1 -> listOf(Color(0xFF143E49), Color(0xFF589790), Color(0xFFF3D8A0))
        2 -> listOf(Color(0xFF24354D), Color(0xFF577795), Color(0xFFF0BE98))
        3 -> listOf(Color(0xFF502F34), Color(0xFFC56A4F), Color(0xFFFFDB91))
        else -> listOf(Color(0xFF33283B), accent.deep, accent.a3)
    }
    val w = size.width
    val h = size.height
    val sky = Brush.verticalGradient(colors, endY = h * 0.76f)
    val center = Offset(w * (0.38f + variant % 39 / 100f), h * 0.39f)
    val r = size.minDimension * 0.16f
    val halo = Brush.radialGradient(listOf(Color(0x66FFE7BE), Color.Transparent), center, 2.9f * r)
    val hills = List(3) { i ->
        val horizon = h * (0.58f + i * 0.13f)
        val sign = if ((variant + i) % 2 == 0) 1f else -1f
        Path().apply {
            moveTo(0f, horizon + sign * h * 0.09f)
            cubicTo(w * 0.32f, horizon - sign * h * 0.33f, w * 0.63f, horizon + sign * h * 0.29f,
                w, horizon - sign * h * 0.08f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
    }
    onDrawBehind {
        drawRect(sky)
        drawCircle(halo, 2.9f * r, center)
        repeat(24) { i ->
            val x = ((variant + i * 47) % 101) / 101f
            val y = ((variant + i * i * 13) % 53) / 110f
            drawCircle(Color(0xA1FFFFFF), (0.4f + i % 3 * 0.2f).dp.toPx(), Offset(w * x, h * y))
        }
        drawCircle(Color(0xFFFFEED2), r, center)
        drawCircle(Color(0x5EFFF3D9), r * 1.23f, center, style = Stroke(0.6.dp.toPx()))
        hills.forEachIndexed { i, path ->
            drawPath(path, colors.first().copy(alpha = 0.56f + i * 0.21f))
        }
    }
}
