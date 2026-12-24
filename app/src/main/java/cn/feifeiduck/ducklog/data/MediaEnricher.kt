package cn.feifeiduck.ducklog.data

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Only visible rows queue lookups. A single worker coalesces requests without blocking sync. */
class MediaEnricher(context: Context, scope: CoroutineScope) {
    private val metadata = mutableStateMapOf<String, LocalizedMeta>()
    private val pending = mutableSetOf<String>()
    private val queue = Channel<MediaLookupKey>(64)

    init {
        scope.launch {
            for (first in queue) {
                delay(75)
                val batch = mutableListOf(first)
                while (batch.size < 24) batch += queue.tryReceive().getOrNull() ?: break
                val updates = attempt { TmdbLocalizer.fetchBatchKeys(context, batch) }.getOrNull()
                if (updates != null) metadata.putAll(updates)
                batch.forEach { pending.remove(TmdbLocalizer.cacheKey(it.type, it.tmdbId)) }
            }
        }
    }

    fun snapshot() = metadata.toMap()

    fun request(item: MediaItem) {
        if (!item.verified) return
        val key = TmdbLocalizer.cacheKey(item.type, item.id)
        if (key in metadata || !pending.add(key)) return
        val lookup = MediaLookupKey(item.type, item.id, item.imdb, item.title)
        if (queue.trySend(lookup).isFailure) pending.remove(key)
    }

    fun localized(item: MediaItem): MediaItem {
        if (!item.verified) return item
        val meta = metadata[TmdbLocalizer.cacheKey(item.type, item.id)] ?: return item
        return item.copy(title = meta.title ?: item.title,
            originalTitle = item.originalTitle ?: item.title.takeIf { meta.title != null && meta.title != it },
            overview = meta.overview ?: item.overview, poster = meta.poster ?: item.poster,
            backdrop = meta.backdrop ?: item.backdrop)
    }
}
