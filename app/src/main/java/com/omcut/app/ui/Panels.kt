@file:OptIn(ExperimentalMaterial3Api::class)

package com.omcut.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.omcut.app.editor.AnimPlacement
import com.omcut.app.editor.AnimType
import com.omcut.app.editor.AspectOption
import com.omcut.app.editor.BitrateOption
import com.omcut.app.editor.CodecOption
import com.omcut.app.editor.ExportUi
import com.omcut.app.editor.OmCutViewModel
import com.omcut.app.editor.ProjectState
import com.omcut.app.editor.ResolutionOption
import com.omcut.app.editor.SourceState
import com.omcut.app.editor.ZoomMode
import com.omcut.app.export.ExportPlanner
import com.omcut.app.utils.f1
import com.omcut.app.utils.f2
import com.omcut.app.utils.formatTime
import com.omcut.app.utils.percent
import kotlin.math.roundToInt

private enum class TrimTab(val label: String) {
    TRIM("Trim"), SPEED("Speed"), ROTATE("Rotate"), CROP("Crop"), VOLUME("Volume"), ZOOM("Zoom")
}

// ------------------------------------------------------------------------------------ Trim tools

@Composable
fun TrimPanel(vm: OmCutViewModel, project: ProjectState, source: SourceState) {
    var tab by rememberSaveable { mutableStateOf(TrimTab.TRIM) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ChipRow(TrimTab.values().toList(), tab, { it.label }, { tab = it })
        when (tab) {
            TrimTab.TRIM -> {
                val total = source.info.durationMs.toFloat().coerceAtLeast(1f)
                var range by remember(project.trimStartMs, project.trimEndMs) {
                    mutableStateOf(project.trimStartMs.toFloat()..project.trimEndMs.toFloat())
                }
                SectionCard("Trim") {
                    Text(
                        "${formatTime(range.start.toLong())}  -  ${formatTime(range.endInclusive.toLong())}",
                        color = MaterialTheme.colorScheme.primary
                    )
                    RangeSlider(
                        value = range,
                        onValueChange = { range = it },
                        valueRange = 0f..total,
                        onValueChangeFinished = {
                            vm.setTrim(range.start.toLong(), range.endInclusive.toLong())
                        }
                    )
                }
                SectionCard("Split") {
                    Text(
                        "Move the playhead, then split. Select a part by playing it and delete it if you don't want it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.splitAtPlayhead() }) { Text("Split here") }
                        OutlinedButton(onClick = { vm.deletePartAtPlayhead() }) { Text("Delete part") }
                        TextButton(onClick = { vm.resetCuts() }) { Text("Reset") }
                    }
                    project.segments().forEachIndexed { i, s ->
                        Text(
                            "Part ${i + 1}:  ${formatTime(s.startMs)} - ${formatTime(s.endMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            TrimTab.SPEED -> SectionCard("Speed (0.25x - 4x)") {
                LabeledSlider(
                    label = "Speed",
                    value = project.speed,
                    range = 0.25f..4f,
                    valueText = "${f2(project.speed)}x",
                    onChange = { v -> vm.update { p -> p.copy(speed = (v * 20f).roundToInt() / 20f) } }
                )
                ChipRow(
                    items = listOf(0.25f, 0.5f, 1f, 1.5f, 2f, 3f, 4f),
                    selected = project.speed,
                    label = { "${f2(it)}x" },
                    onSelect = { s -> vm.update { p -> p.copy(speed = s) } }
                )
            }
            TrimTab.ROTATE -> SectionCard("Rotate") {
                Text("Current rotation: ${project.rotation}\u00B0", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = { vm.update { p -> p.copy(rotation = (p.rotation + 90) % 360) } }) {
                    Text("Rotate 90\u00B0")
                }
            }
            TrimTab.CROP -> SectionCard("Crop / aspect ratio") {
                ChipRow(
                    items = AspectOption.values().toList(),
                    selected = project.aspect,
                    label = { it.label },
                    onSelect = { a -> vm.update { p -> p.copy(aspect = a) } }
                )
                Text(
                    "The video is centre-cropped to the chosen ratio.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TrimTab.VOLUME -> SectionCard("Volume") {
                LabeledSlider(
                    label = "Original audio",
                    value = project.audio.originalVolume,
                    range = 0f..2f,
                    valueText = percent(project.audio.originalVolume),
                    onChange = { v -> vm.update { p -> p.copy(audio = p.audio.copy(originalVolume = v)) } }
                )
                Text(
                    "The preview plays at up to 100%; the export applies the full value.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TrimTab.ZOOM -> SectionCard("Zoom animation") {
                ChipRow(
                    items = ZoomMode.values().toList(),
                    selected = project.zoomMode,
                    label = { it.label },
                    onSelect = { m -> vm.update { p -> p.copy(zoomMode = m) } }
                )
                LabeledSlider(
                    label = "Amount",
                    value = project.zoomAmount,
                    range = 1.1f..2.5f,
                    valueText = "${f2(project.zoomAmount)}x",
                    enabled = project.zoomMode != ZoomMode.NONE,
                    onChange = { v -> vm.update { p -> p.copy(zoomAmount = v) } }
                )
            }
        }
    }
}

// ------------------------------------------------------------------------------------ Effects

@Composable
private fun EffectCard(
    title: String,
    subtitle: String,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = enabled, onCheckedChange = onToggle)
            }
            if (enabled) content()
        }
    }
}

@Composable
fun EffectsPanel(vm: OmCutViewModel, project: ProjectState) {
    val e = project.effects
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        EffectCard("Glow", "Bright-area bloom", e.glowOn, { on ->
            vm.update { p -> p.copy(effects = p.effects.copy(glowOn = on)) }
        }) {
            LabeledSlider("Intensity", e.glowIntensity, 0f..1f, percent(e.glowIntensity), onChange = { v ->
                vm.update { p -> p.copy(effects = p.effects.copy(glowIntensity = v)) }
            })
        }
        EffectCard("Shaky glitch", "Shake, RGB split and slice displacement", e.glitchOn, { on ->
            vm.update { p -> p.copy(effects = p.effects.copy(glitchOn = on)) }
        }) {
            LabeledSlider("Intensity", e.glitchIntensity, 0f..1f, percent(e.glitchIntensity), onChange = { v ->
                vm.update { p -> p.copy(effects = p.effects.copy(glitchIntensity = v)) }
            })
        }
        EffectCard("Terror strobe", "Normal / dark / red flashes", e.strobeOn, { on ->
            vm.update { p -> p.copy(effects = p.effects.copy(strobeOn = on)) }
        }) {
            LabeledSlider("Intensity", e.strobeIntensity, 0f..1f, percent(e.strobeIntensity), onChange = { v ->
                vm.update { p -> p.copy(effects = p.effects.copy(strobeIntensity = v)) }
            })
            LabeledSlider("Flash speed", e.strobeSpeed, 1f..15f, "${f1(e.strobeSpeed)} /s", onChange = { v ->
                vm.update { p -> p.copy(effects = p.effects.copy(strobeSpeed = v)) }
            })
        }
    }
}

