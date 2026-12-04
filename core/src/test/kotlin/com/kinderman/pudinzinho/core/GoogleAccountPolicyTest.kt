package com.kinderman.pudinzinho.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GoogleAccountPolicyTest {
    @Test fun acceptsOnlyTheTwoVerifiedGoogleIdentities() {
        assertEquals(Couple.memberA, GoogleAccountPolicy.partner("member-a@example.invalid", true, "google.com"))
        assertEquals(Couple.memberB, GoogleAccountPolicy.partner("member-b@example.invalid", true, "google.com"))
        assertNull(GoogleAccountPolicy.partner("member-a@example.invalid", false, "google.com"))
        assertNull(GoogleAccountPolicy.partner("member-a@example.invalid", true, "password"))
        assertNull(GoogleAccountPolicy.partner("denied3@example.invalid", true, "google.com"))
        assertNull(GoogleAccountPolicy.partner("denied1@example.invalid", true, "google.com"))
        assertNull(GoogleAccountPolicy.partner(null, true, "google.com"))
    }
}
