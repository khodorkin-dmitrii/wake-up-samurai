package com.yavin.wakeupsamurai.ui.debug

import android.content.res.Configuration
import android.content.pm.ApplicationInfo
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.yavin.wakeupsamurai.R
import com.yavin.wakeupsamurai.domain.theme.AppThemeMode
import com.yavin.wakeupsamurai.ui.components.ThemeModeAction
import com.yavin.wakeupsamurai.ui.ringing.DismissDragPad
import com.yavin.wakeupsamurai.ui.ringing.PlasmaDiagnosticsConfig
import com.yavin.wakeupsamurai.ui.ringing.PlasmaPerfProbe
import com.yavin.wakeupsamurai.ui.ringing.PlasmaRenderer
import com.yavin.wakeupsamurai.ui.theme.WakeUpSamuraiTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebugScreen(
    onBack: () -> Unit,
    onDismiss: () -> Unit,
    themeMode: AppThemeMode,
    onCycleThemeMode: (Offset) -> Unit,
    plasmaGlobeRes: Int = R.drawable.plasma_globe_shell,
    isPlasmaPreview: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current.density
    val preview = LocalInspectionMode.current
    val probe = remember { PlasmaPerfProbe() }
    val session = remember {
        PlasmaPerfSession(
            density, view.display?.refreshRate,
            context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0, preview,
        )
    }
    var diagnostics by remember { mutableStateOf(PlasmaDiagnosticsConfig()) }
    var configRevision by remember { mutableIntStateOf(0) }
    fun change(next: PlasmaDiagnosticsConfig, reset: Boolean = false) {
        session.change(next, reset, probe)
        diagnostics = next
        configRevision = session.revision
    }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.debug_title)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = Color.Transparent,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron_left_24),
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
                actions = {
                    ThemeModeAction(themeMode = themeMode, onCycleThemeMode = onCycleThemeMode)
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { change(PlasmaDiagnosticsConfig(), reset = true) }) {
                    Text(stringResource(R.string.debug_reset_diagnostics))
                }
                DebugFrameRateOverlay(probe, session, configRevision)
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PlasmaRenderer.entries.forEach { renderer ->
                    val label = stringResource(when (renderer) {
                        PlasmaRenderer.LEGACY_STROKES -> R.string.debug_legacy
                        PlasmaRenderer.TEXTURED_RIBBON -> R.string.debug_ribbon
                        PlasmaRenderer.TRIMMED_GLOW -> R.string.debug_trimmed
                        PlasmaRenderer.FULL_RIBBON -> R.string.debug_full
                    })
                    FilterChip(
                        selected = diagnostics.renderer == renderer,
                        enabled = renderer.supported,
                        onClick = {
                            if (diagnostics.renderer != renderer) change(diagnostics.copy(renderer = renderer))
                        },
                        label = {
                            Text(if (renderer.supported) label else stringResource(R.string.debug_ribbon_requires_q, label))
                        },
                    )
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = diagnostics.simpleCore,
                    onClick = { change(diagnostics.copy(simpleCore = !diagnostics.simpleCore)) },
                    label = { Text(stringResource(R.string.debug_simple_core)) },
                )
                FilterChip(
                    selected = diagnostics.fixedArcCount,
                    onClick = { change(diagnostics.copy(fixedArcCount = !diagnostics.fixedArcCount)) },
                    label = { Text(stringResource(R.string.debug_fixed_arc_count)) },
                )
                FilterChip(
                    selected = diagnostics.glowOff,
                    onClick = { change(diagnostics.copy(glowOff = !diagnostics.glowOff)) },
                    label = { Text(stringResource(R.string.debug_glow_off)) },
                )
                FilterChip(
                    selected = diagnostics.gradientOff,
                    onClick = { change(diagnostics.copy(gradientOff = !diagnostics.gradientOff)) },
                    label = { Text(stringResource(R.string.debug_gradient_off)) },
                )
                FilterChip(
                    selected = diagnostics.deformationOff,
                    onClick = { change(diagnostics.copy(deformationOff = !diagnostics.deformationOff)) },
                    label = { Text(stringResource(R.string.debug_deformation_off)) },
                )
            }
            Text(
                stringResource(if (diagnostics == PlasmaDiagnosticsConfig()) R.string.debug_baseline else R.string.debug_diagnostics_active),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            DismissDragPad(
                onDismiss = onDismiss,
                enabled = true,
                plasmaGlobeRes = plasmaGlobeRes,
                isPlasmaPreview = isPlasmaPreview,
                diagnostics = diagnostics,
                perfProbe = probe,
                modifier = Modifier.fillMaxWidth().weight(1f).onSizeChanged {
                    session.start(it.width, it.height)
                },
            )
        }
    }
}

@Preview(name = "Debug shell light", showBackground = true)
@Composable
private fun DebugScreenShellLightPreview() {
    WakeUpSamuraiTheme(darkTheme = false) {
        DebugScreen(
            onBack = {},
            onDismiss = {},
            themeMode = AppThemeMode.LIGHT,
            onCycleThemeMode = {},
            plasmaGlobeRes = R.drawable.plasma_globe_shell,
            isPlasmaPreview = true,
        )
    }
}

@Preview(
    name = "Debug shell dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun DebugScreenShellDarkPreview() {
    WakeUpSamuraiTheme(darkTheme = true) {
        DebugScreen(
            onBack = {},
            onDismiss = {},
            themeMode = AppThemeMode.DARK,
            onCycleThemeMode = {},
            plasmaGlobeRes = R.drawable.plasma_globe_shell,
            isPlasmaPreview = true,
        )
    }
}

@Preview(name = "Debug reflections light", showBackground = true)
@Composable
private fun DebugScreenReflectionsLightPreview() {
    WakeUpSamuraiTheme(darkTheme = false) {
        DebugScreen(
            onBack = {},
            onDismiss = {},
            themeMode = AppThemeMode.LIGHT,
            onCycleThemeMode = {},
            plasmaGlobeRes = R.drawable.plasma_globe_reflections,
            isPlasmaPreview = true,
        )
    }
}

@Preview(
    name = "Debug reflections dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun DebugScreenReflectionsDarkPreview() {
    WakeUpSamuraiTheme(darkTheme = true) {
        DebugScreen(
            onBack = {},
            onDismiss = {},
            themeMode = AppThemeMode.DARK,
            onCycleThemeMode = {},
            plasmaGlobeRes = R.drawable.plasma_globe_reflections,
            isPlasmaPreview = true,
        )
    }
}
