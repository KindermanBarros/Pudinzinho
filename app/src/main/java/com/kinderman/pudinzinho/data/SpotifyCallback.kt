package com.kinderman.pudinzinho.data

import android.net.Uri
import com.kinderman.pudinzinho.BuildConfig

fun isSpotifyCallback(uri: Uri): Boolean {
    val expected = Uri.parse(BuildConfig.SPOTIFY_REDIRECT_URI)
    return uri.scheme?.lowercase() == expected.scheme?.lowercase() &&
        uri.encodedAuthority == expected.encodedAuthority &&
        uri.encodedPath.orEmpty().trimEnd('/') == expected.encodedPath.orEmpty().trimEnd('/') &&
        uri.fragment.isNullOrEmpty()
}
