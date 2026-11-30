package com.kinderman.pudinzinho.data.tts

import androidx.annotation.StringRes
import com.kinderman.pudinzinho.R
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Locale
import kotlinx.coroutines.CancellationException
import okhttp3.OkHttpClient
import okhttp3.Request

enum class TtsEngineType { KOKORO, ORPHEUS }

data class TtsModelFile(
    val relativePath: String,
    val sizeBytes: Long,
    val sha256: String,
    val huggingFaceFallbackUrl: String,
) {
    fun candidateUrls(r2BaseUrl: String): List<String> {
        val cleanBase = r2BaseUrl.trim().trimEnd('/')
        return if (cleanBase.isNotEmpty()) {
            listOf("$cleanBase/$packagePrefix$relativePath", huggingFaceFallbackUrl)
        } else {
            listOf(huggingFaceFallbackUrl)
        }
    }

    internal var packagePrefix: String = ""
}

data class TtsModelPackage(
    val id: String,
    val engine: TtsEngineType,
    val title: String,
    val subtitle: String,
    val totalSizeBytes: Long,
    val files: List<TtsModelFile>,
    @param:StringRes val subtitleRes: Int? = null,
) {
    init {
        files.forEach { it.packagePrefix = "$id/" }
    }
}

object TtsModelCatalog {
    val packages: List<TtsModelPackage> = listOf(
        TtsModelPackage(
            id = "kokoro-q8",
            engine = TtsEngineType.KOKORO,
            title = "Kokoro-82M Q8_0",
            subtitle = "Padrão rápido e econômico (~142 MB)",
            totalSizeBytes = 142_367_904L,
            files = listOf(
                TtsModelFile(
                    relativePath = "kokoro-82m-q8_0.gguf",
                    sizeBytes = 141_322_336L,
                    sha256 = "3c8b60064b287a10abd35396a59c9981675c618db8bc91bd290db63f55eb492d",
                    huggingFaceFallbackUrl = "https://huggingface.co/cstr/kokoro-82m-GGUF/resolve/main/kokoro-82m-q8_0.gguf",
                ),
                TtsModelFile(
                    relativePath = "voices/ef_dora.gguf",
                    sizeBytes = 522_784L,
                    sha256 = "4bad214f409341e8261acc1e97b06b2f644ca958c67061216171f8c576bf3b54",
                    huggingFaceFallbackUrl = "https://huggingface.co/cstr/kokoro-voices-GGUF/resolve/main/kokoro-voice-ef_dora.gguf",
                ),
                TtsModelFile(
                    relativePath = "voices/af_heart.gguf",
                    sizeBytes = 522_784L,
                    sha256 = "14463a5a5204a16a382b2da87b4b0206fcda225b44b7c4627999eb527f49c018",
                    huggingFaceFallbackUrl = "https://huggingface.co/cstr/kokoro-voices-GGUF/resolve/main/kokoro-voice-af_heart.gguf",
                ),
            ),
        ),
        TtsModelPackage(
            id = "kokoro-f16",
            engine = TtsEngineType.KOKORO,
            title = "Kokoro-82M FP16 (54 vozes)",
            subtitle = "Todas as vozes PT-BR e EN embutidas (~192 MB)",
            totalSizeBytes = 192_332_736L,
            files = listOf(
                TtsModelFile(
                    relativePath = "Kokoro-82M-v1.0-F16.full.gguf",
                    sizeBytes = 192_332_736L,
                    sha256 = "4c91811301b555618e125801b5b44d295655258a4141bcd105cfc93712f61c8c",
                    huggingFaceFallbackUrl = "https://huggingface.co/romara-labs/Kokoro-82M-v1.0-GGUF/resolve/main/Kokoro-82M-v1.0-F16.full.gguf",
                ),
            ),
        ),
        TtsModelPackage(
            id = "orpheus-q2_k",
            engine = TtsEngineType.ORPHEUS,
            title = "Orpheus-3B Q2_K + SNAC",
            subtitle = "",
            subtitleRes = R.string.orpheus_q2_description,
            totalSizeBytes = 1_463_450_656L,
            files = listOf(
                TtsModelFile(
                    relativePath = "orpheus-3b-q2_k.gguf",
                    sizeBytes = 1_437_127_200L,
                    sha256 = "1f11731ace630829c5918d9f18a7db0d88eb10514d5dce4d1b169c53ca091aa0",
                    huggingFaceFallbackUrl = "https://huggingface.co/unsloth/orpheus-3b-0.1-ft-GGUF/resolve/e2b00302c46af8205f521f60016600aa25a068e6/orpheus-3b-0.1-ft-Q2_K.gguf",
                ),
                TtsModelFile(
                    relativePath = "snac-24khz.gguf",
                    sizeBytes = 26_323_456L,
                    sha256 = "b4b044631df62ececa86ab080516b3e619cd8f93caabd5f6758c7eae14981bd8",
                    huggingFaceFallbackUrl = "https://huggingface.co/cstr/snac-24khz-GGUF/resolve/main/snac-24khz.gguf",
                ),
            ),
        ),
        TtsModelPackage(
            id = "orpheus-q3_k_m",
            engine = TtsEngineType.ORPHEUS,
            title = "Orpheus-3B Q3_K_M + SNAC",
            subtitle = "Expressivo compacto + voz clonada (~1.79 GB)",
            totalSizeBytes = 1_786_674_208L,
            files = listOf(
                TtsModelFile(
                    relativePath = "orpheus-3b-q3_k_m.gguf",
                    sizeBytes = 1_760_350_752L,
                    sha256 = "c1aed51c603742e0c71a0442ca429f3b780e32b95ad55eaf011755c8e8ca0bd5",
                    huggingFaceFallbackUrl = "https://huggingface.co/unsloth/orpheus-3b-0.1-ft-GGUF/resolve/main/orpheus-3b-0.1-ft-Q3_K_M.gguf",
                ),
                TtsModelFile(
                    relativePath = "snac-24khz.gguf",
                    sizeBytes = 26_323_456L,
                    sha256 = "b4b044631df62ececa86ab080516b3e619cd8f93caabd5f6758c7eae14981bd8",
                    huggingFaceFallbackUrl = "https://huggingface.co/cstr/snac-24khz-GGUF/resolve/main/snac-24khz.gguf",
                ),
            ),
        ),
        TtsModelPackage(
            id = "orpheus-iq4_xs",
            engine = TtsEngineType.ORPHEUS,
            title = "Orpheus-3B IQ4_XS + SNAC",
            subtitle = "Alta fidelidade + voz clonada (~1.93 GB)",
            totalSizeBytes = 1_928_625_184L,
            files = listOf(
                TtsModelFile(
                    relativePath = "orpheus-3b-iq4_xs.gguf",
                    sizeBytes = 1_902_301_728L,
                    sha256 = "3dd5ed613707e4314b2d21cde977e9918370d5dc6960e202bb2b358667b80639",
                    huggingFaceFallbackUrl = "https://huggingface.co/unsloth/orpheus-3b-0.1-ft-GGUF/resolve/main/orpheus-3b-0.1-ft-IQ4_XS.gguf",
                ),
                TtsModelFile(
                    relativePath = "snac-24khz.gguf",
                    sizeBytes = 26_323_456L,
                    sha256 = "b4b044631df62ececa86ab080516b3e619cd8f93caabd5f6758c7eae14981bd8",
                    huggingFaceFallbackUrl = "https://huggingface.co/cstr/snac-24khz-GGUF/resolve/main/snac-24khz.gguf",
                ),
            ),
        ),
        TtsModelPackage(
            id = "orpheus-pt-iq4_xs",
            engine = TtsEngineType.ORPHEUS,
            title = "Orpheus-3B PT-BR IQ4_XS + SNAC",
            subtitle = "Português nativo + voz clonada (~1.94 GB)",
            totalSizeBytes = 1_940_414_304L,
            files = listOf(
                TtsModelFile(
                    relativePath = "orpheus-3b-pt-iq4_xs.gguf",
                    sizeBytes = 1_914_090_848L,
                    sha256 = "586e61aa6db693800354c9a9001f806c8a4c1cc5f49d5b5473b0f15e6e688a36",
                    huggingFaceFallbackUrl = "https://huggingface.co/mradermacher/Orpheus-3B-pt-GGUF/resolve/main/Orpheus-3B-pt.IQ4_XS.gguf",
                ),
                TtsModelFile(
                    relativePath = "snac-24khz.gguf",
                    sizeBytes = 26_323_456L,
                    sha256 = "b4b044631df62ececa86ab080516b3e619cd8f93caabd5f6758c7eae14981bd8",
                    huggingFaceFallbackUrl = "https://huggingface.co/cstr/snac-24khz-GGUF/resolve/main/snac-24khz.gguf",
                ),
            ),
        ),
    )
}

