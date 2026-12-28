/*
 * Copyright (C) 2026 PixelCore-OS
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.settings.dirac

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.lineageos.settings.R
import kotlin.math.abs
import kotlin.math.roundToInt

private data class Option(val value: Int, val label: Int, val image: Int = 0)
private data class AudioState(
    val status: MiSoundController.Status = MiSoundController.Status.UNAVAILABLE,
    val route: MiSoundController.Route = MiSoundController.Route.UNKNOWN,
    val requested: Boolean = false,
    val headset: Int = 0,
    val scenario: Int = 1,
    val preset: Int = 0,
    val bands: List<Float> = List(10) { 0f },
    val spatial: Boolean = false,
    val width: Int = 5,
    val vocal: Int = 3,
    val soundId: Int = 0,
    val hifi: Boolean = false,
    val hifiAvailable: Boolean = false,
)

private fun readState(c: MiSoundController?): AudioState =
    if (c == null) AudioState()
    else synchronized(c) { AudioState(
        status = c.status(), route = c.route(), requested = c.requested(),
        headset = c.headset(), scenario = c.scenario(), preset = c.preset(),
        bands = c.bands().toList(), spatial = c.spatial(), width = c.width(),
        vocal = c.vocal(), soundId = c.soundId(), hifi = c.hifi(),
        hifiAvailable = c.hifiAvailable(),
    ) }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MiSoundScreen() {
    val context = LocalContext.current
    val controller = remember(context) { runCatching { MiSoundController.get(context) }.getOrNull() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val showError = applyError()
    val presets = context.resources.getStringArray(R.array.misound_geq_preset_values)
    var state by remember { mutableStateOf(AudioState()) }
    var busy by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<Int?>(null) }
    var equaliser by rememberSaveable { mutableStateOf(false) }
    var generation by remember { mutableIntStateOf(0) }

    BackHandler(enabled = equaliser) { equaliser = false }

    // AudioEffect control can be revoked independently of the UI. Refresh only while visible;
    // enumeration never creates an effect and these queries never write audio settings.
    LaunchedEffect(controller, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                if (!busy) {
                    val observedGeneration = generation
                    val next = withContext(Dispatchers.IO) {
                        runCatching { readState(controller) }.getOrDefault(AudioState())
                    }
                    if (!busy && observedGeneration == generation) {
                        state = next
                        ready = true
                    }
                }
                delay(2000)
            }
        }
    }

    fun apply(operation: (MiSoundController) -> Boolean) {
        val c = controller ?: return
        if (busy) return
        busy = true
        generation++
        scope.launch {
            try {
                val success = withContext(Dispatchers.IO) {
                    runCatching { operation(c) }.getOrDefault(false)
                }
                state = withContext(Dispatchers.IO) {
                    runCatching { readState(c) }.getOrDefault(AudioState(
                        status = MiSoundController.Status.ERROR))
                }
                if (!success) showError()
            } finally {
                busy = false
            }
        }
    }

    val isActive = state.status == MiSoundController.Status.ACTIVE
    val controlsEnabled = isActive && !busy
    val canEnable = ready && !busy && (
        state.status == MiSoundController.Status.AVAILABLE ||
        state.status == MiSoundController.Status.ACTIVE ||
        state.status == MiSoundController.Status.ERROR
    )
    val routeRes = when (state.route) {
        MiSoundController.Route.SPEAKER -> R.string.misound_route_speaker
        MiSoundController.Route.WIRED -> R.string.misound_route_wired
        MiSoundController.Route.USB -> R.string.misound_route_usb
        MiSoundController.Route.BLUETOOTH -> R.string.misound_route_bluetooth
        MiSoundController.Route.UNKNOWN -> R.string.misound_route_unknown
    }
    val statusRes = when (state.status) {
        MiSoundController.Status.AVAILABLE -> R.string.misound_status_bypass
        MiSoundController.Status.ACTIVE -> R.string.misound_status_active
        MiSoundController.Status.UNAVAILABLE -> R.string.misound_unavailable
        MiSoundController.Status.PAUSED -> R.string.misound_paused
        MiSoundController.Status.ERROR -> R.string.misound_state_uncertain
    }

    val scenarios = MiSoundCatalog.SCENARIOS.map { Option(it.id, it.labelRes) }
    val eqPresets = MiSoundCatalog.GEQ_PRESETS.map { Option(it.index, it.labelRes, it.imageRes) }
    val headsets = MiSoundCatalog.HEADSET_MODELS.map { Option(it.id, it.labelRes, it.drawableRes) }
    val soundIds = MiSoundCatalog.SOUND_ID_PROFILES.map { Option(it.id, it.labelRes) }
    fun selected(options: List<Option>, value: Int) =
        options.firstOrNull { it.value == value } ?: options.first()

    if (equaliser) {
        PageColumn(
            stringResource(R.string.misound_eq_title),
            stringResource(R.string.misound_eq_subtitle,
                stringResource(selected(scenarios, state.scenario).label),
                stringResource(selected(eqPresets, state.preset).label)),
        ) {
            SectionLabel(stringResource(R.string.misound_eq_presets_label))
            EqualiserPresetGrid(eqPresets, state.preset, controlsEnabled) { index ->
                if (controlsEnabled) apply {
                    it.setPreset(index, MiSoundController.parseBands(presets[index]))
                }
            }
            TenBandGraphicEq(
                bands = state.bands,
                enabled = controlsEnabled,
                onBandCommitted = { index, value ->
                    if (controlsEnabled) apply { it.setBand(index, value) }
                },
                onResetFlat = { if (controlsEnabled) apply { it.resetEq() } },
            )
            if (!ready || busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            else if (!isActive) InfoText(stringResource(statusRes))
        }
        return
    }

    PageColumn(stringResource(R.string.dirac_title), stringResource(R.string.dirac_summary)) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            shape = RoundedCornerShape(28.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.GraphicEq, null, Modifier.size(44.dp))
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(routeRes), style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(statusRes), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        MasterSwitch(
            title = stringResource(R.string.dirac_enable),
            checked = isActive,
            enabled = canEnable,
            onCheckedChange = { requested -> apply { it.setEnabled(requested) } },
        )
        if (!ready || busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        if (state.status == MiSoundController.Status.PAUSED && state.requested) {
            TextButton(enabled = !busy, onClick = { apply { it.setEnabled(false) } }) {
                Text(stringResource(R.string.misound_cancel_restore))
            }
        }
        if (state.status == MiSoundController.Status.ERROR) {
            InfoText(stringResource(R.string.misound_effect_error))
        }

        SectionLabel(stringResource(R.string.misound_scenario_header))
        SelectionCard(
            stringResource(R.string.music_headset_scenario_select),
            selected(scenarios, state.scenario), controlsEnabled
        ) { sheet = 0 }

        SectionLabel(stringResource(R.string.misound_eq_title))
        SelectionCard(
            stringResource(R.string.misound_eq_title),
            selected(eqPresets, state.preset), enabled = true,
        ) { equaliser = true }

        SectionLabel(stringResource(R.string.misound_engine_header))
        MasterSwitch(
            title = stringResource(R.string.misound_3d_surround_title),
            checked = state.spatial,
            enabled = controlsEnabled,
            onCheckedChange = { value -> apply { it.setSpatial(value) } },
        )
        SliderCard(
            title = stringResource(R.string.misound_surround_level_title),
            value = state.width, min = 0, max = 10, enabled = controlsEnabled,
            valueLabel = Int::toString, showSteps = true,
            onValueCommitted = { value -> apply { it.setWidth(value) } }
        )
        SliderCard(
            title = stringResource(R.string.misound_vocal_level_title),
            value = state.vocal, min = 0, max = 10, enabled = controlsEnabled,
            valueLabel = Int::toString, showSteps = true,
            onValueCommitted = { value -> apply { it.setVocal(value) } }
        )
        SelectionCard(
            stringResource(R.string.misound_soundid_title),
            selected(soundIds, state.soundId), controlsEnabled
        ) { sheet = 2 }

        SectionLabel(stringResource(R.string.misound_hardware_header))
        SelectionCard(
            stringResource(R.string.dirac_headset_title),
            selected(headsets, state.headset), controlsEnabled
        ) { sheet = 3 }
        MasterSwitch(
            title = stringResource(R.string.dirac_hifi_enable_title),
            checked = state.hifi,
            enabled = controlsEnabled && state.hifiAvailable,
            onCheckedChange = { value -> apply { it.setHifi(value) } },
        )
        if (!state.hifiAvailable) InfoText(stringResource(R.string.misound_hifi_wired_only))
        InfoText(stringResource(R.string.misound_audio_mode_note))
    }

    sheet?.let { current ->
        val (options, checked, title) = when (current) {
            0 -> Triple(scenarios, state.scenario, R.string.misound_scenario_header)
            2 -> Triple(soundIds, state.soundId, R.string.misound_soundid_title)
            else -> Triple(headsets, state.headset, R.string.dirac_headset_title)
        }
        ModalBottomSheet(onDismissRequest = { sheet = null }) {
            Text(
                stringResource(title), style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
            )
            LazyColumn(
                Modifier.fillMaxWidth().heightIn(max = 480.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(options, key = { it.value }) { option ->
                    Surface(
                        onClick = {
                            sheet = null
                            when (current) {
                                0 -> apply { it.setScenario(option.value) }
                                2 -> apply { it.setSoundId(option.value) }
                                else -> apply { it.setHeadset(option.value) }
                            }
                        },
                        enabled = controlsEnabled,
                        shape = RoundedCornerShape(16.dp),
                        color = if (option.value == checked) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (option.image != 0) {
                                Image(painterResource(option.image), null, Modifier.size(42.dp),
                                    contentScale = ContentScale.Fit)
                                Spacer(Modifier.width(12.dp))
                            }
                            Text(stringResource(option.label), Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyLarge)
                            if (option.value == checked) Icon(Icons.Outlined.Check, null)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectionCard(
    title: String, option: Option, enabled: Boolean, onClick: () -> Unit
) {
    Surface(
        onClick = onClick, enabled = enabled,
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (option.image != 0) {
                Image(painterResource(option.image), null, Modifier.size(42.dp),
                    contentScale = ContentScale.Fit)
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(stringResource(option.label), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null)
        }
    }
}

/** Photo grid from the standalone PixelCore equaliser, retaining the guarded current DSP backend. */
@Composable
private fun EqualiserPresetGrid(
    options: List<Option>,
    selected: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        options.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { option ->
                    val checked = option.value == selected
                    val shape = RoundedCornerShape(if (checked) 20.dp else 14.dp)
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).selectable(
                            selected = checked, enabled = enabled, role = Role.RadioButton,
                            onClick = { onSelect(option.value) },
                        ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(10f / 7f).clip(shape)
                                .then(if (checked) Modifier.border(2.5.dp,
                                    MaterialTheme.colorScheme.primary, shape).padding(4.dp)
                                    else Modifier.padding(2.dp)),
                        ) {
                            Image(
                                painterResource(option.image), contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().clip(
                                    RoundedCornerShape(if (checked) 15.dp else 12.dp)),
                                alpha = if (enabled) 1f else 0.55f,
                            )
                            if (option.value == 0) {
                                Surface(
                                    color = Color.Black.copy(alpha = 0.50f),
                                    contentColor = Color.White,
                                    shape = RoundedCornerShape(7.dp),
                                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                                ) {
                                    Icon(Icons.Outlined.Tune, contentDescription = null,
                                        modifier = Modifier.padding(3.dp).size(15.dp))
                                }
                            }
                        }
                        Text(
                            stringResource(option.label),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium,
                            color = if (checked) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Center-zero, ten-band graphic EQ; only a completed gesture can commit a DSP change. */
@Composable
private fun TenBandGraphicEq(
    bands: List<Float>,
    enabled: Boolean,
    onBandCommitted: (Int, Float) -> Unit,
    onResetFlat: () -> Unit,
) {
    var preview by remember { mutableStateOf<Pair<Int, Float>?>(null) }
    val frequencies = MiSoundCatalog.EQ_BAND_FREQUENCIES
    val values = frequencies.indices.map { index ->
        if (preview?.first == index) preview!!.second else bands.getOrElse(index) { 0f }
    }
    val peak = values.maxOf { abs(it) }
    val fontScale = LocalDensity.current.fontScale
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.misound_eq_title), modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                color = colors.onSurfaceVariant)
            Text(stringResource(R.string.misound_eq_peak, peak),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold, color = colors.primary)
            TextButton(onClick = onResetFlat, enabled = enabled,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)) {
                Text(stringResource(R.string.misound_eq_reset))
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp),
            color = colors.surfaceContainerHigh,
        ) {
            Column(Modifier.padding(horizontal = 10.dp, vertical = 18.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(
                        Modifier.width(if (fontScale > 1.25f) 60.dp else 40.dp)
                            .height(220.dp).padding(end = 6.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.End,
                    ) {
                        listOf("100%", "50%", "0", "−50%", "−100%").forEachIndexed { index, label ->
                            Text(label, style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (index == 2) FontWeight.Bold else FontWeight.Medium,
                                color = if (index == 2) colors.onSurface else colors.onSurfaceVariant,
                                maxLines = 1)
                        }
                    }
                    BoxWithConstraints(Modifier.weight(1f)) {
                        // Keep all ten bars visible at the approved phone layout; at extreme widths
                        // or large text, allow scrolling with non-overlapping larger touch targets.
                        val chartWidth = if (maxWidth < 260.dp || fontScale > 1.25f) 480.dp else maxWidth
                        val scroll = rememberScrollState()
                        Box(Modifier.horizontalScroll(scroll)) {
                            Box(Modifier.width(chartWidth)) {
                                Canvas(Modifier.fillMaxWidth().height(220.dp)) {
                                    drawLine(
                                        color = colors.outlineVariant.copy(alpha = 0.75f),
                                        start = Offset(0f, size.height / 2),
                                        end = Offset(size.width, size.height / 2),
                                        strokeWidth = 1.dp.toPx(),
                                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(
                                            4.dp.toPx(), 4.dp.toPx()), 0f),
                                    )
                                }
                                Row(Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly) {
                                    frequencies.forEachIndexed { index, frequency ->
                                        val confirmed = bands.getOrElse(index) { 0f }
                                        val name = if (frequency.endsWith("k")) frequency + "Hz"
                                            else stringResource(R.string.misound_band, frequency)
                                        Column(
                                            Modifier.weight(1f),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            EqVerticalBand(
                                                value = confirmed, display = values[index], name = name,
                                                enabled = enabled,
                                                onPreview = { next ->
                                                    if (next != null) preview = index to next
                                                    else if (preview?.first == index) preview = null
                                                },
                                                onCommit = { onBandCommitted(index, it) },
                                                modifier = Modifier.fillMaxWidth().height(220.dp),
                                            )
                                            Text(frequency,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.onSurfaceVariant, maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Same bounded, local-preview/commit-on-release contract as SliderCard. */
@Composable
private fun EqVerticalBand(
    value: Float,
    display: Float,
    name: String,
    enabled: Boolean,
    onPreview: (Float?) -> Unit,
    onCommit: (Float) -> Unit,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val active = if (enabled) colors.primary else colors.outline
    val track = colors.surfaceContainerHighest
    val stateLabel = stringResource(R.string.misound_db, display)
    val currentEnabled by rememberUpdatedState(enabled)
    val currentValue by rememberUpdatedState(value)
    val currentPreview by rememberUpdatedState(onPreview)
    val currentCommit by rememberUpdatedState(onCommit)

    fun commit(candidate: Float) {
        if (currentEnabled && candidate.isFinite() && candidate != currentValue) {
            currentCommit(candidate.coerceIn(-6f, 6f))
        }
    }

    Canvas(
        modifier
            .semantics {
                contentDescription = name
                stateDescription = stateLabel
                progressBarRangeInfo = ProgressBarRangeInfo(display, -6f..6f)
                if (!enabled) disabled()
                else setProgress { target ->
                    if (!target.isFinite()) false
                    else {
                        commit((target.coerceIn(-6f, 6f) * 100).roundToInt() / 100f)
                        true
                    }
                }
            }
            .onKeyEvent { event ->
                if (!currentEnabled || event.type != KeyEventType.KeyDown) false
                else when (event.key) {
                    Key.DirectionUp, Key.DirectionRight -> {
                        commit((currentValue + 0.25f).coerceAtMost(6f)); true
                    }
                    Key.DirectionDown, Key.DirectionLeft -> {
                        commit((currentValue - 0.25f).coerceAtLeast(-6f)); true
                    }
                    else -> false
                }
            }
            .focusable(enabled)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                fun at(y: Float): Float {
                    val pad = 8.dp.toPx()
                    val span = (size.height - 2f * pad).coerceAtLeast(1f)
                    val db = (1f - 2f * ((y - pad) / span).coerceIn(0f, 1f)) * 6f
                    return ((db * 4f).roundToInt() / 4f).coerceIn(-6f, 6f)
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (down.isConsumed || !currentEnabled) return@awaitEachGesture
                    var candidate = at(down.position.y)
                    var dragging = false
                    try {
                        currentPreview(candidate)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (change.isConsumed || !currentEnabled ||
                                event.changes.any { it.id != down.id && it.pressed }) break
                            val delta = change.position - down.position
                            if (!dragging) {
                                // Leave horizontal swipes to the adaptive scrolling chart.
                                if (abs(delta.x) > viewConfiguration.touchSlop &&
                                    abs(delta.x) > abs(delta.y)) break
                                dragging = abs(delta.y) > viewConfiguration.touchSlop
                            }
                            if (dragging || !change.pressed) {
                                candidate = at(change.position.y)
                                change.consume()
                                currentPreview(candidate)
                            }
                            if (!change.pressed) {
                                commit(candidate)
                                break
                            }
                        }
                    } finally {
                        // Cancellation, route loss and failed writes must not leave optimistic UI.
                        currentPreview(null)
                    }
                }
            },
    ) {
        val pill = 16.dp.toPx().coerceAtMost(size.width * 0.62f)
        val radius = pill / 2f
        val left = (size.width - pill) / 2f
        val center = size.height / 2f
        val travel = (center - radius).coerceAtLeast(1f)
        val knob = center - display.coerceIn(-6f, 6f) / 6f * travel
        drawRoundRect(track, Offset(left, 0f), Size(pill, size.height),
            CornerRadius(radius, radius))
        val top = minOf(center, knob) - radius
        val bottom = maxOf(center, knob) + radius
        drawRoundRect(active, Offset(left, top), Size(pill, bottom - top),
            CornerRadius(radius, radius))
        drawCircle(Color.White.copy(alpha = if (enabled) 1f else 0.75f),
            radius * 0.88f, Offset(size.width / 2f, knob))
    }
}
