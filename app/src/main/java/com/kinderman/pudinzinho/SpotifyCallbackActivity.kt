package com.kinderman.pudinzinho

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.kinderman.pudinzinho.data.auth.isSpotifyCallback

/** Receives the browser redirect and returns it to the existing application task. */
class SpotifyCallbackActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent.data
        if (intent.action == Intent.ACTION_VIEW && uri != null && isSpotifyCallback(uri)) {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .setAction(MainActivity.ACTION_SPOTIFY_CALLBACK)
                    .setData(uri)
                    .addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                    )
            )
        }
        finish()
    }
}
