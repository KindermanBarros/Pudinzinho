package com.kinderman.pudinzinho.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GoogleAccountPolicyTest {
    @Test fun acceptsOnlyTheTwoVerifiedGoogleIdentities() {
        assertEquals(Couple.kinderman, GoogleAccountPolicy.partner("kindbarros@gmail.com", true, "google.com"))
        assertEquals(Couple.lyndsay, GoogleAccountPolicy.partner("lyndsaym49@gmail.com", true, "google.com"))
        assertNull(GoogleAccountPolicy.partner("kindbarros@gmail.com", false, "google.com"))
        assertNull(GoogleAccountPolicy.partner("kindbarros@gmail.com", true, "password"))
        assertNull(GoogleAccountPolicy.partner("someone@gmail.com", true, "google.com"))
        assertNull(GoogleAccountPolicy.partner("kindbarros+alias@gmail.com", true, "google.com"))
        assertNull(GoogleAccountPolicy.partner(null, true, "google.com"))
    }
}
