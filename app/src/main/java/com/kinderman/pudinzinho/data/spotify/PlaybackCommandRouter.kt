package com.kinderman.pudinzinho.data.spotify

import com.kinderman.pudinzinho.data.network.HttpFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Uses SDK availability rather than an API device snapshot; only missing-device failures are retried. */
class PlaybackCommandRouter(
    private val sdkConnected: () -> Boolean,
    private val connectSdk: suspend () -> Boolean,
) {
    private val mutex = Mutex()

    /** Keep a multi-command playback operation ordered with ordinary transport controls. */
    suspend fun <T> serialized(action: suspend () -> T): T = mutex.withLock { action() }

    suspend fun execute(
        canUseWeb: Boolean,
        sdk: () -> Unit,
        web: suspend () -> Unit,
        preferWeb: Boolean = false,
        fallback: (() -> Boolean)? = null,
    ): Boolean = serialized { executeUnlocked(canUseWeb, sdk, web, preferWeb, fallback) }

    private suspend fun executeUnlocked(
        canUseWeb: Boolean,
        sdk: () -> Unit,
        web: suspend () -> Unit,
        preferWeb: Boolean,
        fallback: (() -> Boolean)?,
    ): Boolean {
        suspend fun useSdk(connect: Boolean): Boolean {
            currentCoroutineContext().ensureActive()
            if (!sdkConnected() && (!connect || !connectSdk())) return false
            currentCoroutineContext().ensureActive()
            sdk()
            return true
        }
        if (preferWeb && canUseWeb) {
            try {
                currentCoroutineContext().ensureActive()
                web()
                return true
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (useSdk(connect = true)) return true
                throw error
            }
        }
        if (useSdk(connect = true)) return true
        if (!canUseWeb) return fallback?.invoke() == true
        try {
            currentCoroutineContext().ensureActive()
            web()
            return true
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            val missingDevice = generateSequence<Throwable>(error) { it.cause }
                .filterIsInstance<HttpFailure>().any { it.status == 404 }
            if (missingDevice && useSdk(connect = false)) return true
            if (fallback?.invoke() == true) return true
            throw error
        }
    }
}
