package com.isiteki.app.feature.today

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.isiteki.app.R
import com.isiteki.app.ui.components.PrimaryButton
import com.isiteki.app.ui.components.ProgressBar
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.JetBrainsMono
import com.isiteki.app.ui.theme.Spacing

// ---- Cabecera y racha ----

@Composable
internal fun Header(state: TodayUiState, onOpenSettings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = SideMargin, end = Spacing.xs, top = Spacing.s),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f).padding(top = Spacing.m)) {
            Text(state.header, style = mono(12), color = IsitekiColors.Muted)
            state.hardModeLine?.let {
                Spacer(Modifier.height(Spacing.xs))
                Text(it, style = mono(12), color = IsitekiColors.Secondary)
            }
        }
        IconButton(onClick = onOpenSettings, modifier = Modifier.size(48.dp)) {
            Icon(painterResource(R.drawable.ic_settings), contentDescription = "Ajustes", tint = IsitekiColors.Secondary)
        }
    }
}

@Composable
internal fun StreakBlock(state: TodayUiState, scale: Float, onHelp: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = SideMargin, vertical = Spacing.l)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                state.streak.toString(),
                style = MaterialTheme.typography.displayLarge.copy(
                    fontFamily = JetBrainsMono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 72.sp,
                    lineHeight = 76.sp,
                ),
                color = IsitekiColors.White,
                modifier = Modifier.scale(scale),
            )
            Spacer(Modifier.width(Spacing.s))
            Text("DÍAS", style = mono(14), color = IsitekiColors.Muted, modifier = Modifier.padding(bottom = Spacing.m))
        }
        Text(
            "RÉCORD ${state.bestStreak}  ·  ESCUDO ${if (state.shieldAvailable) "◆" else "◇"}",
            style = mono(12),
            color = IsitekiColors.Secondary,
            modifier = Modifier
                .clickable(role = Role.Button, onClickLabel = "Cómo funciona la racha", onClick = onHelp)
                .padding(vertical = Spacing.m),
        )
        state.nudge?.let { Text(it, style = mono(12), color = IsitekiColors.Secondary) }
    }
}

@Composable
internal fun SectionTitle(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(start = SideMargin, end = Spacing.s, top = Spacing.l),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = mono(12), color = IsitekiColors.Muted, modifier = Modifier.weight(1f))
        if (action != null) {
            Box(
                Modifier
                    .height(48.dp)
                    .clickable(role = Role.Button, onClick = onAction)
                    .padding(horizontal = Spacing.m),
                contentAlignment = Alignment.Center,
            ) {
                Text(action, style = mono(12), color = IsitekiColors.White)
            }
        }
    }
    HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
}

@Composable
internal fun EmptyToday(onAdd: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = SideMargin, vertical = Spacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "Hoy no tienes hábitos programados.",
            style = MaterialTheme.typography.bodyLarge,
            color = IsitekiColors.Secondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(Spacing.l))
        PrimaryButton("AÑADIR HÁBITO", onClick = onAdd)
    }
}

@Composable
internal fun Hint(text: String) {
    Text(text, style = mono(12), color = IsitekiColors.Muted, modifier = Modifier.padding(horizontal = SideMargin, vertical = Spacing.m))
}

// ---- Barra de horas del día ----

@Composable
internal fun HoursBar(state: TodayUiState) {
    val progress by animateFloatAsState(state.levelProgress, tween(600), label = "level")
    Column(Modifier.fillMaxWidth().background(IsitekiColors.Black)) {
        HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = SideMargin, vertical = Spacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(state.minutesToday, style = mono(12), color = IsitekiColors.White)
            Spacer(Modifier.width(Spacing.m))
            Text(
                state.levelText,
                style = mono(12),
                color = IsitekiColors.Muted,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        ProgressBar(progress, height = 2.dp)
    }
}
