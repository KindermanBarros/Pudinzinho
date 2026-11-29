package com.kinderman.pudinzinho.data

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class HttpFailure(val status: Int, val retryAfter: String? = null) : IOException(
    when (status) {
        401 -> "Sua sessão expirou. Conecte o Spotify novamente."
        403 -> "Esta conta não tem acesso a esse recurso."
        404 -> "Conteúdo não encontrado."
        429 -> "Muitas consultas. Aguarde um pouco e tente novamente."
        else -> "O serviço não respondeu como esperado ($status)."
    }
)

suspend fun Call.awaitText(): String = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWithException(e)
        }
        override fun onResponse(call: Call, response: Response) {
            response.use {
                if (!continuation.isActive) return
                if (!it.isSuccessful) continuation.resumeWithException(HttpFailure(it.code, it.header("Retry-After")))
                else continuation.resume(it.body?.string().orEmpty())
            }
        }
    })
}

fun Request.Builder.identify(): Request.Builder = header(
    "User-Agent", "Pudinzinho/0.1.0 (https://github.com/KindermanBarros/Pudinzinho)"
)
