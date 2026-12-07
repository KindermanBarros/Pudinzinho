package com.kinderman.pudinzinho.ui.components

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.data.spotify.AlbumArtworkRepository
import com.kinderman.pudinzinho.data.spotify.MusicTrack

/** Screens without an application repository keep their known artwork and local placeholders. */
val LocalAlbumArtworkRepository = staticCompositionLocalOf<AlbumArtworkRepository?> { null }

/** Loads composed song artwork only while its owner is started; a track change clears stale pixels. */
@Composable
fun AlbumCover(
    track: MusicTrack,
    modifier: Modifier = Modifier,
    cover: Bitmap? = null,
    onSuccess: (Drawable) -> Unit = {},
    placeholder: @Composable () -> Unit = {
        Icon(Icons.Rounded.MusicNote, null, Modifier.size(30.dp))
    },
) {
    val repository = LocalAlbumArtworkRepository.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val resources = LocalContext.current.resources
    val success by rememberUpdatedState(onSuccess)
    key(track, cover, repository) {
        var imageFailed by remember { mutableStateOf(false) }
        val supplied = cover?.takeUnless { it.isRecycled }
        val resolved by produceState(supplied, track, supplied, repository, lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                value = repository?.load(track, supplied)?.takeUnless { it.isRecycled } ?: supplied
            }
        }
        val bitmap = resolved?.takeUnless { it.isRecycled }
        LaunchedEffect(bitmap) {
            if (bitmap != null) success(BitmapDrawable(resources, bitmap))
        }
        Box(modifier, contentAlignment = Alignment.Center) {
            val description = stringResource(R.string.library_insight_cover, track.album)
            when {
                bitmap != null -> Image(bitmap.asImageBitmap(), description,
                    Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                repository == null && track.imageUrl != null && !imageFailed -> AsyncImage(
                    track.imageUrl, description, Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    onSuccess = { success(it.result.drawable) },
                    onError = { imageFailed = true },
                )
                else -> placeholder()
            }
        }
    }
}
