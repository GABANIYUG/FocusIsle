package com.yug.focusisle.data.model

data class IslandItemDefinition(
    val itemId: String,
    val name: String,
    val description: String,
    val cost: Int,
    val isUnique: Boolean,
    val category: String,
    val iconEmoji: String,
    val width: Int,
    val height: Int
)

object IslandItemCatalog {

    val items: List<IslandItemDefinition> = listOf(
        IslandItemDefinition(
            itemId = "tree",
            name = "Palm Tree",
            description = "A lush green palm tree to bring life to your island.",
            cost = 5,
            isUnique = false,
            category = "Nature",
            iconEmoji = "🌴",
            width = 1,
            height = 1
        ),
        IslandItemDefinition(
            itemId = "garden",
            name = "Flower Garden",
            description = "Colorful blooming flowers to decorate your shores.",
            cost = 15,
            isUnique = false,
            category = "Nature",
            iconEmoji = "🌸",
            width = 2,
            height = 2
        ),
        IslandItemDefinition(
            itemId = "cottage",
            name = "Cozy Cottage",
            description = "A warm little home for your island resting place.",
            cost = 30,
            isUnique = true,
            category = "Building",
            iconEmoji = "🏡",
            width = 2,
            height = 2
        ),
        IslandItemDefinition(
            itemId = "library",
            name = "Knowledge Library",
            description = "A quiet sanctuary dedicated to deep focus.",
            cost = 60,
            isUnique = true,
            category = "Building",
            iconEmoji = "📚",
            width = 2,
            height = 2
        ),
        IslandItemDefinition(
            itemId = "lighthouse",
            name = "Guide Lighthouse",
            description = "A majestic lighthouse illuminating the coast.",
            cost = 120,
            isUnique = true,
            category = "Landmark",
            iconEmoji = "🏮",
            width = 1,
            height = 1
        )
    )

    fun getItem(itemId: String): IslandItemDefinition? {
        return items.find { it.itemId == itemId }
    }
}
