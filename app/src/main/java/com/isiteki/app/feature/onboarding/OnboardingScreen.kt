package com.isiteki.app.feature.onboarding

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.rules.DEFAULT_BIRTH_YEAR
import com.isiteki.app.domain.rules.GOAL_HOURS_MAX
import com.isiteki.app.domain.rules.GOAL_HOURS_MIN
import com.isiteki.app.domain.rules.GOAL_HOURS_STEP
import com.isiteki.app.domain.rules.LIFE_HORIZON_MAX
import com.isiteki.app.domain.rules.LIFE_HORIZON_MIN
import com.isiteki.app.domain.rules.ONBOARDING_STEPS
import com.isiteki.app.domain.rules.OnboardingStep
import com.isiteki.app.domain.rules.formatThousands
import com.isiteki.app.ui.components.AreaGlyph
import com.isiteki.app.ui.components.BirthDatePickerDialog
import com.isiteki.app.ui.components.DoneBox
import com.isiteki.app.ui.components.HabitEditorSheet
import com.isiteki.app.ui.components.HabitTypeGlyph
import com.isiteki.app.ui.components.IsitekiTextField
import com.isiteki.app.ui.components.LifeGrid
import com.isiteki.app.ui.components.LinkLabel
import com.isiteki.app.ui.components.PrimaryButton
import com.isiteki.app.ui.components.SquareSwitch
import com.isiteki.app.ui.components.SystemBoot
import com.isiteki.app.ui.components.SystemWindow
import com.isiteki.app.ui.components.TimePickerDialog
import com.isiteki.app.ui.components.ValuePickerDialog
import com.isiteki.app.ui.components.rememberReduceMotion
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle
import kotlinx.coroutines.delay

private val Side = 20.dp
private const val STEP_SLIDE_MS = 200
private const val FINISH_FADE_MS = 400

/** Líneas del arranque del sistema (unos 2 s; un toque lo salta). */
val BootLines = listOf("Usuario nuevo detectado.", "Iniciando configuración.")

/** Onboarding de 7 pasos (Fase 4, D-025): se ve solo la primera vez. */
@Composable
fun OnboardingScreen(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    /** Solo en debug: abre Ajustes > DEPURACIÓN. */
    onOpenDebug: (() -> Unit)? = null,
    viewModel: OnboardingViewModel = viewModel(factory = OnboardingFeature.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) {
        viewModel.setNotificationsGranted(notificationsGranted(context))
        onPauseOrDispose { }
    }
    if (state.loading) {
        Box(modifier.fillMaxSize().background(IsitekiColors.Black).padding(Side), contentAlignment = Alignment.Center) {
            state.loadError?.let { message ->
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.l)) {
                    Text("[$message]", style = monoStyle(12), color = IsitekiColors.White)
                    PrimaryButton("REINTENTAR", onClick = viewModel::retryLoad)
                }
            }
        }
        return
    }
    if (state.showBoot) {
        SystemBoot(BootLines, onDone = viewModel::onBootDone, modifier = modifier)
        return
    }

    // EMPEZAR: un único fundido de 400 ms hacia Hoy.
    val reduceMotion = rememberReduceMotion()
    val alpha by animateFloatAsState(if (state.finished) 0f else 1f, tween(if (reduceMotion) 0 else FINISH_FADE_MS), label = "fin")
    LaunchedEffect(state.finished) {
        if (state.finished) {
            if (!reduceMotion) delay(FINISH_FADE_MS.toLong())
            onFinished()
        }
    }
    BackHandler(enabled = state.step > OnboardingStep.IDENTITY) { viewModel.back() }

    Column(modifier.fillMaxSize().alpha(alpha).background(IsitekiColors.Black).imePadding()) {
        TopBar(state.step, onBack = { viewModel.back() }, onOpenDebug = onOpenDebug)
        AnimatedContent(
            targetState = state.step,
            modifier = Modifier.weight(1f),
            transitionSpec = {
                val dir = if (state.forward) 1 else -1
                if (reduceMotion) {
                    androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
                } else {
                    slideInHorizontally(tween(STEP_SLIDE_MS)) { it * dir } togetherWith
                        slideOutHorizontally(tween(STEP_SLIDE_MS)) { -it * dir }
                }
            },
            label = "paso",
        ) { step ->
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Side, vertical = Spacing.l),
                verticalArrangement = Arrangement.spacedBy(Spacing.l),
            ) {
                when (step) {
                    OnboardingStep.IDENTITY -> IdentityStep(state, viewModel)
                    OnboardingStep.FUTURE_SELF -> FutureSelfStep(state, viewModel)
                    OnboardingStep.HABITS -> HabitsStep(state, viewModel)
                    OnboardingStep.SCHEDULE -> ScheduleStep(state, viewModel)
                    OnboardingStep.HARD_MODE -> HardModeStep(state, viewModel)
                    OnboardingStep.PARTNER -> PartnerStep()
                    OnboardingStep.SUMMARY -> SummaryStep(state, viewModel)
                }
            }
        }
        BottomBar(state, onNext = viewModel::next, onSkip = viewModel::skip)
    }

    state.editor?.let { editor ->
        HabitEditorSheet(
            editor = editor,
            onChange = viewModel::updateEditor,
            onSave = viewModel::saveEditor,
            onDismiss = viewModel::dismissEditor,
        )
    }
}

