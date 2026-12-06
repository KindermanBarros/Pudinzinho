package com.kinderman.pudinzinho.ui.state

import android.content.res.Resources
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.data.network.HttpFailure

/** Formats structured HTTP limits without displaying server response content. */
fun Throwable.userMessage(resources: Resources): String? {
    if (this !is HttpFailure || status != 429) return message
    val description = resources.getString(
        if (reason == "QUOTA_EXCEEDED") R.string.api_quota_exceeded
        else R.string.api_rate_limited,
    )
    val seconds = retryAfter?.toLongOrNull()?.takeIf { it >= 0 }
    return description + " " + if (seconds != null) {
        resources.getString(R.string.api_retry_after, seconds)
    } else resources.getString(R.string.api_retry_after_unknown)
}
