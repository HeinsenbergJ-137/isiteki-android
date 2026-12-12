package com.isiteki.app.feature.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.isiteki.app.ui.components.ProgressBar
import com.isiteki.app.ui.components.SectionLabel
import com.isiteki.app.ui.components.TaskRow
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle

internal val SideMargin = 20.dp

/** Pestañas de texto `INBOX 04 · PRÓXIMO`: la activa en blanco con una línea de 2 dp. */
@Composable
internal fun TasksTabs(selected: TasksTab, inboxCount: String?, onSelect: (TasksTab) -> Unit) {
    val tabs = listOf(TasksTab.INBOX to listOfNotNull("INBOX", inboxCount).joinToString(" "), TasksTab.UPCOMING to "PRÓXIMO")
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = SideMargin - Spacing.m)) {
            tabs.forEach { (tab, label) ->
                val active = tab == selected
                Column(
                    Modifier
                        .heightIn(min = 44.dp)
                        // `selectable`: TalkBack dice cuál es la pestaña activa.
                        .selectable(selected = active, role = Role.Tab) { onSelect(tab) }
                        .padding(horizontal = Spacing.m),
                ) {
                    Text(
                        label,
                        style = monoStyle(13),
                        color = if (active) IsitekiColors.White else IsitekiColors.Muted,
                        modifier = Modifier.padding(top = Spacing.m, bottom = Spacing.s),
                    )
                    Box(
                        Modifier.width(
                            (label.length * 8).dp,
                        ).height(2.dp).background(if (active) IsitekiColors.White else IsitekiColors.Black),
                    )
                }
            }
        }
        HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
    }
}

/** INBOX: lo capturado, lo último arriba. Vacío es el estado bueno. */
@Composable
internal fun InboxPage(state: TasksUiState, actions: TasksActions) {
    Spacer(Modifier.height(Spacing.m))
    if (state.inbox.isEmpty()) {
        SystemLine("[INBOX VACÍO]")
    } else {
        SystemLine("[Toca una tarea para ponerle día.]")
        TaskRows(state.inbox, actions)
    }
}

/** PRÓXIMO: la cuenta de hoy, lo atrasado, hoy y los días que vienen. */
@Composable
internal fun UpcomingPage(state: TasksUiState, actions: TasksActions) {
    Spacer(Modifier.height(Spacing.m))
    state.dayCount?.let { count ->
        Text(count, style = monoStyle(13), color = IsitekiColors.White)
        Spacer(Modifier.height(Spacing.s))
        ProgressBar(state.dayProgress)
        Spacer(Modifier.height(Spacing.m))
    }
    if (state.sections.isEmpty()) SystemLine("[Nada programado.]")
    state.sections.forEach { section ->
        Spacer(Modifier.height(Spacing.m))
        SectionLabel(section.title)
        TaskRows(section.rows, actions)
    }
}

/** Lo completado hoy: lo único hecho que se sigue viendo, para poder desmarcarlo. */
@Composable
internal fun DoneToday(rows: List<TaskRowUi>, actions: TasksActions) {
    if (rows.isEmpty()) return
    Spacer(Modifier.height(Spacing.l))
    SectionLabel("// HECHAS HOY")
    TaskRows(rows, actions)
}

@Composable
private fun TaskRows(rows: List<TaskRowUi>, actions: TasksActions) {
    rows.forEach { row ->
        TaskRow(
            title = row.title,
            done = row.done,
            onToggle = { actions.onToggle(row.id, !row.done) },
            label = row.label,
            emphasis = row.overdue,
            onOpen = if (row.done) null else ({ actions.onOpen(row.id) }),
        )
        HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
    }
}

/** Línea del sistema: entre corchetes y en mono. */
@Composable
internal fun SystemLine(text: String) {
    Text(text, style = monoStyle(12), color = IsitekiColors.Muted, modifier = Modifier.padding(vertical = Spacing.s))
}
