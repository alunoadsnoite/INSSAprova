package com.inssaprova.app

internal const val XP_PER_LEVEL = 750

internal fun studyLevel(xp: Int): Int = 1 + xp / XP_PER_LEVEL

internal val studyRanks = listOf(
    0 to "Iniciante",
    3 * XP_PER_LEVEL to "Estudante",
    9 * XP_PER_LEVEL to "Dedicado",
    17 * XP_PER_LEVEL to "Especialista",
    27 * XP_PER_LEVEL to "Veterano",
    39 * XP_PER_LEVEL to "Mestre dos estudos",
    54 * XP_PER_LEVEL to "Mentor dos estudos",
    74 * XP_PER_LEVEL to "Lenda dos estudos"
)

internal fun studyRank(xp: Int): String = studyRanks.last { xp >= it.first }.second