/**
 * Manages on-demand GGUF model downloads from Cloudflare R2 (primary) or Hugging Face (fallback)
 * into `filesDir/tts/<packageId>/` with HTTP Range resume, SHA-256 verification, and atomic promotion.
 */
class TtsModelManager(
    private val modelsDir: File,
    private val http: OkHttpClient,
    private val catalog: List<TtsModelPackage> = TtsModelCatalog.packages,
    var r2BaseUrl: String = "",
) {
    init {
        modelsDir.mkdirs()
    }

    fun listPackages(): List<TtsModelPackage> = catalog

    fun isInstalled(packageId: String): Boolean {
        val pkg = catalog.firstOrNull { it.id == packageId } ?: return false
        val dir = File(modelsDir, pkg.id)
        return pkg.files.all { file ->
            val target = File(dir, file.relativePath)
            target.isFile && target.length() == file.sizeBytes
        }
    }

    @Volatile
    private var activeDownloadCancelRequested = false

    data class DownloadUiState(
        val packageId: String? = null,
        val title: String = "",
        val progress: Float = 0f,
        val downloadedBytes: Long = 0L,
        val totalBytes: Long = 0L,
        val etaText: String? = null,
    )

    private val _downloadState = kotlinx.coroutines.flow.MutableStateFlow(DownloadUiState())
    val downloadState: kotlinx.coroutines.flow.StateFlow<DownloadUiState> = _downloadState

    fun updateDownloadState(state: DownloadUiState) {
        _downloadState.value = state
    }

    fun requestCancelActiveDownload() {
        activeDownloadCancelRequested = true
        _downloadState.value = DownloadUiState()
    }

    fun packageDir(packageId: String): File = File(modelsDir, packageId)

    fun installBlocking(
        packageId: String,
        isCancelled: () -> Boolean = { Thread.currentThread().isInterrupted },
        onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit,
    ): Result<File> = try {
        activeDownloadCancelRequested = false
        val combinedCancelled = { activeDownloadCancelRequested || isCancelled() }
        val pkg = requireNotNull(catalog.firstOrNull { it.id == packageId }) {
            "Pacote desconhecido: $packageId"
        }
        val stageDir = File(modelsDir, "${pkg.id}.part")
        val targetDir = File(modelsDir, pkg.id)
        stageDir.mkdirs()

        val existingBytes = pkg.files.sumOf { modelFile ->
            val complete = File(stageDir, modelFile.relativePath)
            val part = File(stageDir, "${modelFile.relativePath}.part")
            when {
                complete.isFile -> complete.length()
                part.isFile -> part.length()
                else -> 0L
            }
        }
        val neededBytes = (pkg.totalSizeBytes - existingBytes).coerceAtLeast(0L) + 64L * 1024L * 1024L
        if (modelsDir.usableSpace in 1L until neededBytes) {
            throw IllegalStateException("Espaço insuficiente no aparelho para baixar ${pkg.title}.")
        }
        if (existingBytes > 0L) {
            onProgress(existingBytes, pkg.totalSizeBytes)
        }

        var accumulated = 0L
        for (modelFile in pkg.files) {
            if (combinedCancelled()) throw CancellationException("Download cancelado.")
            val stagedComplete = File(stageDir, modelFile.relativePath)
            stagedComplete.parentFile?.mkdirs()
            if (stagedComplete.isFile && verifySha256(stagedComplete, modelFile.sha256)) {
                accumulated += stagedComplete.length()
                onProgress(accumulated, pkg.totalSizeBytes)
                continue
            }
            stagedComplete.delete()

            val partFile = File(stageDir, "${modelFile.relativePath}.part")
            partFile.parentFile?.mkdirs()
            val baseBeforeFile = accumulated
            downloadAndVerify(
                modelFile = modelFile,
                partFile = partFile,
                isCancelled = combinedCancelled,
                onTotalForFile = { fileBytes ->
                    accumulated = baseBeforeFile + fileBytes
                    onProgress(accumulated, pkg.totalSizeBytes)
                },
            )
            moveFile(partFile, stagedComplete)
            accumulated = baseBeforeFile + stagedComplete.length()
            onProgress(accumulated, pkg.totalSizeBytes)
        }

        if (targetDir.exists()) targetDir.deleteRecursively()
        try {
            Files.move(stageDir.toPath(), targetDir.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (_: Exception) {
            check(stageDir.renameTo(targetDir)) { "Falha ao salvar modelo ${pkg.id}" }
        }
        Result.success(targetDir)
    } catch (c: CancellationException) {
        throw c
    } catch (t: Throwable) {
        Result.failure(t)
    }

    fun deletePackage(packageId: String): Boolean {
        val dir = File(modelsDir, packageId)
        val stage = File(modelsDir, "$packageId.part")
        val deletedMain = dir.exists() && dir.deleteRecursively()
        val deletedStage = stage.exists() && stage.deleteRecursively()
        return deletedMain || deletedStage
    }

    private fun downloadAndVerify(
        modelFile: TtsModelFile,
        partFile: File,
        isCancelled: () -> Boolean,
        onTotalForFile: (Long) -> Unit,
    ) {
        var lastError: Throwable? = null
        for (url in modelFile.candidateUrls(r2BaseUrl)) {
            for (attemptIdx in 0..1) {
                val existingLen = if (partFile.isFile) partFile.length() else 0L
                val attempt = runCatching {
                    val reqBuilder = Request.Builder()
                        .url(url)
                        .header("User-Agent", "Pudinzinho/0.1.5")
                    if (existingLen > 0L) {
                        reqBuilder.header("Range", "bytes=$existingLen-")
                    }
                    http.newCall(reqBuilder.build()).execute().use { response ->
                        if (response.code == 416) {
                            partFile.delete()
                            throw RetryWithoutRangeException()
                        }
                        check(response.isSuccessful || response.code == 206) {
                            "HTTP ${response.code} ao baixar ${modelFile.relativePath}"
                        }
                        val body = requireNotNull(response.body) { "Resposta vazia" }
                        val append = response.code == 206 && existingLen > 0L
                        val digest = MessageDigest.getInstance("SHA-256")
                        var fileBytes = 0L
                        if (append) {
                            hashExistingFile(partFile, digest)
                            fileBytes = existingLen
                            onTotalForFile(fileBytes)
                        }
                        val buffer = ByteArray(64 * 1024)
                        body.byteStream().use { input ->
                            FileOutputStream(partFile, append).use { output ->
                                while (true) {
                                    if (isCancelled()) throw CancellationException("Download cancelado.")
                                    val read = input.read(buffer)
                                    if (read < 0) break
                                    output.write(buffer, 0, read)
                                    digest.update(buffer, 0, read)
                                    fileBytes += read
                                    onTotalForFile(fileBytes)
                                }
                            }
                        }
                        val actualSha = digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it) }
                        if (!actualSha.equals(modelFile.sha256, ignoreCase = true)) {
                            partFile.delete()
                            throw IllegalStateException(
                                "SHA-256 inválido para ${modelFile.relativePath}: esperado ${modelFile.sha256}, obtido $actualSha"
                            )
                        }
                    }
                }
                if (attempt.isSuccess) return
                val err = attempt.exceptionOrNull()
                if (err is CancellationException) throw err
                if (err is RetryWithoutRangeException && attemptIdx == 0) continue
                lastError = err
                break
            }
        }
        throw lastError ?: IllegalStateException("Falha ao baixar ${modelFile.relativePath}")
    }

    private fun verifySha256(file: File, expectedSha: String): Boolean {
        val digest = MessageDigest.getInstance("SHA-256")
        hashExistingFile(file, digest)
        val actual = digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it) }
        return actual.equals(expectedSha, ignoreCase = true)
    }

    private fun hashExistingFile(file: File, digest: MessageDigest) {
        val buffer = ByteArray(64 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
    }

    private fun moveFile(src: File, dst: File) {
        try {
            Files.move(src.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (_: Exception) {
            if (dst.exists()) dst.delete()
            check(src.renameTo(dst)) { "Falha ao mover ${src.name}" }
        }
    }

    private class RetryWithoutRangeException : Exception()
}