/** Flecha atrás, barra de 7 segmentos y `PASO 2/7`. */
@Composable
private fun TopBar(step: Int, onBack: () -> Unit, onOpenDebug: (() -> Unit)?) {
    Column(Modifier.fillMaxWidth().padding(top = Spacing.s)) {
        Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            if (step > OnboardingStep.IDENTITY) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clickable(role = Role.Button, onClick = onBack)
                        .semantics { contentDescription = "Atrás" },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("←", style = monoStyle(20), color = IsitekiColors.White)
                }
            } else {
                Spacer(Modifier.width(48.dp))
            }
            Spacer(Modifier.width(Spacing.s))
            Text("PASO $step/$ONBOARDING_STEPS", style = monoStyle(12), color = IsitekiColors.Secondary)
            Spacer(Modifier.weight(1f))
            if (onOpenDebug != null && step == OnboardingStep.IDENTITY) {
                Text(
                    "DEPURACIÓN ›",
                    style = monoStyle(11),
                    color = IsitekiColors.Muted,
                    modifier = Modifier.clickable(role = Role.Button, onClick = onOpenDebug).padding(Spacing.s),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = Side), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            repeat(ONBOARDING_STEPS) { i ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(1.dp)
                        .background(if (i < step) IsitekiColors.White else IsitekiColors.Line),
                )
            }
        }
    }
}

/** Abajo, fijo: `Saltar` (si se puede) y el botón principal ancho. */
@Composable
private fun BottomBar(state: OnboardingUiState, onNext: () -> Unit, onSkip: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Side, vertical = Spacing.l),
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        if (state.step == OnboardingStep.HABITS) {
            Text(
                state.habitCounter,
                style = monoStyle(12),
                color = if (state.canNext) IsitekiColors.Secondary else IsitekiColors.White,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        state.error?.let { Text(it, style = monoStyle(12), color = IsitekiColors.White) }
        if (state.canSkip) {
            Text(
                "Saltar",
                style = MaterialTheme.typography.bodyMedium,
                color = IsitekiColors.Muted,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .clickable(role = Role.Button, onClick = onSkip)
                    .padding(Spacing.s),
            )
        }
        PrimaryButton(state.primaryLabel, onClick = onNext, enabled = state.canNext)
    }
}

/** Título (máximo 6 palabras) y, como mucho, una frase de explicación. */
@Composable
private fun StepTitle(title: String, explanation: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Text(title, style = MaterialTheme.typography.headlineMedium, color = IsitekiColors.White)
        explanation?.let {
            Text(it, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 22.sp), color = IsitekiColors.Secondary)
        }
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(text, style = monoStyle(12), color = IsitekiColors.Muted)
}