// ------------------------------------------------------------------------------------ Filter

@Composable
fun FilterPanel(vm: OmCutViewModel, project: ProjectState) {
    val f = project.filter
    EffectCard("HDR cinematic", "Local contrast, deep shadows, rich colour, sharp detail", f.hdrOn, { on ->
        vm.update { p -> p.copy(filter = p.filter.copy(hdrOn = on)) }
    }) {
        LabeledSlider("HDR strength", f.strength, 0f..1f, percent(f.strength), onChange = { v ->
            vm.update { p -> p.copy(filter = p.filter.copy(strength = v)) }
        })
        LabeledSlider("Sharpness", f.sharpness, 0f..1f, percent(f.sharpness), onChange = { v ->
            vm.update { p -> p.copy(filter = p.filter.copy(sharpness = v)) }
        })
    }
}

// ------------------------------------------------------------------------------------ Animation

@Composable
fun AnimationPanel(vm: OmCutViewModel, project: ProjectState) {
    val a = project.animation
    EffectCard("Clip animation", "Plays on the first or last seconds of the video", a.enabled, { on ->
        vm.update { p -> p.copy(animation = p.animation.copy(enabled = on)) }
    }) {
        ChipRow(
            items = AnimType.values().toList(),
            selected = a.type,
            label = { it.label },
            onSelect = { t ->
                vm.update { p ->
                    p.copy(
                        animation = p.animation.copy(
                            type = t,
                            placement = if (t == AnimType.FADE_OUT) AnimPlacement.END else AnimPlacement.START
                        )
                    )
                }
            }
        )
        ChipRow(
            items = AnimPlacement.values().toList(),
            selected = a.placement,
            label = { it.label },
            onSelect = { pl -> vm.update { p -> p.copy(animation = p.animation.copy(placement = pl)) } }
        )
        LabeledSlider("Duration", a.durationSec, 0.2f..2f, "${f1(a.durationSec)}s", onChange = { v ->
            vm.update { p -> p.copy(animation = p.animation.copy(durationSec = (v * 10f).roundToInt() / 10f)) }
        })
        if (a.type == AnimType.INK_DROP_IN) {
            LabeledSlider("Ink origin X", a.inkX, 0f..1f, percent(a.inkX), onChange = { v ->
                vm.update { p -> p.copy(animation = p.animation.copy(inkX = v)) }
            })
            LabeledSlider("Ink origin Y", a.inkY, 0f..1f, percent(a.inkY), onChange = { v ->
                vm.update { p -> p.copy(animation = p.animation.copy(inkY = v)) }
            })
        }
        Text(
            "Scrub to the start (or end) of the video to preview the animation.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// ------------------------------------------------------------------------------------ Audio

@Composable
fun AudioPanel(
    vm: OmCutViewModel,
    project: ProjectState,
    exportUi: ExportUi,
    onPickMusic: () -> Unit,
    onPickVideoForAudio: () -> Unit,
    onOpen: (ExportUi.Done) -> Unit,
    onShare: (ExportUi.Done) -> Unit
) {
    val a = project.audio
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionCard("Background music") {
            if (a.musicUri == null) {
                Button(onClick = onPickMusic) { Text("Add music from storage") }
            } else {
                Text(a.musicName ?: "Music", color = MaterialTheme.colorScheme.primary)
                val maxOffset = (a.musicDurationMs / 1000f - 1f).coerceAtLeast(1f)
                LabeledSlider("Start offset in track", a.musicOffsetSec, 0f..maxOffset, "${f1(a.musicOffsetSec)}s", onChange = { v ->
                    vm.update { p -> p.copy(audio = p.audio.copy(musicOffsetSec = v)) }
                })
                LabeledSlider("Music volume", a.musicVolume, 0f..1f, percent(a.musicVolume), onChange = { v ->
                    vm.update { p -> p.copy(audio = p.audio.copy(musicVolume = v)) }
                })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onPickMusic) { Text("Change") }
                    TextButton(onClick = { vm.removeMusic() }) { Text("Remove") }
                }
            }
            LabeledSlider("Original audio volume", a.originalVolume, 0f..2f, percent(a.originalVolume), onChange = { v ->
                vm.update { p -> p.copy(audio = p.audio.copy(originalVolume = v)) }
            })
        }
        SectionCard("Extract audio") {
            Text(
                "Saves the soundtrack of a video as an M4A (AAC) file in Music/OMCut.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.extractAudioFromCurrent() }) { Text("Current video") }
                OutlinedButton(onClick = onPickVideoForAudio) { Text("Another video") }
            }
        }
        ExportStatus(vm, exportUi, onOpen, onShare)
    }
}

