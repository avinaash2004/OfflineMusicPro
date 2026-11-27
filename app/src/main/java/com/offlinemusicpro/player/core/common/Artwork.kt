package com.offlinemusicpro.player.core.common

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import android.util.Size
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.offlinemusicpro.player.core.theme.AmoledColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Loads embedded/album artwork with ContentResolver.loadThumbnail (API 29+),
 * caches it in memory, and remembers files that have no artwork so scrolling
 * never retries them.
 */
object ArtworkLoader {
    private val cache = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }
    private val missing: MutableSet<String> = ConcurrentHashMap.newKeySet()

    fun key(contentUri: String, px: Int) = "$contentUri@$px"

    fun cached(key: String): Bitmap? = cache.get(key)

    suspend fun load(context: Context, contentUri: String, px: Int): Bitmap? =
        withContext(Dispatchers.IO) {
            val key = key(contentUri, px)
            cache.get(key)?.let { return@withContext it }
            if (key in missing) return@withContext null
            try {
                val bmp = context.contentResolver.loadThumbnail(Uri.parse(contentUri), Size(px, px), null)
                cache.put(key, bmp)
                bmp
            } catch (e: Exception) {
                // No artwork, file deleted, or unsupported container: show placeholder.
                missing += key
                null
            }
        }
}

@Composable
fun Artwork(
    contentUri: String,
    size: Dp,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
) {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val key = ArtworkLoader.key(contentUri, px)
    val bitmap by produceState<Bitmap?>(initialValue = ArtworkLoader.cached(key), key1 = key) {
        if (value == null) value = ArtworkLoader.load(context, contentUri, px)
    }
    val shape = RoundedCornerShape(cornerRadius)
    Box(modifier.size(size).clip(shape), contentAlignment = Alignment.Center) {
        Crossfade(targetState = bitmap, animationSpec = tween(180), label = "artwork") { bmp ->
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(size),
                )
            } else {
                Box(
                    Modifier
                        .size(size)
                        .background(Brush.linearGradient(listOf(AmoledColors.CardHigh, Color(0xFF2A1B3D)))),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = AmoledColors.AccentSecondary.copy(alpha = 0.8f),
                        modifier = Modifier.size(size * 0.45f),
                    )
                }
            }
        }
    }
}
