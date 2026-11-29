package com.kinderman.pudinzinho.core

data class Partner(val spotifyId: String, val name: String)

object Couple {
    val kinderman = Partner("31owpvi6woahif2uq4jcpu6q2r5m", "Kinderman")
    val lyndsay = Partner("lyndsay000", "Lyndsay")
    val members = listOf(kinderman, lyndsay)
    fun identify(spotifyId: String): Partner? = members.find { it.spotifyId == spotifyId }
    fun other(spotifyId: String): Partner? = identify(spotifyId)?.let { member ->
        members.first { it != member }
    }
}