// ---- Paso 1 · ¿Quién eres? ----

@Composable
private fun ColumnScope.IdentityStep(state: OnboardingUiState, vm: OnboardingViewModel) {
    var pickDate by remember { mutableStateOf(false) }
    var pickHorizon by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (state.name.isEmpty()) focus.requestFocus() }

    StepTitle("¿Quién eres?")
    FieldLabel("Tu nombre")
    IsitekiTextField(
        value = state.name,
        onValueChange = vm::setName,
        placeholder = "Tu nombre",
        capitalization = KeyboardCapitalization.Words,
        modifier = Modifier.focusRequester(focus),
    )
    FieldLabel("Fecha de nacimiento")
    Box(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .border(BorderWidth, IsitekiColors.Line)
            .clickable(role = Role.Button) { pickDate = true }
            .padding(horizontal = Spacing.l),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            state.birthLabel ?: "DD/MM/AAAA",
            style = MaterialTheme.typography.bodyLarge,
            color = if (state.birthLabel == null) IsitekiColors.Muted else IsitekiColors.White,
        )
    }

    state.lifeWeek?.let { week ->
        SystemWindow(Modifier.fillMaxWidth(), label = "VIDA") {
            // Contador que sube de 0 al número en 800 ms.
            var target by remember { mutableIntStateOf(0) }
            LaunchedEffect(week) { target = week }
            val shown by animateIntAsState(target, tween(if (rememberReduceMotion()) 0 else 800), label = "semana")
            Text(
                "SEMANA ${formatThousands(shown)} DE ${formatThousands(state.totalWeeks)}",
                style = monoStyle(32),
                color = IsitekiColors.White,
            )
            Spacer(Modifier.height(Spacing.s))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Tu horizonte: ${state.horizonYears} años.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = IsitekiColors.Secondary,
                )
                LinkLabel("cambiar", onClick = { pickHorizon = true })
            }
            Spacer(Modifier.height(Spacing.m))
            LifeGrid(currentWeek = week, years = state.horizonYears)
        }
    }

    if (pickDate) {
        BirthDatePickerDialog(
            initial = state.birthDate,
            defaultYear = DEFAULT_BIRTH_YEAR,
            today = state.today,
            onPick = vm::setBirthDate,
            onDismiss = { pickDate = false },
        )
    }
    if (pickHorizon) {
        ValuePickerDialog(
            values = (LIFE_HORIZON_MIN..LIFE_HORIZON_MAX).toList(),
            selected = state.horizonYears,
            label = { "$it años" },
            onPick = vm::setLifeHorizon,
            onDismiss = { pickHorizon = false },
        )
    }
}

// ---- Paso 2 · Tu yo futuro ----

@Composable
private fun ColumnScope.FutureSelfStep(state: OnboardingUiState, vm: OnboardingViewModel) {
    var pickGoalFor by remember { mutableStateOf<Area?>(null) }
    StepTitle("Tu yo futuro", "Cómo quieres ser dentro de 5 años. Una línea por área.")
    SystemWindow(Modifier.fillMaxWidth(), label = "YO FUTURO") {
        state.futureSelf.forEachIndexed { i, item ->
            if (i > 0) Spacer(Modifier.height(Spacing.l))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                AreaGlyph(item.area, size = 14.dp)
                Text(item.area.displayName, style = MaterialTheme.typography.titleMedium, color = IsitekiColors.White)
            }
            Spacer(Modifier.height(Spacing.s))
            IsitekiTextField(value = item.phrase, onValueChange = { vm.setPhrase(item.area, it) }, placeholder = item.placeholder)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Meta: ${formatThousands(item.goalHours)} h", style = monoStyle(12), color = IsitekiColors.Muted)
                LinkLabel("cambiar", onClick = { pickGoalFor = item.area })
            }
        }
    }
    pickGoalFor?.let { area ->
        ValuePickerDialog(
            values = (GOAL_HOURS_MIN..GOAL_HOURS_MAX step GOAL_HOURS_STEP).toList(),
            selected = state.futureSelf.first { it.area == area }.goalHours,
            label = { "${formatThousands(it)} h" },
            onPick = { vm.setGoal(area, it) },
            onDismiss = { pickGoalFor = null },
        )
    }
}

