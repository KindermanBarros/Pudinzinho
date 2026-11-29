package com.kinderman.pudinzinho.data

import android.net.Uri
import com.kinderman.pudinzinho.BuildConfig

fun isSpotifyCallback(uri: Uri): Boolean {
    val expected = Uri.parse(BuildConfig.SPOTIFY_REDIRECT_URI)
    return uri.scheme == expected.scheme &&
        uri.encodedAuthority == expected.encodedAuthority &&
        uri.encodedPath.orEmpty() == expected.encodedPath.orEmpty() &&
        uri.fragment == null
}
