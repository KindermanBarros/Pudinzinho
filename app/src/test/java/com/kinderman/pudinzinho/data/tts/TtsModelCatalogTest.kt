package com.kinderman.pudinzinho.data.tts

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TtsModelCatalogTest {
    @Test fun resolvesR2PrimaryUrlAndHuggingFaceFallbackUrl() {
        val pkg = TtsModelCatalog.packages.first { it.id == "kokoro-q8" }
        val file = pkg.files.first()
        val r2Urls = file.candidateUrls("https://models.pudinzinho.example.com/tts")
        assertEquals(
            listOf(
                "https://models.pudinzinho.example.com/tts/kokoro-q8/${file.relativePath}",
                file.huggingFaceFallbackUrl,
            ),
            r2Urls,
        )
        assertEquals(listOf(file.huggingFaceFallbackUrl), file.candidateUrls(""))
    }

    @Test fun downloadsVerifiesSha256AtomicallyAndDeletesPackages() {
        val root = Files.createTempDirectory("tts-models-test").toFile()
        val server = MockWebServer()
        try {
            val payload = "mock-gguf-weights".toByteArray()
            val sha = MessageDigest.getInstance("SHA-256").digest(payload)
                .joinToString("") { "%02x".format(it) }
            server.enqueue(MockResponse().setBody(String(payload)))

            val spec = TtsModelPackage(
                id = "test-kokoro",
                engine = TtsEngineType.KOKORO,
                title = "Test Kokoro",
                subtitle = "Unit test package",
                totalSizeBytes = payload.size.toLong(),
                files = listOf(
                    TtsModelFile(
                        relativePath = "model.gguf",
                        sizeBytes = payload.size.toLong(),
                        sha256 = sha,
                        huggingFaceFallbackUrl = server.url("/hf/model.gguf").toString(),
                    )
                ),
            )
            val manager = TtsModelManager(
                modelsDir = root,
                http = OkHttpClient(),
                catalog = listOf(spec),
            )
            assertFalse(manager.isInstalled("test-kokoro"))
            val result = manager.installBlocking("test-kokoro") { _, _ -> }
            assertTrue(result.isSuccess)
            assertTrue(manager.isInstalled("test-kokoro"))
            assertTrue(File(root, "test-kokoro/model.gguf").isFile)
            assertTrue(root.listFiles().orEmpty().none { it.name.endsWith(".tmp") })

            assertTrue(manager.deletePackage("test-kokoro"))
            assertFalse(manager.isInstalled("test-kokoro"))
        } finally {
            server.shutdown()
            root.deleteRecursively()
        }
    }

    @Test fun rejectsCorruptSha256WithoutPromotingTempFile() {
        val root = Files.createTempDirectory("tts-corrupt-test").toFile()
        val server = MockWebServer()
        try {
            server.enqueue(MockResponse().setBody("corrupted-bytes"))
            val spec = TtsModelPackage(
                id = "bad-pkg",
                engine = TtsEngineType.ORPHEUS,
                title = "Bad Package",
                subtitle = "Corrupt hash",
                totalSizeBytes = 15L,
                files = listOf(
                    TtsModelFile(
                        relativePath = "bad.gguf",
                        sizeBytes = 15L,
                        sha256 = "0".repeat(64),
                        huggingFaceFallbackUrl = server.url("/bad.gguf").toString(),
                    )
                ),
            )
            val manager = TtsModelManager(root, OkHttpClient(), listOf(spec))
            val result = manager.installBlocking("bad-pkg") { _, _ -> }
            assertTrue(result.isFailure)
            assertFalse(manager.isInstalled("bad-pkg"))
            assertTrue(root.listFiles().orEmpty().none { it.name.endsWith(".tmp") })
        } finally {
            server.shutdown()
            root.deleteRecursively()
        }
    }

    @Test fun resumesPartialDownloadWithHttp206RangeHeader() {
        val root = Files.createTempDirectory("tts-resume-test").toFile()
        val server = MockWebServer()
        try {
            val fullPayload = "0123456789abcdef".toByteArray()
            val sha = MessageDigest.getInstance("SHA-256").digest(fullPayload)
                .joinToString("") { "%02x".format(it) }
            val stageDir = File(root, "resume-pkg.part").apply { mkdirs() }
            File(stageDir, "model.gguf.part").writeBytes("01234567".toByteArray())

            server.enqueue(MockResponse().setResponseCode(206).setBody("89abcdef"))
            val spec = TtsModelPackage(
                id = "resume-pkg",
                engine = TtsEngineType.ORPHEUS,
                title = "Resume Test",
                subtitle = "Range 206",
                totalSizeBytes = fullPayload.size.toLong(),
                files = listOf(
                    TtsModelFile(
                        relativePath = "model.gguf",
                        sizeBytes = fullPayload.size.toLong(),
                        sha256 = sha,
                        huggingFaceFallbackUrl = server.url("/model.gguf").toString(),
                    )
                ),
            )
            val manager = TtsModelManager(root, OkHttpClient(), listOf(spec))
            val result = manager.installBlocking("resume-pkg") { _, _ -> }
            assertTrue(result.isSuccess)
            assertTrue(manager.isInstalled("resume-pkg"))
            val req = server.takeRequest()
            assertEquals("bytes=8-", req.getHeader("Range"))
        } finally {
            server.shutdown()
            root.deleteRecursively()
        }
    }
}