// ---- Paso 3 · Tus hábitos ----

@Composable
private fun ColumnScope.HabitsStep(state: OnboardingUiState, vm: OnboardingViewModel) {
    StepTitle("Tus hábitos", "Empieza con pocos. Entre 3 y 6.")
    SystemWindow(Modifier.fillMaxWidth(), label = "HÁBITOS") {
        state.habits.forEach { habit ->
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clickable(role = Role.Checkbox) { vm.toggleHabit(habit.id) }
                        .semantics { contentDescription = "${habit.title}, ${if (habit.selected) "marcado" else "sin marcar"}" },
                    contentAlignment = Alignment.CenterStart,
                ) {
                    DoneBox(done = habit.selected, size = 22.dp)
                }
                Column(
                    Modifier
                        .weight(1f)
                        .clickable(role = Role.Button) { vm.openHabit(habit.id) }
                        .padding(vertical = Spacing.s),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        HabitTypeGlyph(habit.type, size = 8.dp, color = if (habit.selected) IsitekiColors.White else IsitekiColors.Muted)
                        Text(
                            habit.title,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (habit.selected) IsitekiColors.White else IsitekiColors.Secondary,
                        )
                    }
                    Text(habit.detail, style = monoStyle(11), color = IsitekiColors.Muted)
                }
            }
            HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
        }
        Text(
            "+ Crear el mío",
            style = monoStyle(13),
            color = IsitekiColors.White,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = vm::openNewHabit)
                .padding(vertical = Spacing.l),
        )
    }
}

// ---- Paso 4 · Tus horarios ----

@Composable
private fun ColumnScope.ScheduleStep(state: OnboardingUiState, vm: OnboardingViewModel) {
    val context = LocalContext.current
    var pickMorning by remember { mutableStateOf(false) }
    var pickEvening by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.setNotificationsGranted(notificationsGranted(context))
    }

    StepTitle("Tus horarios")
    SystemWindow(Modifier.fillMaxWidth(), label = "HORARIOS") {
        TimeRow("Revisión de la mañana", state.reviewTimeLabel, "Repasas ayer en 30 segundos.") { pickMorning = true }
        HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
        TimeRow("Aviso de la noche", state.eveningTimeLabel, "Solo si aún no has cumplido nada.") { pickEvening = true }
    }
    if (state.notificationsGranted) {
        Text("✓ Avisos activados", style = monoStyle(13), color = IsitekiColors.White)
    } else {
        OutlineAction("ACTIVAR AVISOS") {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                openAppNotificationSettings(context)
            }
        }
    }
    if (isHonorOrHuawei()) {
        Text(
            "En HONOR, quita la optimización de batería o los avisos no llegarán.",
            style = MaterialTheme.typography.bodyMedium,
            color = IsitekiColors.Secondary,
        )
        OutlineAction("ABRIR AJUSTES") { openBatterySettings(context) }
    }

    if (pickMorning) TimePickerDialog(state.reviewTime, vm::setReviewTime) { pickMorning = false }
    if (pickEvening) TimePickerDialog(state.eveningTime, vm::setEveningTime) { pickEvening = false }
}

@Composable
private fun TimeRow(title: String, time: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = Spacing.l),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = IsitekiColors.White)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = IsitekiColors.Muted)
        }
        Text(time, style = monoStyle(24), color = IsitekiColors.White)
    }
}

@Composable
private fun OutlineAction(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .border(BorderWidth, IsitekiColors.White)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = monoStyle(13), color = IsitekiColors.White)
    }
}

