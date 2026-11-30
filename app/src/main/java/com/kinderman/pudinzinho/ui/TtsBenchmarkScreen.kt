package com.kinderman.pudinzinho.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.data.tts.EdgeTtsBridge
import com.kinderman.pudinzinho.data.tts.TtsBenchmarkResult
import com.kinderman.pudinzinho.data.tts.TtsModelCatalog
import com.kinderman.pudinzinho.data.tts.TtsModelPackage

@Composable
fun TtsBenchmarkScreen(
    packages: List<TtsModelPackage>,
    installedIds: Set<String>,
    downloadingId: String?,
    downloadProgress: Float,
    downloadedBytes: Long = 0L,
    totalBytes: Long = 0L,
    downloadEta: String? = null,
    r2BaseUrl: String,
    useGpu: Boolean,
    benchmarking: Boolean,
    isGenerating: Boolean = false,
    synthesisProgress: Float = 0f,
    lastBenchmark: TtsBenchmarkResult?,
    ttsError: String?,
    onSaveR2Url: (String) -> Unit,
    onToggleGpu: (Boolean) -> Unit,
    onDownloadPackage: (String) -> Unit,
    onCancelDownload: () -> Unit = {},
    onCancelGeneration: () -> Unit = {},
    onDeletePackage: (String) -> Unit,
    onSpeakSample: (String, String, String) -> Unit,
    onRunBenchmark: (String, String, String) -> Unit,
) {
    val isLocked = benchmarking || isGenerating || downloadingId != null
    var r2Input by remember(r2BaseUrl) { mutableStateOf(r2BaseUrl) }
    var selectedLang by remember { mutableStateOf("pt-br") }
    var selectedOrpheusVoice by remember { mutableStateOf("kinderman") }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.tts_lab_title), style = MaterialTheme.typography.headlineLarge)
        Text(
            EdgeTtsBridge.systemInfo(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ttsError?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        OutlinedTextField(
            value = r2Input,
            onValueChange = { r2Input = it },
            label = { Text(stringResource(R.string.tts_r2_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onSaveR2Url(r2Input) }) { Text(stringResource(R.string.tts_save_r2)) }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.tts_vulkan_gpu), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(checked = useGpu, onCheckedChange = onToggleGpu, enabled = !isLocked)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = selectedLang == "pt-br", onClick = { selectedLang = "pt-br" }, enabled = !isLocked, label = { Text("PT-BR") })
            FilterChip(selected = selectedLang == "en-us", onClick = { selectedLang = "en-us" }, enabled = !isLocked, label = { Text("EN-US") })
            FilterChip(selected = selectedOrpheusVoice == "kinderman", onClick = { selectedOrpheusVoice = "kinderman" }, enabled = !isLocked, label = { Text("Clone Kinderman") })
            FilterChip(selected = selectedOrpheusVoice == "tara", onClick = { selectedOrpheusVoice = "tara" }, enabled = !isLocked, label = { Text("Tara") })
        }
        HorizontalDivider()
        Text(stringResource(R.string.tts_packages_heading), style = MaterialTheme.typography.titleLarge)
        packages.forEach { pkg ->
            val installed = pkg.id in installedIds
            val isDownloading = downloadingId == pkg.id
            val defaultVoice = if (pkg.id.startsWith("kokoro")) {
                if (selectedLang == "pt-br") "pf_dora" else "af_heart"
            } else {
                selectedOrpheusVoice
            }
            OutlinedCard(shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(pkg.title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        pkg.subtitleRes?.let { androidx.compose.ui.res.stringResource(it) } ?: pkg.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (isDownloading) {
                        LinearProgressIndicator(progress = { downloadProgress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                        val dlMb = (downloadedBytes / (1024L * 1024L)).toInt()
                        val totMb = ((if (totalBytes > 0L) totalBytes else pkg.totalSizeBytes) / (1024L * 1024L)).toInt().coerceAtLeast(1)
                        val pct = (downloadProgress.coerceIn(0f, 1f) * 100f).toInt()
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            val progressText = if (!downloadEta.isNullOrBlank()) {
                                stringResource(R.string.tts_download_progress_eta, dlMb, totMb, pct, downloadEta)
                            } else {
                                stringResource(R.string.tts_download_progress_mb, dlMb, totMb, pct)
                            }
                            Text(
                                progressText,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedButton(onClick = onCancelDownload) {
                                Text(stringResource(R.string.tts_cancel))
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!installed) {
                            Button(onClick = { onDownloadPackage(pkg.id) }, enabled = !isLocked) {
                                Text(stringResource(R.string.tts_download))
                            }
                        } else {
                            Button(onClick = { onSpeakSample(pkg.id, defaultVoice, selectedLang) }, enabled = !isLocked) {
                                Text(stringResource(R.string.tts_listen))
                            }
                            OutlinedButton(onClick = { onRunBenchmark(pkg.id, defaultVoice, selectedLang) }, enabled = !isLocked) {
                                Text(stringResource(R.string.tts_benchmark))
                            }
                            OutlinedButton(onClick = { onDeletePackage(pkg.id) }, enabled = !isLocked) {
                                Text(stringResource(R.string.tts_remove))
                            }
                        }
                    }
                }
            }
        }
        if (benchmarking || isGenerating) {
            val pct = (synthesisProgress.coerceIn(0f, 1f) * 100f).toInt()
            LinearProgressIndicator(progress = { synthesisProgress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.reader_synthesizing_pct, pct),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                if (isGenerating) {
                    OutlinedButton(onClick = onCancelGeneration) {
                        Text(stringResource(R.string.tts_cancel))
                    }
                }
            }
        }
        lastBenchmark?.let { res ->
            OutlinedCard(shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Último Benchmark · ${res.packageId}", style = MaterialTheme.typography.titleMedium)
                    Text("Load: ${res.loadMs} ms · Synth: ${res.synthMs} ms · Áudio: ${res.audioDurationMs} ms")
                    Text("RTF: ${"%.2f".format(res.rtf)}x · PSS Δ: ${"%.1f".format(res.pssDeltaMb)} MB")
                    Text("Térmico: ${res.thermalLevelBefore} → ${res.thermalLevelAfter} · Corrente: ${res.batteryCurrentUa / 1000} mA")
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Preview(showBackground = true)
@Composable
fun TtsBenchmarkScreenPreview() {
    PudinzinhoTheme {
        TtsBenchmarkScreen(
            packages = TtsModelCatalog.packages,
            installedIds = setOf("kokoro-q8"),
            downloadingId = null,
            downloadProgress = 0f,
            r2BaseUrl = "",
            useGpu = false,
            benchmarking = false,
            lastBenchmark = null,
            ttsError = null,
            onSaveR2Url = {},
            onToggleGpu = {},
            onDownloadPackage = {},
            onDeletePackage = {},
            onSpeakSample = { _, _, _ -> },
            onRunBenchmark = { _, _, _ -> },
        )
    }
}
