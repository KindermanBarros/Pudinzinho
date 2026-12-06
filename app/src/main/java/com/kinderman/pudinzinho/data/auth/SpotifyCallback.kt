package com.kinderman.pudinzinho.data.auth

import android.net.Uri
import androidx.core.net.toUri
import com.kinderman.pudinzinho.BuildConfig

fun isSpotifyCallback(uri: Uri): Boolean {
    val expected = BuildConfig.SPOTIFY_REDIRECT_URI.toUri()
    return uri.scheme?.lowercase() == expected.scheme?.lowercase() &&
        uri.encodedAuthority == expected.encodedAuthority &&
        uri.encodedPath.orEmpty().trimEnd('/') == expected.encodedPath.orEmpty().trimEnd('/') &&
        uri.fragment.isNullOrEmpty()
}
