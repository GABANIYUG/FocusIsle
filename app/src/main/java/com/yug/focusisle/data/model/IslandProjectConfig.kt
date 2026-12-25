package com.yug.focusisle.data.model

import com.yug.focusisle.data.local.FocusSession
import com.yug.focusisle.data.local.IslandProject

data class ProjectDefinition(
    val id: String,
    val title: String,
    val goal: Int,
    val itemId: String?,
    val purpose: String,
    val outcome: String
)

object IslandProjectConfig {
    const val GROVE = "starter_grove"
    const val COVE = "butterfly_cove"
    const val READING = "reading_lights"
    const val FIRST_LIGHT = "first_light"
    const val LIGHTHOUSE = "lighthouse"
    const val TARGET = 60

    val projects = listOf(
        ProjectDefinition(GROVE, "Starter Grove", 30, null,
            "Grow a cluster of palms on the west shore.", "Your palms have taken root!"),
        ProjectDefinition(COVE, "Butterfly Cove", 45, "garden",
            "Bring butterflies to the garden.", "The first butterflies have arrived!"),
        ProjectDefinition(READING, "Reading Lights", 90, "library",
            "Light the library windows for evening readers.", "The library is open after dark!"),
        ProjectDefinition(FIRST_LIGHT, "First Light", TARGET, LIGHTHOUSE,
            "Guide the first ferry home.", "The first ferry has arrived!")
    )

    fun find(id: String) = projects.firstOrNull { it.id == id }

    // The free first project is implicit until the first credit or an explicit choice.
    // Never resume a previously paused project without a deliberate choice.
    fun current(rows: List<IslandProject>): IslandProject? =
        if (rows.isEmpty()) IslandProject(GROVE, selected = true)
        else rows.singleOrNull { it.selected && it.completedAt == null }

    fun advance(project: IslandProject, session: FocusSession): IslandProject {
        val goal = find(project.projectId)?.goal ?: return project
        if (!project.selected || project.completedAt != null || project.lastSessionId == session.sessionId) return project
        val added = minOf(goal - project.minutes, session.durationMinutes)
        if (added <= 0) return project
        val total = project.minutes + added
        return project.copy(
            minutes = total,
            lastSessionId = session.sessionId,
            lastCredit = added,
            completedAt = if (total == goal) session.completedAt else null,
            selected = total < goal
        )
    }
}
