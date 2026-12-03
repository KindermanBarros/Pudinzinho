package com.kinderman.pudinzinho.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.kinderman.pudinzinho.core.LyricsTimeline
import com.kinderman.pudinzinho.data.MusicTrack
import com.kinderman.pudinzinho.data.PlaybackState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

object LyricCardSharing {
    suspend fun share(context: Context, track: MusicTrack, cover: Bitmap?, excerpt: String) {
        val artwork = cover ?: track.imageUrl?.let { url ->
            val result = context.imageLoader.execute(ImageRequest.Builder(context).data(url).size(256)
                .allowHardware(false).build())
            (result as? SuccessResult)?.drawable?.toBitmap()
        }
        val uri = withContext(Dispatchers.IO) {
            val width = 1080
            val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE; textSize = 46f; typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            }
            fun layout(text: String, paint: TextPaint, w: Int) =
                StaticLayout.Builder.obtain(text, 0, text.length, paint, w)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(12f, 1f).build()
            val titlePaint = TextPaint(textPaint).apply { textSize = 48f; typeface = Typeface.DEFAULT_BOLD }
            val artistPaint = TextPaint(textPaint).apply { textSize = 35f; color = Color.rgb(230, 191, 211) }
            val title = layout(track.title.take(200), titlePaint, 670)
            val artist = layout(track.artist.take(200), artistPaint, 670)
            val lyrics = layout(excerpt, textPaint, 888)
            val headerHeight = maxOf(180, title.height + artist.height + 16)
            val height = 100 + headerHeight + 76 + lyrics.height + 160
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            canvas.drawColor(Color.rgb(32, 20, 35))
            paint.shader = RadialGradient(160f, 0f, 920f, intArrayOf(Color.rgb(117, 55, 90), Color.rgb(32, 20, 35)), null, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            paint.shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), intArrayOf(0x24ffffff, 0x0affffff), null, Shader.TileMode.CLAMP)
            val card = RectF(44f, 44f, width - 44f, height - 44f)
            canvas.drawRoundRect(card, 56f, 56f, paint)
            paint.shader = null; paint.style = Paint.Style.STROKE; paint.strokeWidth = 2f; paint.color = 0x66ffffff
            canvas.drawRoundRect(card, 56f, 56f, paint)
            paint.style = Paint.Style.FILL
            artwork?.let {
                val scale = minOf(180f / it.width, 180f / it.height)
                val w = it.width * scale; val h = it.height * scale
                paint.isFilterBitmap = true
                val safe = if (it.config == Bitmap.Config.HARDWARE) requireNotNull(it.copy(Bitmap.Config.ARGB_8888, false)) else it
                try { canvas.drawBitmap(safe, null, RectF(96f, 100f, 96f + w, 100f + h), paint) }
                finally { if (safe !== it) safe.recycle() }
            } ?: run {
                paint.color = Color.rgb(83, 43, 67)
                canvas.drawRoundRect(RectF(96f, 100f, 276f, 280f), 24f, 24f, paint)
                paint.color = Color.WHITE; paint.textSize = 80f
                canvas.drawText("♪", 150f, 220f, paint)
            }
            fun draw(l: StaticLayout, x: Float, y: Float) {
                canvas.save(); canvas.translate(x, y); l.draw(canvas); canvas.restore()
            }
            draw(title, 310f, 100f)
            draw(artist, 310f, 108f + title.height)
            draw(lyrics, 96f, 100f + headerHeight + 76f)
            val footer = TextPaint(artistPaint).apply { textSize = 28f }
            draw(layout("pudinzinho  ♡  •  Spotify", footer, 888), 96f, height - 116f)
            val directory = File(context.cacheDir, "shared_cards").apply { mkdirs() }
            directory.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000L }?.forEach { it.delete() }
            val file = File(directory, "${UUID.randomUUID()}.png")
            try {
                file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally { bitmap.recycle() }
            FileProvider.getUriForFile(context, "${context.packageName}.shares", file)
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, MusicSharing.link(track))
            clipData = ClipData.newRawUri("Letra", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Compartilhar imagem da letra"))
    }
}

@Composable
fun PlayerShareActions(state: AppUiState, playback: PlaybackState, positionMs: Long) {
    val track = playback.track ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sharing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val lines = if (state.lyricsTrackUri == track.uri) state.lyrics?.lines.orEmpty() else emptyList()
    val active = LyricsTimeline.activeLine(lines, positionMs, state.lyricOffsetMs)
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(onClick = { MusicSharing.shareTrack(context, track) }) {
            Icon(Icons.Rounded.Share, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Música")
        }
        TextButton(enabled = !sharing && active in lines.indices && lines.getOrNull(active)?.text?.isNotBlank() == true, onClick = {
            // Snapshot before asynchronous rendering; playback continues independently.
            val excerpt = lines.subList(active, minOf(active + 3, lines.size)).takeWhile { it.text.isNotBlank() }
                .joinToString("\n") { it.text }.take(500)
            val cover = playback.cover
            sharing = true
            scope.launch {
                try { LyricCardSharing.share(context, track, cover, excerpt) }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { error = e.message ?: "Não foi possível compartilhar a imagem." }
                finally { sharing = false }
            }
        }) { Text(if (sharing) "Preparando…" else "Imagem da letra") }
    }
    error?.let { MessageBanner(it, "Fechar") { error = null } }
}
