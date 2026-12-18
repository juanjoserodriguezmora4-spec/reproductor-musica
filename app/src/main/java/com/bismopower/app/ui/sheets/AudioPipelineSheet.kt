package com.bismopower.app.ui.sheets

import android.media.AudioDeviceInfo
import android.media.AudioFormat as SysAudioFormat
import android.os.Build
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import com.bismopower.app.audio.EqSettings
import com.bismopower.app.audio.OutputInfo
import com.bismopower.app.audio.RoutedOutput
import com.bismopower.app.audio.RoutedTrack
import com.bismopower.app.audio.SpatialMode
import com.bismopower.app.audio.UsbDac
import com.bismopower.app.audio.isUsb
import com.bismopower.app.audio.normalizationGainDb
import com.bismopower.app.container
import com.bismopower.app.data.db.TrackEntity
import com.bismopower.app.library.AudioFormat
import com.bismopower.app.library.AudioQuality
import com.bismopower.app.ui.common.BI
import com.bismopower.app.ui.common.Corners
import com.bismopower.app.ui.common.glass
import com.bismopower.app.ui.theme.LocalBismo
import com.bismopower.app.ui.theme.T
import kotlinx.coroutines.delay
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val GoldStart = Color(0xFFF4D27A)
private val GoldEnd = Color(0xFFD9A441)
private val AmberWarn = Color(0xFFF5A524)
private val TabularSmall = T.small.copy(fontFeatureSettings = "tnum")
private val TabularTiny = T.tiny.copy(fontFeatureSettings = "tnum")

/**
 * Modal completo "Audio Pipeline" (Ruta de la señal en vivo, del decodificador a la salida).
 * Se abre desde el reproductor (botón de audífonos, barra de salida o menú ⋯).
 */
@Composable
internal fun ColumnScope.AudioPipelineSheet(
    sheet: Sheet.AudioPipeline,
    controller: SheetController,
) {
    val c = LocalBismo.current
    val app = LocalContext.current.container
    val dac by app.outputs.dac.collectAsStateWithLifecycle()
    val out by app.audioEffects.output.collectAsStateWithLifecycle()

    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Audio Pipeline", style = T.h2, color = c.text)
                if (out != null) {
                    Spacer(Modifier.width(8.dp))
                    LivePill()
                }
            }
            Text("Ruta de la señal en vivo · Del archivo a la salida", style = T.tiny, color = c.muted)
        }
        if (dac != null) {
            SmallActionPill("DAC USB") { controller.open(Sheet.DacDetails) }
        }
        if (sheet.onOpenQualitySettings != null) {
            Spacer(Modifier.width(6.dp))
            SmallActionPill("Ajustes") {
                controller.close()
                sheet.onOpenQualitySettings.invoke()
            }
        }
    }

    val maxH = (LocalConfiguration.current.screenHeightDp * 0.76f).dp
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = maxH)
            .verticalScroll(rememberScrollState()),
    ) {
        AudioPipelineDiagram(collapsible = false)
        Spacer(Modifier.height(6.dp))
    }
}

/**
 * Panel "Audio Pipeline" integrado dentro de la tarjeta "Calidad" de la pantalla del ecualizador.
 * Muestra siempre la Cabecera de Fidelidad y despliega debajo los 5 nodos de la señal en vivo.
 */
