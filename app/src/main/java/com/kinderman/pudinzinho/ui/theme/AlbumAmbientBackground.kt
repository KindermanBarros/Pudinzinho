package com.kinderman.pudinzinho.ui.theme

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.scale
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import com.kinderman.pudinzinho.PudinzinhoApplication
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.AlbumPalette
import com.kinderman.pudinzinho.data.spotify.AlbumArtworkRepository
import com.kinderman.pudinzinho.data.spotify.PlaybackState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val albumPaletteCache = LruCache<String, AlbumPalette>(128)
private val albumPaletteSaver = Saver<AlbumPalette?, IntArray>(
    save = { it?.let { palette -> intArrayOf(palette.top, palette.bottom, palette.glow, palette.accent) } },
    restore = { AlbumPalette(it[0], it[1], it[2], it[3]) },
)

internal data class AlbumVisuals(
    val artwork: Bitmap?,
    val palette: AlbumPalette,
    val hasResolvedPalette: Boolean = artwork != null,
)

private data class ResolvedAlbumArtwork(val uri: String, val source: String?, val bitmap: Bitmap)

@Composable
internal fun rememberAlbumVisuals(
    playback: PlaybackState,
    dark: Boolean,
    artworkRepository: AlbumArtworkRepository? =
        (LocalContext.current.applicationContext as? PudinzinhoApplication)?.container?.artwork,
): AlbumVisuals {
    val track = playback.track
    val fallback = remember(dark) { AlbumPalette.fromPixels(intArrayOf(), dark) }
    val neutralLoading = fallback
    val cacheKey = track?.let { "${it.imageUrl?.takeIf(String::isNotBlank) ?: it.uri}:$dark" }
    val cached = remember(cacheKey) { cacheKey?.let { albumPaletteCache.get(it) } }
    var palette by remember(dark) { mutableStateOf(cached ?: if (track == null) fallback else neutralLoading) }
    var paletteReady by remember(dark) { mutableStateOf(playback.cover?.isRecycled == false) }
    var resolvedArtwork by remember { mutableStateOf<ResolvedAlbumArtwork?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(track?.uri, track?.imageUrl, playback.cover, dark, artworkRepository, lifecycle) {
        if (track == null) {
            resolvedArtwork = null
            palette = fallback
            paletteReady = false
        } else {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                try {
                    val bitmap = (artworkRepository?.load(track, playback.cover) ?: playback.cover)
                        ?.takeUnless { it.isRecycled }
                    if (bitmap != null) {
                        val nextPalette = cacheKey?.let { albumPaletteCache.get(it) }
                            ?: bitmapAlbumPalette(bitmap, dark).also { p ->
                                cacheKey?.let { albumPaletteCache.put(it, p) }
                            }
                        resolvedArtwork = ResolvedAlbumArtwork(track.uri, track.imageUrl, bitmap)
                        palette = nextPalette
                        paletteReady = true
                        LauncherIconSwitcher.update(nextPalette)
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    // Retain the palette while artwork for this recording is unavailable.
                }
            }
        }
    }
    val artwork = if (track == null) null else playback.cover?.takeUnless { it.isRecycled }
        ?: resolvedArtwork?.takeIf { it.uri == track.uri && it.source == track.imageUrl }
            ?.bitmap?.takeUnless { it.isRecycled }
    return AlbumVisuals(artwork, palette, paletteReady && track != null)
}

internal suspend fun bitmapAlbumPalette(bitmap: Bitmap, dark: Boolean): AlbumPalette =
    withContext(Dispatchers.Default) {
        val software = if (bitmap.config == Bitmap.Config.HARDWARE) {
            requireNotNull(bitmap.copy(Bitmap.Config.ARGB_8888, false))
        } else {
            bitmap
        }
        val sample = software.scale(64, 64)
        try {
            val pixels = IntArray(64 * 64)
            sample.getPixels(pixels, 0, 64, 0, 0, 64, 64)
            AlbumPalette.fromPixels(pixels, dark)
        } finally {
            if (sample !== software) sample.recycle()
            if (software !== bitmap) software.recycle()
        }
    }

/** Palette-only ambient light; reads animated colors in the Draw phase to skip Composition. */
@Composable
internal fun AlbumAmbientBackground(palette: AlbumPalette, modifier: Modifier = Modifier) {
    val top = animateColorAsState(Color(palette.top), tween(1000), label = "album-top")
    val bottom = animateColorAsState(Color(palette.bottom), tween(1000), label = "album-bottom")
    val glow = animateColorAsState(Color(palette.glow), tween(1000), label = "album-glow")
    Spacer(
        modifier
            .fillMaxSize()
            .testTag("album-background")
            .drawBehind {
                drawRect(Brush.verticalGradient(listOf(top.value, bottom.value)))
                drawRect(
                    Brush.radialGradient(
                        listOf(glow.value.copy(alpha = .18f), Color.Transparent),
                        center = Offset(size.width * .85f, size.height * .15f),
                        radius = size.maxDimension * .8f,
                    )
                )
                drawRect(
                    Brush.radialGradient(
                        listOf(glow.value.copy(alpha = .30f), Color.Transparent),
                        center = Offset(size.width * .1f, size.height * .85f),
                        radius = size.maxDimension * .65f,
                    )
                )
            }
    )
}

@Composable
internal fun AlbumArtwork(
    playback: PlaybackState,
    modifier: Modifier = Modifier,
    size: Dp? = 42.dp,
    cornerRadius: Dp = 10.dp,
) {
    val description = stringResource(R.string.album_art, playback.track?.album.orEmpty())
    val artModifier = modifier
        .let { if (size != null) it.size(size) else it }
        .clip(RoundedCornerShape(cornerRadius))
    val cover = playback.cover?.takeUnless { it.isRecycled }
    if (cover != null) {
        Image(
            bitmap = cover.asImageBitmap(),
            contentDescription = description,
            modifier = artModifier,
            contentScale = ContentScale.Crop,
        )
    } else {
        AsyncImage(
            model = playback.track?.imageUrl,
            contentDescription = description,
            modifier = artModifier,
            placeholder = painterResource(R.drawable.floating_pudding),
            error = painterResource(R.drawable.floating_pudding),
            contentScale = ContentScale.Crop,
        )
    }
}
