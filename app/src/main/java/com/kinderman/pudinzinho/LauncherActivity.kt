package com.kinderman.pudinzinho

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/** Transfers launcher identity to the stable app Activity before an icon alias can be disabled. */
class LauncherActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(Intent(this, MainActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }
}