@Composable
fun AudioPipelineInline() {
    val c = LocalBismo.current
    val app = LocalContext.current.container
    val sheets = LocalSheets.current
    val dac by app.outputs.dac.collectAsStateWithLifecycle()
    var expanded by rememberSaveable { mutableStateOf(true) }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "AUDIO PIPELINE · RUTA DE LA SEÑAL",
                style = T.overline,
                color = c.muted,
                modifier = Modifier.weight(1f),
            )
            if (dac != null) {
                Text(
                    "Detalles DAC",
                    style = T.tiny.copy(fontWeight = FontWeight.SemiBold),
                    color = c.accent,
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { sheets.open(Sheet.DacDetails) }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            Row(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (expanded) "Ocultar nodos" else "Ver nodos",
                    style = T.tiny,
                    color = c.muted,
                )
                Spacer(Modifier.width(3.dp))
                Icon(
                    if (expanded) BI.Up else BI.Down,
                    contentDescription = null,
                    tint = c.muted,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        AudioPipelineDiagram(collapsible = true, expanded = expanded, onToggle = { expanded = !expanded })
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun AudioPipelineDiagram(
    collapsible: Boolean,
    expanded: Boolean = true,
    onToggle: (() -> Unit)? = null,
) {
    val app = LocalContext.current.container
    val eq by app.equalizer.state.collectAsStateWithLifecycle()
    val out by app.audioEffects.output.collectAsStateWithLifecycle()
    val decoder by app.audioEffects.decoderName.collectAsStateWithLifecycle()
    val dac by app.outputs.dac.collectAsStateWithLifecycle()
    val routed by RoutedOutput.state.collectAsStateWithLifecycle()
    val route by app.outputs.route.collectAsStateWithLifecycle()
    val fromSystem by app.outputs.routeFromSystem.collectAsStateWithLifecycle()
    val usbRoute by app.outputs.usbRoute.collectAsStateWithLifecycle()
    val activeDevice by app.outputs.activeDevice.collectAsStateWithLifecycle()
    val player by app.player.state.collectAsStateWithLifecycle()
    val tracks by app.library.tracks.collectAsStateWithLifecycle(initialValue = emptyList())
    val track = remember(tracks, player.currentId) { tracks.firstOrNull { it.id == player.currentId } }
    val normGainDb = liveSongGainDb()

    val snap =
        remember(track, eq, out, decoder, dac, routed, route, fromSystem, usbRoute, activeDevice, normGainDb) {
            buildSnapshot(
                track = track,
                eq = eq,
                out = out,
                decoder = decoder,
                dac = dac,
                routed = routed,
                routeText = route,
                fromSystem = fromSystem,
                usbRoute = usbRoute,
                device = activeDevice,
                normGainDb = normGainDb,
            )
        }

    Column(Modifier.fillMaxWidth()) {
        FidelityHeaderCard(
            snap = snap,
            onClick = if (collapsible) onToggle else null,
        )
        AnimatedVisibility(
            visible = !collapsible || expanded,
            enter = expandVertically(tween(220)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(180)) + fadeOut(tween(140)),
        ) {
            Column(Modifier.padding(top = 12.dp)) {
                snap.nodes.forEachIndexed { index, node ->
                    val nextColor = snap.nodes.getOrNull(index + 1)?.tone ?: node.tone
                    TimelineNodeRow(
                        node = node,
                        isFirst = index == 0,
                        isLast = index == snap.nodes.lastIndex,
                        nextTone = nextColor,
                    )
                }
                val c = LocalBismo.current
                Text(
                    "✓ confirmado por AudioTrack / Android · ≈ estimado cuando el sistema no lo expone",
                    style = T.tiny.copy(fontSize = 10.sp),
                    color = c.muted.copy(alpha = 0.72f),
                    modifier = Modifier.padding(start = 42.dp, top = 2.dp),
                )
            }
        }
    }
}

// ---------------------------------------------------------------- modelo de telemetría

private enum class NodeTone { GOLD, OK, ACCENT, WARN }

private data class PipelineSpec(
    val label: String,
    val value: String,
    val highlight: Boolean = false,
)

private data class PipelineNode(
    val title: String,
    val badge: String,
    val icon: ImageVector,
    val tone: NodeTone,
    val specs: List<PipelineSpec>,
)

private data class PipelineSnapshot(
    val score: Int,
    val title: String,
    val routeBadge: String,
    val routeIcon: ImageVector,
    val subtitle: String,
    val note: String,
    val headerTone: NodeTone,
    val nodes: List<PipelineNode>,
)

@OptIn(UnstableApi::class)
private fun buildSnapshot(
    track: TrackEntity?,
    eq: EqSettings,
    out: OutputInfo?,
    decoder: String?,
    dac: UsbDac?,
    routed: RoutedTrack?,
    routeText: String,
    fromSystem: Boolean,
    usbRoute: String?,
    device: AudioDeviceInfo?,
    normGainDb: Float?,
): PipelineSnapshot {
    val format = track?.format?.ifBlank { null } ?: "Audio"
    val fileKbps = track?.bitrate ?: 0
    val lossless = track != null && AudioFormat.isLossless(track.format, fileKbps)
    val quality =
        if (track != null) {
            AudioFormat.quality(track.format, fileKbps, track.bits, track.sampleRate)
        } else {
            AudioQuality.NONE
        }

    val sourceBits =
        when {
            track != null && track.bits > 0 -> track.bits
            out != null && out.sourceBits > 0 -> out.sourceBits
            lossless -> 16
            else -> 0
        }
    val inRate =
        when {
            track != null && track.sampleRate > 0 -> track.sampleRate
            out != null && out.sampleRate > 0 -> out.sampleRate
            routed != null && routed.sampleRate > 0 -> routed.sampleRate
            else -> 0
        }
    val channels =
        when {
            out != null && out.channels > 0 -> out.channels
            routed != null && routed.channels > 0 -> routed.channels
            else -> 2
        }

    // Frecuencia y formato finales enviados a AudioTrack.
    val trackOutRate =
        when {
            routed != null && fromSystem && routed.sampleRate > 0 -> routed.sampleRate
            out != null && out.sampleRate > 0 -> out.sampleRate
            else -> inRate
        }
    val finalEncodingText =
        when {
            routed != null && fromSystem -> sysEncodingLabel(routed.encoding)
            out != null -> media3EncodingLabel(out.outEncoding)
            eq.bitPerfect -> "PCM directo"
            eq.hiRes -> "Float32"
            else -> "PCM 16-bit"
        }

    // Ruta activa y dispositivo de hardware.
    val deviceType = device?.type
    val isUsb = usbRoute != null || device?.isUsb() == true
    val isBt =
        deviceType == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            deviceType == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            deviceType == 26 ||
            deviceType == 27
    val isWired =
        deviceType == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
            deviceType == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            deviceType == AudioDeviceInfo.TYPE_LINE_ANALOG ||
            deviceType == AudioDeviceInfo.TYPE_AUX_LINE

    val routeShort =
        when {
            isUsb -> "USB Audio"
            isBt -> "Bluetooth"
            isWired -> "Audífonos"
            else -> "Altavoz"
        }
    val routeIcon =
        when {
            isUsb -> BI.Chip
            isBt || isWired -> BI.Headphones
            else -> BI.Speaker
        }

    // Conversión de frecuencia o recorte de bits en la cadena.
    val pure = eq.bitPerfect && (out?.pure ?: true)
    val bitPerfectUsb = out?.bitPerfect == true
    val usbMixerResampled =
        isUsb &&
            out != null &&
            Build.VERSION.SDK_INT >= 34 &&
            (out.hiResPath || out.pure) &&
            out.mixerRate == null
    val internalResampled = inRate > 0 && trackOutRate > 0 && inRate != trackOutRate
    val resampled = internalResampled || usbMixerResampled

    val outFloatOrHigh =
        when {
            routed != null && fromSystem ->
                routed.encoding == SysAudioFormat.ENCODING_PCM_FLOAT ||
                    routed.encoding == SysAudioFormat.ENCODING_PCM_32BIT ||
                    routed.encoding == SysAudioFormat.ENCODING_PCM_24BIT_PACKED
            out != null -> out.hiResPath || out.outEncoding == C.ENCODING_PCM_FLOAT
            else -> eq.hiRes && !eq.bitPerfect
        }
    val truncatedBits = sourceBits > 16 && !outFloatOrHigh

    // Puntuación real de fidelidad (0 a 100) según la fuente y lo que ocurre en la ruta.
    var score =
        when {
            track == null && out == null -> 100
            lossless -> 100
            quality == AudioQuality.HQ -> 86
            fileKbps >= 160 -> 76
            fileKbps > 0 -> 64
            else -> 80
        }
    if (truncatedBits) score -= 14
    if (resampled) score -= 10
    if (isBt) score -= 16
    score = score.coerceIn(25, 100)

    val fidelityTitle =
        when {
            track == null && out == null -> "En espera de pista"
            bitPerfectUsb && lossless && !truncatedBits -> "Calidad Original"
            score >= 95 -> "Calidad Original"
            score >= 80 -> "Alta Fidelidad"
            else -> "Calidad Estándar"
        }

    val subtitle =
        when {
            bitPerfectUsb ->
                "Bit-perfect USB" + (out?.mixerRate?.let { " · ${fmtRate(it)}" } ?: "") + " (Android 14+)"
            isUsb && out?.mixerRate != null ->
                "Frecuencia nativa USB (${fmtRate(out.mixerRate)}) · Android 14+"
            else -> "Manejado por Android"
        }

    val note =
        when {
            track == null && out == null -> "Reproduce una canción para inspeccionar la señal en vivo"
            isBt -> "Bluetooth recodifica el audio inalámbrico"
            truncatedBits -> "Archivo de $sourceBits bits saliendo en 16 bits (activa Alta precisión)"
            resampled -> "Conversión de frecuencia activa hacia la salida"
            lossless && bitPerfectUsb -> "Flujo sin pérdida directo al DAC sin mezclador ni efectos"
            lossless -> "Flujo sin pérdida y sin remuestreo interno"
            else -> "Decodificación directa sin remuestreo interno"
        }

    val headerTone =
        when {
            score >= 95 && (quality == AudioQuality.HIRES || bitPerfectUsb) -> NodeTone.GOLD
            score >= 95 -> NodeTone.OK
            score >= 80 -> NodeTone.ACCENT
            else -> NodeTone.WARN
        }

    // ---------------- NODO 1: TRACK INFO ----------------
    val isRemote = track?.uri?.let { it.startsWith("http://") || it.startsWith("https://") } == true
    val effectivePcmBits =
        when {
            sourceBits > 0 -> sourceBits
            out?.decodedEncoding == C.ENCODING_PCM_FLOAT -> 32
            else -> 16
        }
    val pcmKbps = if (inRate > 0) (inRate.toLong() * channels * effectivePcmBits) / 1000L else 0L
    val numFmt = NumberFormat.getIntegerInstance(Locale.forLanguageTag("es"))
    val dataRateText =
        when {
            pcmKbps > 0 && fileKbps > 0 && !lossless -> "${numFmt.format(pcmKbps)} kbps PCM (${numFmt.format(fileKbps)} kbps archivo)"
            pcmKbps > 0 && fileKbps > 0 -> "${numFmt.format(pcmKbps)} kbps PCM · ${numFmt.format(fileKbps)} kbps"
            pcmKbps > 0 -> "${numFmt.format(pcmKbps)} kbps PCM"
            fileKbps > 0 -> "${numFmt.format(fileKbps)} kbps"
            else -> "—"
        }
    val bitDepthText =
        when {
            sourceBits > 0 -> "${sourceBits}-bit"
            track != null && !lossless -> "Con pérdida (${effectivePcmBits}-bit PCM)"
            else -> "—"
        }
    val trackBadge =
        when {
            quality == AudioQuality.HIRES -> "HI-RES"
            lossless -> "LOSSLESS"
            quality == AudioQuality.HQ -> "HQ"
            track != null -> format
            else -> "SIN PISTA"
        }
    val nodeTrack =
        PipelineNode(
            title = "TRACK INFO",
            badge = trackBadge,
            icon = BI.Disc,
            tone = if (quality == AudioQuality.HIRES) NodeTone.GOLD else if (lossless) NodeTone.OK else NodeTone.ACCENT,
            specs =
                listOf(
                    PipelineSpec("Origen", if (track == null) "—" else if (isRemote) "Streaming" else "Local"),
                    PipelineSpec("Formato", if (track == null) "—" else format, highlight = lossless),
                    PipelineSpec("Profundidad de bits", bitDepthText),
                    PipelineSpec("Sample Rate", if (inRate > 0) fmtRate(inRate) else "—"),
                    PipelineSpec("Data Rate PCM", dataRateText),
                    PipelineSpec("Canales", channelsLabel(channels)),
                ),
        )

    // ---------------- NODO 2: DECODER ----------------
    val codecLabel =
        decoder
            ?: track?.format?.takeIf { it.isNotBlank() }?.let { inferredDecoder(it) }
            ?: "En espera"
    val decodedOutText =
        when {
            out != null -> media3EncodingLabel(out.decodedEncoding)
            eq.hiRes && !eq.bitPerfect -> "Float32"
            else -> "PCM 16-bit"
        }
    val nodeDecoder =
        PipelineNode(
            title = "DECODER",
            badge = if (out?.decodedEncoding == C.ENCODING_PCM_FLOAT) "FLOAT32" else "MEDIACODEC",
            icon = BI.Chip,
            tone = if (truncatedBits) NodeTone.WARN else NodeTone.ACCENT,
            specs =
                listOf(
                    PipelineSpec("Códec activo", codecLabel, highlight = decoder != null),
                    PipelineSpec("Formato de salida", decodedOutText),
                ),
        )

    // ---------------- NODO 3: RESAMPLER ----------------
    val displayOutRate = out?.mixerRate ?: trackOutRate
    val ratePairText =
        if (inRate > 0 && displayOutRate > 0) {
            "${fmtRate(inRate)} → ${fmtRate(displayOutRate)}"
        } else {
            "—"
        }
    val resamplerType =
        when {
            inRate <= 0 -> "—"
            internalResampled -> "Interno"
            usbMixerResampled -> "Android AudioFlinger"
            else -> "None"
        }
    val passthroughText =
        when {
            bitPerfectUsb -> "Bit-perfect USB (1:1)"
            !resampled && inRate > 0 -> "Activo (sin conversión interna)"
            resampled -> "Remuestreado por el sistema"
            else -> "—"
        }
    val nodeResampler =
        PipelineNode(
            title = "RESAMPLER",
            badge = if (!resampled) "PASSTHROUGH" else "ACTIVO",
            icon = BI.Retry,
            tone = if (!resampled) NodeTone.OK else NodeTone.WARN,
            specs =
                listOf(
                    PipelineSpec("Tasa E/S", ratePairText, highlight = !resampled && inRate > 0),
                    PipelineSpec("Tipo", resamplerType),
                    PipelineSpec("Passthrough", passthroughText),
                ),
        )

    // ---------------- NODO 4: DSP ----------------
    val dspFormat =
        when {
            pure -> "Bypass (sin tocar muestras)"
            (out?.hiResPath ?: eq.hiRes) -> "Float32 (filtros 64-bit)"
            else -> "Float32 → PCM 16-bit (Dither)"
        }
    val dspRate = if (out != null && out.sampleRate > 0) fmtRate(out.sampleRate) else if (inRate > 0) fmtRate(inRate) else "—"
    val normText =
        when {
            pure -> "En pausa (Bit-perfect)"
            !eq.normalize -> "Desactivada"
            normGainDb != null -> "Activa (${fmtSignedDb(normGainDb)} dB · −16 LUFS)"
            else -> "Activa (−16 LUFS)"
        }
    val spatialMode = SpatialMode.of(eq.spatial)
    val eqPresetText =
        when {
            pure -> "En pausa (Bit-perfect)"
            !eq.enabled -> "Desactivado"
            eq.compareOff -> "${eq.profile} (A/B plano)"
            else -> eq.profile + if (spatialMode != SpatialMode.OFF) " · 3D ${spatialMode.label}" else ""
        }
    val bufferText =
        if (routed != null && routed.bufferFrames > 0 && routed.sampleRate > 0) {
            val ms = (routed.bufferFrames * 1000L) / routed.sampleRate
            "${numFmt.format(routed.bufferFrames)} frames ($ms ms)"
        } else {
            "Automático (AudioTrack)"
        }
    val outputApiText = if (bitPerfectUsb) "AudioTrack (Bit-perfect)" else "AudioTrack"

    val nodeDsp =
        PipelineNode(
            title = "DSP",
            badge = if (pure) "BYPASS" else if (out?.hiResPath ?: eq.hiRes) "FLOAT32" else "16-BIT",
            icon = BI.Sliders,
            tone = if (pure) NodeTone.GOLD else NodeTone.ACCENT,
            specs =
                listOf(
                    PipelineSpec("Formato PCM", dspFormat),
                    PipelineSpec("Sample Rate", dspRate),
                    PipelineSpec("Ganancia / Normalización", normText, highlight = !pure && eq.normalize),
                    PipelineSpec("Perfil EQ activo", eqPresetText, highlight = !pure && eq.enabled),
                    PipelineSpec("Tamaño de Buffer", bufferText),
                    PipelineSpec("Output API", outputApiText),
                ),
        )

    // ---------------- NODO 5: OUTPUT DEVICE ----------------
    val rawProductName = device?.productName?.toString()?.trim().orEmpty()
    val hardwareName =
        when {
            isUsb && dac != null -> rawProductName.ifEmpty { dac.name }
            rawProductName.isNotEmpty() && !rawProductName.equals(Build.MODEL, ignoreCase = true) -> rawProductName
            !isUsb && !isBt && !isWired -> "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL} (Altavoz)"
            rawProductName.isNotEmpty() -> rawProductName
            routeText.isNotBlank() -> routeText
            else -> "Altavoz integrado"
        }
    val routeDetail =
        when {
            isUsb -> "USB"
            isBt -> "Bluetooth A2DP / BLE"
            isWired -> "Cable analógico (3,5 mm / USB-C)"
            else -> "Altavoz interno"
        }
    val verifyMark = if (routed != null && fromSystem) "✓ " else if (out != null) "≈ " else ""
    val finalOutFormat =
        if (trackOutRate > 0) {
            "$verifyMark$finalEncodingText / ${fmtRate(trackOutRate)} / ${channelsLabel(routed?.channels ?: channels)}"
        } else {
            "$finalEncodingText / ${channelsLabel(channels)}"
        }
    val outBadge =
        when {
            bitPerfectUsb -> "✓ BIT-PERFECT"
            routed != null && fromSystem -> "✓ VERIFICADO"
            out != null -> "≈ ESTIMADO"
            else -> routeShort.uppercase()
        }
    val nodeOutput =
        PipelineNode(
            title = "OUTPUT DEVICE",
            badge = outBadge,
            icon = routeIcon,
            tone =
                when {
                    bitPerfectUsb -> NodeTone.GOLD
                    isBt -> NodeTone.WARN
                    routed != null && fromSystem -> NodeTone.OK
                    else -> NodeTone.ACCENT
                },
            specs =
                listOf(
                    PipelineSpec("Hardware", hardwareName, highlight = isUsb),
                    PipelineSpec("Ruta", routeDetail),
                    PipelineSpec("Formato AudioTrack", finalOutFormat, highlight = bitPerfectUsb || (routed != null && fromSystem)),
                ),
        )

    return PipelineSnapshot(
        score = score,
        title = fidelityTitle,
        routeBadge = routeShort,
        routeIcon = routeIcon,
        subtitle = subtitle,
        note = note,
        headerTone = headerTone,
        nodes = listOf(nodeTrack, nodeDecoder, nodeResampler, nodeDsp, nodeOutput),
    )
}

// ---------------------------------------------------------------- componentes visuales

@Composable
private fun FidelityHeaderCard(
    snap: PipelineSnapshot,
    onClick: (() -> Unit)? = null,
) {
    val c = LocalBismo.current
    val toneColor = colorFor(snap.headerTone)
    val animatedScore by animateFloatAsState(
        targetValue = snap.score.toFloat(),
        animationSpec = tween(520, easing = FastOutSlowInEasing),
        label = "fidelityScore",
    )

    Row(
        Modifier
            .fillMaxWidth()
            .glass(Corners.card, strong = true, shadow = false)
            .background(
                Brush.horizontalGradient(
                    0f to toneColor.copy(alpha = if (c.dark) 0.16f else 0.12f),
                    0.65f to Color.Transparent,
                ),
                Corners.card,
            ).then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Indicador circular de puntuación (0..100).
        Box(
            Modifier.size(62.dp),
            contentAlignment = Alignment.Center,
        ) {
            val trackRing = c.track
            val isGold = snap.headerTone == NodeTone.GOLD
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 5.5.dp.toPx()
                val inset = stroke / 2f
                val arcSize = Size(size.width - stroke, size.height - stroke)
                drawArc(
                    color = trackRing,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke),
                )
                val sweep = (animatedScore / 100f).coerceIn(0f, 1f) * 360f
                if (isGold) {
                    drawArc(
                        brush = Brush.linearGradient(listOf(GoldStart, GoldEnd)),
                        startAngle = -90f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                } else {
                    drawArc(
                        color = toneColor,
                        startAngle = -90f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "${animatedScore.roundToInt()}",
                    style = T.title.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                    color = if (snap.headerTone == NodeTone.GOLD && c.dark) GoldStart else c.text,
                )
                Text(
                    "/ 100",
                    style = TabularTiny.copy(fontSize = 9.5.sp),
                    color = c.muted,
                )
            }
        }

        Spacer(Modifier.width(14.dp))

        Column(Modifier.weight(1f)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    snap.title,
                    style = T.h2,
                    color = c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                RoutePill(snap.routeIcon, snap.routeBadge, toneColor)
            }
            Spacer(Modifier.height(3.dp))
            Text(
                snap.subtitle,
                style = T.small.copy(fontWeight = FontWeight.SemiBold),
                color = toneColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                snap.note,
                style = T.tiny,
                color = c.muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RoutePill(
    icon: ImageVector,
    label: String,
    tint: Color,
) {
    Row(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(tint.copy(alpha = 0.14f))
            .border(1.dp, tint.copy(alpha = 0.42f), RoundedCornerShape(999.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(12.dp))
        Spacer(Modifier.width(4.dp))
        Text(
            label,
            style = T.tiny.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold),
            color = tint,
            maxLines = 1,
        )
    }
}

@Composable
private fun TimelineNodeRow(
    node: PipelineNode,
    isFirst: Boolean,
    isLast: Boolean,
    nextTone: NodeTone,
) {
    val c = LocalBismo.current
    val toneColor = colorFor(node.tone)
    val nextColor = colorFor(nextTone)
    val bottomGap = if (isLast) 4.dp else 10.dp

    Row(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                val cx = 16.dp.toPx()
                val stroke = 2.dp.toPx()
                val nodeTop = 4.dp.toPx()
                val nodeBottom = 36.dp.toPx()
                if (!isFirst) {
                    drawLine(
                        color = toneColor.copy(alpha = 0.55f),
                        start = Offset(cx, 0f),
                        end = Offset(cx, nodeTop),
                        strokeWidth = stroke,
                    )
                }
                if (!isLast && size.height > nodeBottom) {
                    drawLine(
                        brush =
                            Brush.verticalGradient(
                                colors = listOf(toneColor.copy(alpha = 0.65f), nextColor.copy(alpha = 0.55f)),
                                startY = nodeBottom,
                                endY = size.height,
                            ),
                        start = Offset(cx, nodeBottom),
                        end = Offset(cx, size.height),
                        strokeWidth = stroke,
                    )
                }
            }.padding(bottom = bottomGap),
        verticalAlignment = Alignment.Top,
    ) {
        // Nodo circular con ícono en la columna de la línea de tiempo.
        Box(
            Modifier
                .padding(top = 4.dp)
                .size(32.dp)
                .clip(CircleShape)
                .background(toneColor.copy(alpha = if (c.dark) 0.18f else 0.14f))
                .border(1.4.dp, toneColor.copy(alpha = 0.65f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(node.icon, contentDescription = node.title, tint = toneColor, modifier = Modifier.size(16.dp))
        }

        Spacer(Modifier.width(10.dp))

        // Tarjeta de datos del nodo.
        Column(
            Modifier
                .weight(1f)
                .glass(Corners.button, strong = false, shadow = false)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    node.title,
                    style = T.overline.copy(letterSpacing = 1.sp),
                    color = toneColor,
                    modifier = Modifier.weight(1f),
                )
                NodeBadge(node.badge, node.tone, toneColor)
            }
            node.specs.forEach { spec ->
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        spec.label,
                        style = T.tiny,
                        color = c.muted,
                        modifier = Modifier.width(116.dp),
                    )
                    Text(
                        spec.value,
                        style =
                            if (spec.highlight) {
                                TabularSmall.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            } else {
                                TabularSmall.copy(fontSize = 12.sp)
                            },
                        color = if (spec.highlight) c.text else c.text.copy(alpha = 0.9f),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun NodeBadge(
    text: String,
    tone: NodeTone,
    toneColor: Color,
) {
    val isGold = tone == NodeTone.GOLD
    val shape = RoundedCornerShape(6.dp)
    val mod =
        if (isGold) {
            Modifier.background(Brush.linearGradient(listOf(GoldStart, GoldEnd)), shape)
        } else {
            Modifier
                .background(toneColor.copy(alpha = 0.14f), shape)
                .border(1.dp, toneColor.copy(alpha = 0.35f), shape)
        }
    Text(
        text,
        style = T.tiny.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp),
        color = if (isGold) Color(0xFF2A1D00) else toneColor,
        maxLines = 1,
        modifier = mod.padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
private fun LivePill() {
    val c = LocalBismo.current
    Row(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(c.ok.copy(alpha = 0.15f))
            .padding(horizontal = 7.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(c.ok),
        )
        Spacer(Modifier.width(4.dp))
        Text("EN VIVO", style = T.tiny.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold), color = c.ok)
    }
}

@Composable
private fun SmallActionPill(
    label: String,
    onClick: () -> Unit,
) {
    val c = LocalBismo.current
    Text(
        label,
        style = T.tiny.copy(fontWeight = FontWeight.SemiBold),
        color = c.accent,
        modifier =
            Modifier
                .glass(RoundedCornerShape(10.dp), strong = true, shadow = false)
                .clickable { onClick() }
                .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

@Composable
private fun colorFor(tone: NodeTone): Color {
    val c = LocalBismo.current
    return when (tone) {
        NodeTone.GOLD -> if (c.dark) GoldStart else Color(0xFFB77908)
        NodeTone.OK -> c.ok
        NodeTone.ACCENT -> c.accent
        NodeTone.WARN -> AmberWarn
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun liveSongGainDb(): Float? {
    val effects = LocalContext.current.container.audioEffects
    var gain by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(effects) {
        while (true) {
            val loudness = effects.currentTrackId?.let { effects.loudnessOf(it) }
            gain = loudness?.takeIf { it.valid }?.let { normalizationGainDb(it) }
            delay(1000)
        }
    }
    return gain
}

// ---------------------------------------------------------------- formateadores

private fun fmtRate(hz: Int): String =
    if (hz <= 0) "—" else if (hz % 1000 == 0) "${hz / 1000} kHz" else String.format(Locale.US, "%.1f kHz", hz / 1000f).replace('.', ',')

private fun fmtSignedDb(db: Float): String {
    if (abs(db) < 0.05f) return "0,0"
    val sign = if (db > 0f) "+" else "−"
    return sign + String.format(Locale.US, "%.1f", abs(db)).replace('.', ',')
}

private fun channelsLabel(ch: Int): String =
    when (ch) {
        1 -> "Mono (1 ch)"
        2 -> "Estéreo (2 ch)"
        else -> "$ch canales"
    }

@OptIn(UnstableApi::class)
private fun media3EncodingLabel(encoding: Int): String =
    when (encoding) {
        C.ENCODING_PCM_FLOAT -> "Float32"
        C.ENCODING_PCM_32BIT -> "PCM 32-bit"
        C.ENCODING_PCM_24BIT -> "PCM 24-bit"
        C.ENCODING_PCM_16BIT -> "PCM 16-bit"
        C.ENCODING_PCM_8BIT -> "PCM 8-bit"
        else -> "PCM"
    }

private fun sysEncodingLabel(encoding: Int): String =
    when (encoding) {
        SysAudioFormat.ENCODING_PCM_FLOAT -> "Float32"
        SysAudioFormat.ENCODING_PCM_32BIT -> "PCM 32-bit"
        SysAudioFormat.ENCODING_PCM_24BIT_PACKED -> "PCM 24-bit"
        SysAudioFormat.ENCODING_PCM_16BIT -> "PCM 16-bit"
        SysAudioFormat.ENCODING_PCM_8BIT -> "PCM 8-bit"
        else -> "PCM"
    }

private fun inferredDecoder(format: String): String =
    when (format.uppercase()) {
        "FLAC" -> "c2.android.flac.decoder"
        "MP3" -> "c2.android.mp3.decoder"
        "AAC", "M4A" -> "c2.android.aac.decoder"
        "ALAC" -> "c2.android.alac.decoder"
        "OPUS" -> "c2.android.opus.decoder"
        "OGG" -> "c2.android.vorbis.decoder"
        "WAV", "AIFF" -> "PCM directo (WAV)"
        else -> "MediaCodec ($format)"
    }
