package com.yug.focusisle

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yug.focusisle.data.local.IslandProject
import com.yug.focusisle.data.model.IslandItemCatalog
import com.yug.focusisle.data.model.IslandProjectConfig
import com.yug.focusisle.data.model.IslandProjectConfig.TARGET
import com.yug.focusisle.ui.screens.HarbourPrint
import com.yug.focusisle.data.model.ProjectDefinition
import com.yug.focusisle.ui.screens.illustrationFor
import com.yug.focusisle.ui.screens.ProjectPrint
import com.yug.focusisle.ui.screens.IslandThumb
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val Ocean = Color(0xFF163F49)
private val Foam = Color(0xFFE0F1ED)

internal val IslandProject?.power: Float
    get() = ((this?.minutes ?: 0) / TARGET.toFloat()).coerceIn(0f, 1f)

internal fun List<IslandProject>.earnedProjects(): Set<String> =
    filter { it.completedAt != null }.map { it.projectId }.toSet()

private data class Letter(val number: String, val label: String, val title: String, val note: String, val from: String)

private val letters = mapOf(
    IslandProjectConfig.FIRST_LIGHT to Letter("01", "ferry", "The first ferry",
        "We saw your light just as the last strip of sun slipped below the water. We followed it all the way home.",
        "From the ferry crew"),
    IslandProjectConfig.GROVE to Letter("02", "grove", "A little shade",
        "I left my sandals under the smallest palm this morning. By noon there was enough shade for a picnic.",
        "From the west shore"),
    IslandProjectConfig.COVE to Letter("03", "butterfly", "A garden with wings",
        "One landed on my watering can. When I tipped it toward the roses, the whole garden took flight.",
        "From the gardener"),
    IslandProjectConfig.READING to Letter("04", "library", "One more chapter",
        "We lit the windows at dusk. A little reader came back with a pillow and a book almost as big as she was.",
        "From the night librarian")
)

@Composable
internal fun ProjectBoard(
    rows: List<IslandProject>,
    owned: Set<String>,
    sessionOpen: Boolean,
    sunlight: Int,
    choose: (String) -> Unit,
    shop: () -> Unit
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val active = IslandProjectConfig.current(rows)
    val spec = active?.let { IslandProjectConfig.find(it.projectId) }
    val all = IslandProjectConfig.projects
    val completed = rows.count { it.completedAt != null }
    val latest = rows.filter { it.completedAt != null }.maxByOrNull { it.completedAt!! }
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = Foam, contentColor = Ocean) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("ISLAND PROJECTS   ·   $completed / ${all.size} postcards", fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold)
            if (active != null && spec != null) {
                ProjectHeading(spec, active.minutes)
                LinearProgressIndicator(progress = { active.minutes / spec.goal.toFloat() },
                    modifier = Modifier.fillMaxWidth().height(7.dp),
                    color = Color(0xFF22665F), trackColor = Color(0xFFC2DCD7))
                Text(if (rows.isEmpty()) "Your next session counts automatically. ${spec.purpose}"
                    else spec.purpose)
            } else if (latest != null) {
                Text(if (completed == all.size) "Your postcard collection is complete"
                    else "${IslandProjectConfig.find(latest.projectId)?.title} complete",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                PostcardButton(checkNotNull(latest.completedAt), id = latest.projectId)
            }
            OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(if (completed == all.size) "View postcards" else "Choose project · Postcards", color = Ocean)
            }
        }
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            containerColor = Color(0xFFFFF9ED),
            title = { Text("Island projects", color = Ocean) },
            text = {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(if (sessionOpen) "Finish or reset the current timer before switching projects."
                        else "One project at a time. Switch between sessions and keep your progress. Items in inventory count.",
                        color = Ocean)
                    for (def in all) {
                        key(def.id) {
                            val row = if (def.id == active?.projectId) active else rows.find { it.projectId == def.id }
                            ProjectEntry(def, row, owned, sessionOpen, sunlight,
                                onStart = {
                                    open = false
                                    choose(def.id)
                                },
                                onShop = {
                                    open = false
                                    shop()
                                })
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Done") } }
        )
    }
}

@Composable
private fun ProjectHeading(spec: ProjectDefinition, minutes: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        IslandThumb(illustrationFor(spec.itemId ?: "tree"))
        Column(Modifier.weight(1f)) {
            Text(spec.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("$minutes / ${spec.goal} min", fontSize = 14.sp)
        }
    }
}

@Composable
internal fun ProjectEntry(
    spec: ProjectDefinition,
    row: IslandProject?,
    owned: Set<String>,
    sessionOpen: Boolean,
    sunlight: Int,
    onStart: () -> Unit,
    onShop: () -> Unit
) {
    val requirement = spec.itemId?.let { IslandItemCatalog.getItem(it) }
    val date = row?.completedAt
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        color = if (date != null) Color(0xFFFFEDC7) else Foam, contentColor = Ocean) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            ProjectHeading(spec, row?.minutes ?: 0)
            Text(if (date == null) spec.purpose else spec.outcome)
            when {
                date != null -> PostcardButton(date, id = spec.id)
                row?.selected == true -> Text("Current project", fontWeight = FontWeight.Bold)
                requirement != null && requirement.itemId !in owned -> {
                    val need = requirement.cost - sunlight
                    Text("Requires ${requirement.name} · ${requirement.cost} Sunlight")
                    OutlinedButton(onClick = onShop, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(if (need > 0) "Shop · Need $need more" else "View shop", color = Ocean)
                    }
                }
                else -> Button(onClick = onStart, enabled = !sessionOpen,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Ocean)) {
                    Text(if (row == null) "Start ${spec.title}" else "Resume ${spec.title}")
                }
            }
        }
    }
}

@Composable
internal fun ProjectResult(project: IslandProject) {
    val spec = IslandProjectConfig.find(project.projectId) ?: return
    val date = project.completedAt
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
        color = Foam, contentColor = Ocean) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${spec.title} · +${project.lastCredit} min", fontWeight = FontWeight.Bold)
            if (date == null) {
                Text("${project.minutes} of ${spec.goal} minutes complete. ${spec.goal - project.minutes} min to go.")
            } else {
                Text(spec.outcome)
                PostcardButton(date, id = spec.id)
            }
        }
    }
}

internal fun postcardDate(timestamp: Long): String =
    Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).toLocalDate()
        .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG))

@Composable
fun PostcardButton(timestamp: Long, mapTarget: Modifier? = null, id: String = IslandProjectConfig.FIRST_LIGHT) {
    val card = letters[id] ?: return
    var open by rememberSaveable(timestamp, id) { mutableStateOf(false) }
    if (mapTarget != null) {
        Box(mapTarget.size(48.dp)
            .semantics { contentDescription = "First ferry" }
            .clickable(role = Role.Button, onClickLabel = "Open postcard") { open = true })
    } else {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("Open ${card.label} postcard", color = Ocean)
        }
    }
    if (open) {
        val date = postcardDate(timestamp)
        AlertDialog(
            onDismissRequest = { open = false },
            containerColor = Color(0xFFFFF9ED),
            text = {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("POSTCARD   /   ${card.number}", color = Ocean, fontSize = 12.sp,
                        letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                    if (id == IslandProjectConfig.FIRST_LIGHT) HarbourPrint() else ProjectPrint(id)
                    Text(card.title, style = MaterialTheme.typography.headlineSmall,
                        color = Ocean, fontWeight = FontWeight.Bold)
                    Text(card.note, color = Ocean)
                    Text(card.from, color = Ocean, fontWeight = FontWeight.SemiBold)
                    Text(date, color = Color(0xFF53685B))
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Close") } }
        )
    }
}
