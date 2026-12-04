package com.kinderman.pudinzinho.ui.settings

import android.content.ClipData
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.kinderman.pudinzinho.data.spotify.SharedLikesStore
import com.kinderman.pudinzinho.ui.state.AppUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

@Composable
fun SharedLikesSettings(
    state: AppUiState,
    export: ((String) -> Unit) -> Unit,
    importSnapshot: (String) -> Unit,
    clear: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    var clearConfirm by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val payload = withContext(Dispatchers.IO) {
                        requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                            val output = ByteArrayOutputStream()
                            val buffer = ByteArray(8192)
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                require(output.size() + read <= SharedLikesStore.MAX_BYTES) { "Arquivo muito grande." }
                                output.write(buffer, 0, read)
                            }
                            output.toString(Charsets.UTF_8.name())
                        }
                    }
                    importSnapshot(payload)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Toast.makeText(context, e.message ?: "Não foi possível importar.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Nossas curtidas", style = MaterialTheme.typography.titleMedium)
        Text(
            "Compartilhe um arquivo com os IDs das músicas curtidas, sem senhas ou tokens. Importe apenas o arquivo recebido da outra pessoa. Atualize-o quando quiser renovar a comparação.",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedButton(
            onClick = { confirm = true },
            enabled = state.partner != null && !state.transferringLikes,
        ) { Text("Compartilhar minhas curtidas") }
        OutlinedButton(
            onClick = { picker.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
            enabled = state.partner != null && !state.transferringLikes,
        ) { Text("Importar curtidas da outra conta") }
        TextButton(
            onClick = { clearConfirm = true },
            enabled = !state.transferringLikes,
        ) { Text("Apagar curtidas compartilhadas deste aparelho") }
        if (state.transferringLikes) LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Compartilhar suas curtidas?") },
            text = { Text("O arquivo contém os IDs das músicas da sua biblioteca e identifica qual das duas contas o exportou. Envie apenas para a outra pessoa.") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    export { payload ->
                        scope.launch {
                            try {
                                val uri = withContext(Dispatchers.IO) {
                                    val dir = File(context.cacheDir, "shared_likes").apply { mkdirs() }
                                    dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000L }?.forEach { it.delete() }
                                    val file = File(dir, "pudinzinho-curtidas-${UUID.randomUUID()}.json")
                                    file.writeText(payload, Charsets.UTF_8)
                                    FileProvider.getUriForFile(context, "${context.packageName}.shares", file)
                                }
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/octet-stream"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    clipData = ClipData.newRawUri("Curtidas", uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(intent, "Enviar minhas curtidas"))
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Toast.makeText(context, e.message ?: "Não foi possível compartilhar.", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }) { Text("Continuar") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } },
        )
    }
    if (clearConfirm) {
        AlertDialog(
            onDismissRequest = { clearConfirm = false },
            title = { Text("Apagar snapshots de curtidas?") },
            text = { Text("Isso não remove músicas da sua biblioteca Spotify.") },
            confirmButton = {
                TextButton(onClick = {
                    clearConfirm = false
                    clear()
                    File(context.cacheDir, "shared_likes").deleteRecursively()
                }) { Text("Apagar") }
            },
            dismissButton = { TextButton(onClick = { clearConfirm = false }) { Text("Cancelar") } },
        )
    }
}
