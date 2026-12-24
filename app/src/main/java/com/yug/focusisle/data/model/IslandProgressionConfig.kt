package com.yug.focusisle.data.model

data class IslandLevelMilestone(
    val level: Int,
    val requiredFocusMinutes: Int,
    val unlockTitle: String,
    val unlockDescription: String,
    val unlockEmoji: String
)

object IslandProgressionConfig {

    val milestones: List<IslandLevelMilestone> = listOf(
        IslandLevelMilestone(
            level = 1,
            requiredFocusMinutes = 0,
            unlockTitle = "Starter Isle",
            unlockDescription = "Grassy island floating on serene ocean waters.",
            unlockEmoji = "🏝️"
        ),
        IslandLevelMilestone(
            level = 2,
            requiredFocusMinutes = 60,
            unlockTitle = "Shoreline Flora",
            unlockDescription = "Blooming wild flowers line the island shores.",
            unlockEmoji = "🌸"
        ),
        IslandLevelMilestone(
            level = 3,
            requiredFocusMinutes = 180,
            unlockTitle = "Cobblestone Paths",
            unlockDescription = "Charming stone pathways connecting your island.",
            unlockEmoji = "🪨"
        ),
        IslandLevelMilestone(
            level = 4,
            requiredFocusMinutes = 360,
            unlockTitle = "Island Lagoon",
            unlockDescription = "A sparkling freshwater pond in the hills.",
            unlockEmoji = "🌊"
        ),
        IslandLevelMilestone(
            level = 5,
            requiredFocusMinutes = 600,
            unlockTitle = "Paradise Isle",
            unlockDescription = "Lush tropical scenery and golden sunbeams.",
            unlockEmoji = "✨"
        )
    )

    fun calculateLevel(totalFocusMinutes: Int): Int {
        val count = totalFocusMinutes.coerceAtLeast(0)
        return when {
            count >= 600 -> 5
            count >= 360 -> 4
            count >= 180 -> 3
            count >= 60 -> 2
            else -> 1
        }
    }

    fun getMilestone(level: Int): IslandLevelMilestone {
        val safeLevel = level.coerceIn(1, 5)
        return milestones.find { it.level == safeLevel } ?: milestones.first()
    }

    fun getNextMilestone(currentLevel: Int): IslandLevelMilestone? {
        if (currentLevel >= 5) return null
        return getMilestone(currentLevel + 1)
    }

    fun getProgressFraction(totalFocusMinutes: Int, currentLevel: Int): Float {
        if (currentLevel >= 5) return 1.0f
        val currentMilestone = getMilestone(currentLevel)
        val nextMilestone = getNextMilestone(currentLevel) ?: return 1.0f

        val minForCurrent = currentMilestone.requiredFocusMinutes
        val minForNext = nextMilestone.requiredFocusMinutes
        val minutesInCurrentLevel = totalFocusMinutes - minForCurrent
        val levelRange = minForNext - minForCurrent

        if (levelRange <= 0) return 1.0f
        return (minutesInCurrentLevel.toFloat() / levelRange.toFloat()).coerceIn(0.0f, 1.0f)
    }
}
