package com.meowo.api

import java.util.UUID

enum class PlayerGender { MALE, FEMALE, NONE }

/** The player's optional TAB badge. Called on the server thread for online players. */
interface PlayerGenderAPI {
    fun genderOf(player: UUID): PlayerGender
    fun setGender(player: UUID, gender: PlayerGender)
}
