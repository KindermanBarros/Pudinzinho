package com.kinderman.pudinzinho.core

/** Maps the two explicitly allowed, verified Google identities to their Spotify accounts. */
object GoogleAccountPolicy {
    fun partner(email: String?, verified: Boolean, provider: String): Partner? {
        if (!verified || provider != "google.com") return null
        return when (email) {
            "member-a@example.invalid" -> Couple.memberA
            "member-b@example.invalid" -> Couple.memberB
            else -> null
        }
    }
}