// ------------------------------------------------------------------------------------ Overlay

@Composable
fun OverlayPanel(vm: OmCutViewModel, project: ProjectState, onPick: () -> Unit) {
    val o = project.overlay
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (o == null) {
            SectionCard("Overlay") {
                Text(
                    "Add a PNG (transparency supported), JPG or video on top of your clip.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(onClick = onPick) { Text("Add image or video") }
            }
        } else {
            val total = (project.outputDurationMs() / 1000f).coerceAtLeast(1f)
            var window by remember(o.startSec, o.endSec) {
                mutableStateOf(o.startSec.coerceIn(0f, total)..o.endSec.coerceIn(0f, total))
            }
            SectionCard("Overlay: ${o.name}") {
                LabeledSlider("Position X", o.x, 0f..1f, percent(o.x), onChange = { v ->
                    vm.update { p -> p.copy(overlay = p.overlay?.copy(x = v)) }
                })
                LabeledSlider("Position Y", o.y, 0f..1f, percent(o.y), onChange = { v ->
                    vm.update { p -> p.copy(overlay = p.overlay?.copy(y = v)) }
                })
                LabeledSlider("Scale", o.scale, 0.05f..1f, percent(o.scale), onChange = { v ->
                    vm.update { p -> p.copy(overlay = p.overlay?.copy(scale = v)) }
                })
                LabeledSlider("Opacity", o.opacity, 0f..1f, percent(o.opacity), onChange = { v ->
                    vm.update { p -> p.copy(overlay = p.overlay?.copy(opacity = v)) }
                })
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Visible from / to", color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "${f1(window.start)}s - ${f1(window.endInclusive)}s",
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                RangeSlider(
                    value = window,
                    onValueChange = { window = it },
                    valueRange = 0f..total,
                    onValueChangeFinished = {
                        vm.update { p -> p.copy(overlay = p.overlay?.copy(startSec = window.start, endSec = window.endInclusive)) }
                    }
                )
                if (o.isVideo) {
                    Text(
                        "Video overlays are shown as a still frame in the preview and play fully in the export.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onPick) { Text("Change") }
                    TextButton(onClick = { vm.removeOverlay() }) { Text("Remove") }
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------ Export

@Composable
fun ExportPanel(
    vm: OmCutViewModel,
    project: ProjectState,
    source: SourceState,
    exportUi: ExportUi,
    onOpen: (ExportUi.Done) -> Unit,
    onShare: (ExportUi.Done) -> Unit
) {
    val ex = project.export
    val size = ExportPlanner.fitSize(source.info, project.rotation, project.aspect, ex.resolution.shortSide)
    val mbps = ExportPlanner.bitrate(size, ex) / 1_000_000f
    val running = exportUi is ExportUi.Running
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionCard("Export settings") {
            Text("Resolution", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ChipRow(ResolutionOption.values().toList(), ex.resolution, { it.label }, { r ->
                vm.update { p -> p.copy(export = p.export.copy(resolution = r)) }
            })
            Text("Frame rate", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ChipRow(listOf(30, 60), ex.fps, { "$it fps" }, { f ->
                vm.update { p -> p.copy(export = p.export.copy(fps = f)) }
            })
            Text("Bitrate", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ChipRow(BitrateOption.values().toList(), ex.bitrate, { it.label }, { b ->
                vm.update { p -> p.copy(export = p.export.copy(bitrate = b)) }
            })
            Text("Codec", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ChipRow(CodecOption.values().toList(), ex.codec, { it.label }, { c ->
                vm.update { p -> p.copy(export = p.export.copy(codec = c)) }
            })
            Text(
                "Output: ${size.width} x ${size.height}, about ${f1(mbps)} Mbps. " +
                    "Frame rate is capped at the source frame rate (60 fps keeps a 60 fps source as is).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Button(onClick = { vm.startExport() }, enabled = !running, modifier = Modifier.fillMaxWidth()) {
            Text("Export video")
        }
        ExportStatus(vm, exportUi, onOpen, onShare)
    }
}

/** Progress bar with cancel, or the result with Open / Share buttons. */
@Composable
fun ExportStatus(
    vm: OmCutViewModel,
    ui: ExportUi,
    onOpen: (ExportUi.Done) -> Unit,
    onShare: (ExportUi.Done) -> Unit
) {
    when (ui) {
        ExportUi.Idle -> Unit
        is ExportUi.Running -> SectionCard(ui.label) {
            LinearProgressIndicator(progress = { ui.progress / 100f }, modifier = Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${ui.progress}%", color = MaterialTheme.colorScheme.primary)
                OutlinedButton(onClick = { vm.cancelOperation() }) { Text("Cancel") }
            }
        }
        is ExportUi.Done -> SectionCard("Done") {
            Text(ui.message, color = MaterialTheme.colorScheme.primary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onOpen(ui) }) { Text("Open") }
                OutlinedButton(onClick = { onShare(ui) }) { Text("Share") }
                TextButton(onClick = { vm.dismissExportResult() }) { Text("Dismiss") }
            }
        }
        is ExportUi.Failed -> SectionCard("Something went wrong") {
            Text(ui.message, color = MaterialTheme.colorScheme.error)
            TextButton(onClick = { vm.dismissExportResult() }) { Text("Dismiss") }
        }
    }
}
