package com.kinderman.pudinzinho.ui.memories

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import coil.compose.AsyncImage
import com.kinderman.pudinzinho.PudinzinhoApplication
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.MemoryCardEntry
import com.kinderman.pudinzinho.data.memories.MemoryCatalogRepository
import com.kinderman.pudinzinho.data.preferences.PreferencesStore
import java.util.Collections
import java.util.Locale

@Composable
fun MemoriesScreen(onPlayExcerpt: (MemoryCardEntry) -> Unit = {}) {
    val context = LocalContext.current
    val appContainer = (context.applicationContext as? PudinzinhoApplication)?.container
    val entries = remember {
        (appContainer?.memories ?: MemoryCatalogRepository(context)).loadBlocking()
    }
    val preferences = remember {
        appContainer?.preferences ?: PreferencesStore(context)
    }
    var order by rememberSaveable { mutableStateOf((1..60).shuffled().toIntArray()) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    val current = order[index]
    val entry = entries[current - 1]
    var favorite by rememberSaveable(current) {
        mutableStateOf(preferences.isMemoryFavorite(current))
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compactHeight = maxHeight < 500.dp
        val scroll = rememberScrollState()
        Column(
            Modifier
                .fillMaxSize()
                .then(if (compactHeight) Modifier.verticalScroll(scroll) else Modifier)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.memories_heading), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.memories_subtitle), style = MaterialTheme.typography.bodyMedium)
            Box(
                (if (compactHeight) Modifier.height(420.dp) else Modifier.weight(1f))
                    .widthIn(max = 640.dp)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                MemoryGlassCard(entry, onPlay = { onPlayExcerpt(entry) })
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                IconButton(onClick = {
                    favorite = !favorite
                    preferences.setMemoryFavorite(current, favorite)
                }) {
                    Icon(
                        if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        stringResource(if (favorite) R.string.memory_unfavorite else R.string.memory_favorite),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                Button(onClick = {
                    if (index < order.lastIndex) {
                        index++
                    } else {
                        val next = (1..60).shuffled().toMutableList()
                        if (next.first() == current) Collections.swap(next, 0, 1)
                        order = next.toIntArray()
                        index = 0
                    }
                }) {
                    Icon(Icons.Rounded.Shuffle, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.memory_another))
                }
            }
        }
    }
}

@Composable
private fun MemoryGlassCard(entry: MemoryCardEntry, onPlay: () -> Unit, modifier: Modifier = Modifier) {
    val accent = Color(entry.accentHex.toColorInt())
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val shape = RoundedCornerShape(28.dp)
    val description = stringResource(R.string.memory_description, entry.id)
    val ready = stringResource(R.string.memory_ready)
    val time = String.format(Locale.ROOT, "%d:%02d", entry.startMs / 60000, entry.startMs / 1000 % 60)
    Box(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (dark) Color.White.copy(alpha = 0.09f) else Color.White.copy(alpha = 0.62f))
            .background(
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = if (dark) 0.08f else 0.2f),
                        accent.copy(alpha = 0.06f),
                        Color.Transparent,
                    )
                )
            )
            .border(
                1.dp,
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.38f),
                        accent.copy(alpha = 0.2f),
                        Color.White.copy(alpha = 0.06f),
                    )
                ),
                shape,
            )
            .clickable(onClick = onPlay)
            .semantics {
                contentDescription = description
                stateDescription = ready
            },
    ) {
        val frost = if (Build.VERSION.SDK_INT >= 31) Modifier.blur(36.dp) else Modifier
        Box(
            Modifier.matchParentSize().then(frost).background(
                Brush.radialGradient(
                    listOf(
                        accent.copy(alpha = if (dark) 0.48f else 0.22f),
                        Color.Transparent,
                    )
                )
            )
        )
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AsyncImage(
                    "file:///android_asset/memories/art/${entry.id}.jpg",
                    null,
                    Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)),
                )
                Column(Modifier.weight(1f)) {
                    Text(entry.title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        entry.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                entry.excerpt,
                Modifier.weight(1f, fill = false).heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                style = MaterialTheme.typography.headlineSmall,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.PlayArrow, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.memory_play_excerpt, time), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