// ---- Paso 5 · Modo duro ----

@Composable
private fun ColumnScope.HardModeStep(state: OnboardingUiState, vm: OnboardingViewModel) {
    StepTitle("Modo duro")
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Switch) { vm.setHardMode(!state.hardMode) }
            .padding(vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Modo duro", style = MaterialTheme.typography.headlineSmall, color = IsitekiColors.White, modifier = Modifier.weight(1f))
        SquareSwitch(checked = state.hardMode, onToggle = { vm.setHardMode(!state.hardMode) }, large = true)
    }
    SystemWindow(Modifier.fillMaxWidth(), label = "EJEMPLO") {
        Text("«${state.hardModeExample}»", style = monoStyle(15), color = IsitekiColors.White)
    }
    Text(
        "Si dos mañanas seguidas marcas el ánimo bajo, se suaviza solo durante 3 días.",
        style = MaterialTheme.typography.bodyMedium,
        color = IsitekiColors.Muted,
    )
}

// ---- Paso 6 · Tu compañero ----

private val PartnerSees = listOf(
    "hábitos cumplidos y fallados de hoy",
    "tus rachas y tu récord",
    "tu % de la semana",
    "tu año en cuadritos",
    "tus horas por área",
)
private val OnlyYouSee = listOf("tu ánimo", "tus horas de sueño", "tu momento memorable", "tus frases del yo futuro")

@Composable
private fun ColumnScope.PartnerStep() {
    StepTitle("Tu compañero", "Compartiréis una racha. Cada uno verá qué cumple y qué falla el otro.")
    SystemWindow(Modifier.fillMaxWidth(), label = "COMPAÑERO") {
        Row(Modifier.fillMaxWidth()) {
            PartnerColumn("Tu compañero verá:", PartnerSees, Modifier.weight(1f).padding(end = Spacing.m))
            Box(Modifier.width(1.dp).height(200.dp).background(IsitekiColors.Line))
            PartnerColumn("Solo tú verás:", OnlyYouSee, Modifier.weight(1f).padding(start = Spacing.m))
        }
    }
}

@Composable
private fun PartnerColumn(title: String, items: List<String>, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Text(title, style = monoStyle(12), color = IsitekiColors.White)
        items.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = IsitekiColors.Secondary) }
    }
}

// ---- Paso 7 · Revisa y empieza ----

@Composable
private fun ColumnScope.SummaryStep(state: OnboardingUiState, vm: OnboardingViewModel) {
    StepTitle("Revisa y empieza")
    SystemWindow(Modifier.fillMaxWidth(), label = "RESUMEN") {
        state.summary.forEachIndexed { i, block ->
            if (i > 0) HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
            Row(Modifier.fillMaxWidth().padding(vertical = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
                Text(block.text, style = MaterialTheme.typography.bodyMedium, color = IsitekiColors.White, modifier = Modifier.weight(1f))
                LinkLabel("editar", onClick = { vm.editStep(block.step) })
            }
        }
    }
}

// ---- Plataforma: permiso de avisos y batería ----

private fun notificationsGranted(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

private fun isHonorOrHuawei(): Boolean =
    Build.MANUFACTURER.equals("HONOR", ignoreCase = true) || Build.MANUFACTURER.equals("HUAWEI", ignoreCase = true)

private fun openAppNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    runCatching { context.startActivity(intent) }.onFailure { openAppDetails(context) }
}

/** Ajustes de batería de la app; si el fabricante no los abre, los detalles de la app. */
private fun openBatterySettings(context: Context) {
    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:${context.packageName}".toUri())
    runCatching { context.startActivity(intent) }.onFailure { openAppDetails(context) }
}

private fun openAppDetails(context: Context) {
    try {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()))
    } catch (_: android.content.ActivityNotFoundException) {
        // Sin pantalla de ajustes: no hay nada más que abrir.
    }
}
