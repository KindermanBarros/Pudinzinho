package com.kinderman.pudinzinho.data.network

import com.kinderman.pudinzinho.BuildConfig
import com.google.gson.JsonParser
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resumeWithException

class HttpFailure(
    val status: Int,
    val retryAfter: String? = null,
    val reason: String? = null,
) : IOException(
    when (status) {
        401 -> "Sua sessão expirou. Conecte o Spotify novamente."
        403 -> "Esta conta não tem acesso a esse recurso."
        404 -> "Conteúdo não encontrado."
        429 -> "Muitas consultas. Aguarde um pouco e tente novamente."
        else -> "O serviço não respondeu como esperado ($status)."
    }
)

suspend fun Call.awaitText(maxBytes: Int? = null): String = suspendCancellableCoroutine { continuation ->
    require(maxBytes == null || maxBytes in 1..16_777_216)
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            val result = try {
                Result.success(response.use {
                    if (!it.isSuccessful) {
                        val reason = if (it.code == 429) runCatching {
                            JsonParser.parseString(it.peekBody(16_384).string()).asJsonObject
                                .getAsJsonObject("error")?.get("reason")?.asString
                                ?.takeIf { value -> value == "QUOTA_EXCEEDED" }
                        }.getOrNull() else null
                        throw HttpFailure(it.code, it.header("Retry-After"), reason)
                    }
                    val body = it.body
                    if (body == null) "" else if (maxBytes == null) body.string() else {
                        val source = body.source()
                        source.request(maxBytes.toLong() + 1)
                        if (source.buffer.size > maxBytes) throw IOException("Response exceeds size limit")
                        source.readUtf8()
                    }
                })
            } catch (error: Exception) {
                // Body reads can fail after onResponse; propagate instead of leaving the coroutine suspended.
                Result.failure(error)
            }
            if (continuation.isActive) continuation.resumeWith(result)
        }
    })
}

fun Request.Builder.identify(): Request.Builder = header(
    "User-Agent",
    "Pudinzinho/${BuildConfig.VERSION_NAME} (https://github.com/KindermanBarros/Pudinzinho)",
)
