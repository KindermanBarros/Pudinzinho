package com.kinderman.pudinzinho.core

data class Partner(val spotifyId: String, val name: String)

object Couple {
    val memberA = Partner("demoaccounta", "Pessoa A")
    val memberB = Partner("demoaccountb", "Pessoa B")
    val members = listOf(memberA, memberB)
    fun identify(spotifyId: String): Partner? = members.find { it.spotifyId == spotifyId }
    fun other(spotifyId: String): Partner? = identify(spotifyId)?.let { member ->
        members.first { it != member }
    }
}
