package com.kinderman.pudinzinho.ui.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import com.kinderman.pudinzinho.PudinzinhoApplication
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.LyricsTimeline
import com.kinderman.pudinzinho.core.LyricsCredit
import com.kinderman.pudinzinho.data.spotify.AlbumArtworkRepository
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import com.kinderman.pudinzinho.data.spotify.PlaybackState
import com.kinderman.pudinzinho.ui.state.AppUiState
import com.kinderman.pudinzinho.ui.theme.artworkFrostSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

object LyricCardSharing {
    suspend fun export(
        context: Context,
        track: MusicTrack,
        cover: Bitmap?,
        excerpt: String,
        artworkRepository: AlbumArtworkRepository =
            (context.applicationContext as PudinzinhoApplication).container.artwork,
        credit: LyricsCredit? = null,
    ): Uri {
        val artwork = artworkRepository.load(track, cover)
        return withContext(Dispatchers.IO) {
            val width = 1080
            val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 46f
                typeface = ResourcesCompat.getFont(context, R.font.pixelify_regular)
            }
            fun layout(text: String, paint: TextPaint, w: Int) =
                StaticLayout.Builder.obtain(text, 0, text.length, paint, w)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(12f, 1f)
                    .build()

            val titlePaint = TextPaint(textPaint).apply {
                textSize = 48f
                typeface = ResourcesCompat.getFont(context, R.font.pixelify_bold)
            }
            val artistPaint = TextPaint(textPaint).apply { textSize = 35f; color = Color.rgb(230, 191, 211) }
            val title = layout(track.title.take(200), titlePaint, 670)
            val artist = layout(track.artist.take(200), artistPaint, 670)
            val lyrics = layout(excerpt, textPaint, 888)
            val creditPaint = TextPaint(artistPaint).apply { textSize = 22f }
            val creditBlock = credit?.let {
                layout(context.getString(R.string.lyrics_credit_export, it.providerName,
                    it.contributorName, it.providerUrl, it.contributorUrl), creditPaint, 888)
            }
            val headerHeight = maxOf(180, title.height + artist.height + 16)
            val height = 100 + headerHeight + 76 + lyrics.height + 160 +
                (creditBlock?.let { it.height + 28 } ?: 0)
            val bitmap = createBitmap(width, height)
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val frost = artworkFrostSnapshot(artwork, width, height)
            try { canvas.drawBitmap(frost, 0f, 0f, paint) }
            finally { frost.recycle() }
            paint.shader = LinearGradient(
                0f,
                0f,
                width.toFloat(),
                height.toFloat(),
                intArrayOf(0x24ffffff, 0x0affffff),
                null,
                Shader.TileMode.CLAMP,
            )
            val card = RectF(44f, 44f, width - 44f, height - 44f)
            canvas.drawRoundRect(card, 56f, 56f, paint)
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2f
            paint.color = 0x66ffffff
            canvas.drawRoundRect(card, 56f, 56f, paint)
            paint.style = Paint.Style.FILL
            paint.alpha = 255
            artwork?.let {
                val scale = minOf(180f / it.width, 180f / it.height)
                val w = it.width * scale
                val h = it.height * scale
                paint.isFilterBitmap = true
                val safe = if (it.config == Bitmap.Config.HARDWARE) {
                    requireNotNull(it.copy(Bitmap.Config.ARGB_8888, false))
                } else {
                    it
                }
                try {
                    canvas.drawBitmap(safe, null, RectF(96f, 100f, 96f + w, 100f + h), paint)
                } finally {
                    if (safe !== it) safe.recycle()
                }
            } ?: run {
                paint.color = Color.rgb(83, 43, 67)
                canvas.drawRoundRect(RectF(96f, 100f, 276f, 280f), 24f, 24f, paint)
                paint.color = Color.WHITE
                paint.textSize = 80f
                canvas.drawText("♪", 150f, 220f, paint)
            }
            fun draw(l: StaticLayout, x: Float, y: Float) {
                canvas.withTranslation(x, y) { l.draw(this) }
            }
            draw(title, 310f, 100f)
            draw(artist, 310f, 108f + title.height)
            draw(lyrics, 96f, 100f + headerHeight + 76f)
            creditBlock?.let { draw(it, 96f, 100f + headerHeight + 76f + lyrics.height + 28f) }
            val footer = TextPaint(artistPaint).apply { textSize = 28f }
            draw(layout("pudinzinho  ♡  •  Spotify", footer, 888), 96f, height - 116f)
            val directory = File(context.cacheDir, "shared_cards").apply { mkdirs() }
            directory.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000L }?.forEach { it.delete() }
            val file = File(directory, "${UUID.randomUUID()}.png")
            try {
                file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally {
                bitmap.recycle()
            }
            FileProvider.getUriForFile(context, "${context.packageName}.shares", file)
        }
    }

    internal fun imageIntent(track: MusicTrack, uri: Uri, credit: LyricsCredit? = null) = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, MusicSharing.link(track) + (credit?.let {
            "\n${it.providerName}: ${it.providerUrl}\n${it.contributorName}: ${it.contributorUrl}"
        } ?: ""))
        clipData = ClipData.newRawUri("Letra", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    suspend fun share(context: Context, track: MusicTrack, cover: Bitmap?, excerpt: String, credit: LyricsCredit? = null) {
        val uri = export(context, track, cover, excerpt, credit = credit)
        context.startActivity(
            Intent.createChooser(imageIntent(track, uri, credit), context.getString(R.string.share_song_image))
        )
    }
}

@Composable
fun PlayerShareActions(
    state: AppUiState,
    playback: PlaybackState,
    positionMs: Long,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val track = playback.track ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sharing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val lines = if (state.lyricsTrackUri == track.uri) state.lyrics?.lines.orEmpty() else emptyList()
    val active = LyricsTimeline.activeLine(lines, positionMs, state.lyricOffsetMs)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        val description = stringResource(if (sharing) R.string.share_preparing else R.string.share_song_image)
        IconButton(
            modifier = Modifier.size(if (compact) 40.dp else 48.dp),
            enabled = !sharing,
            onClick = {
                // Snapshot before asynchronous rendering; playback continues independently.
                val excerpt = if (active in lines.indices) {
                    lines.subList(active, minOf(active + 4, lines.size))
                        .takeWhile { it.text.isNotBlank() }
                        .joinToString("\n") { it.text }
                        .take(500)
                } else {
                    ""
                }
                val cover = playback.cover
                val credit = state.lyrics?.takeIf { state.lyricsTrackUri == track.uri }?.credit
                sharing = true
                scope.launch {
                    try {
                        LyricCardSharing.share(context, track, cover, excerpt, credit)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        error = e.message ?: "Não foi possível compartilhar a imagem."
                    } finally {
                        sharing = false
                    }
                }
            },
        ) {
            if (sharing) {
                CircularProgressIndicator(
                    Modifier.size(20.dp).semantics { contentDescription = description },
                    strokeWidth = 2.dp,
                )
            } else {
                Icon(Icons.Rounded.Share, description, Modifier.size(if (compact) 18.dp else 24.dp))
            }
        }
    }
    error?.let { message ->
        AlertDialog(
            onDismissRequest = { error = null },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { error = null }) { Text(stringResource(R.string.dismiss)) }
            },
        )
    }
}
