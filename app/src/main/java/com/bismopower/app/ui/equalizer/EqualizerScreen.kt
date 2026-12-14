package com.bismopower.app.ui.equalizer

import com.bismopower.app.audio.normalizationGainDb
import com.bismopower.app.audio.UsbDac
import com.bismopower.app.audio.OutputInfo
import androidx.media3.common.C
import androidx.compose.ui.text.style.TextOverflow
import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bismopower.app.audio.BiquadCoefs
import com.bismopower.app.audio.CUSTOM_PRESET
import com.bismopower.app.audio.DEFAULT_Q
import com.bismopower.app.audio.EQ_PRESETS
import com.bismopower.app.audio.EqBand
import com.bismopower.app.audio.EqSettings
import com.bismopower.app.audio.FilterType
import com.bismopower.app.audio.MAX_FREQ
import com.bismopower.app.audio.MAX_GAIN_DB
import com.bismopower.app.audio.MAX_TONE_DB
import com.bismopower.app.audio.MIN_FREQ
import com.bismopower.app.audio.SpatialMode
import com.bismopower.app.audio.RoutedOutput
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Slider
import com.bismopower.app.data.MIN_DAC_CAP
import com.bismopower.app.dacCapGain
import kotlin.math.log10
import com.bismopower.app.audio.MAX_PARAM_BANDS
import com.bismopower.app.audio.MAX_Q
import com.bismopower.app.audio.MIN_PREAMP_DB
import com.bismopower.app.audio.MIN_Q
import com.bismopower.app.audio.MODE_GRAPHIC
import com.bismopower.app.audio.MODE_PARAM
import com.bismopower.app.ui.sheets.AbToggle
import com.bismopower.app.ui.sheets.LocalSheets
import com.bismopower.app.ui.sheets.Sheet
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.draw.scale
import com.bismopower.app.container
import com.bismopower.app.ui.common.BI
import com.bismopower.app.ui.common.Corners
import com.bismopower.app.ui.common.IconChip
import com.bismopower.app.ui.common.PrimaryButton
import com.bismopower.app.ui.common.Segmented
import com.bismopower.app.ui.common.glass
import com.bismopower.app.ui.library.BOTTOM_SPACE
import com.bismopower.app.ui.theme.BismoColors
import com.bismopower.app.ui.theme.LocalBismo
import com.bismopower.app.ui.theme.T
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** El gráfico muestra de −16 a +16 dB, un poco más que el máximo para que los puntos no toquen el borde. */
private const val RANGE_DB = 16f
private const val CURVE_POINTS = 140

/** Números con cifras del mismo ancho: así los valores no "bailan" mientras arrastras. */
private val Num = T.label.copy(fontFeatureSettings = "tnum")
private val NumSmall = T.tiny.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, fontFeatureSettings = "tnum")
private val NumBig = T.big.copy(fontFeatureSettings = "tnum")

/**
 * Fondo de la "pantalla" del ecualizador: en oscuro casi negro y en claro casi blanco, teñido
 * apenas con el acento del tema.
 */
private fun inkFor(c: BismoColors): Color = if (c.dark) lerp(Color(0xFF0A0A0C), c.accent, 0.07f) else lerp(Color.White, c.accent, 0.04f)

/** Texto y rejilla de la pantalla (blanco en oscuro, el texto del tema en claro). */
private fun fgFor(c: BismoColors): Color = if (c.dark) Color.White else c.text

/** El acento sobre la pantalla: en oscuro se aclara si es muy oscuro; en claro se oscurece si es muy claro. */
private fun glowFor(c: BismoColors): Color {
    if (!c.dark) return if (c.accent.luminance() > 0.45f) lerp(c.accent, Color.Black, 0.3f) else c.accent
    var g = c.accent
    if (g.luminance() < 0.3f) g = lerp(g, Color.White, 0.45f)
    return g
}

/**
 * Pantalla del ecualizador, pensada como un equipo de sonido:
 *
 * - Pantalla oscura con la curva: toca un punto para elegir esa banda (la curva solo se mira,
 *   no se arrastra). Arriba se leen los valores de la banda elegida.
 * - Faders: arrastra hacia arriba o abajo; doble toque vuelve a 0.
 * - Perillas (editor de banda y tono): gira arrastrando hacia arriba o abajo; doble toque
 *   vuelve al valor normal.
 */
@Composable
fun EqualizerScreen() {
    val c = LocalBismo.current
    val repo = LocalContext.current.container.equalizer
    val sheets = LocalSheets.current
    val eq by repo.state.collectAsStateWithLifecycle()
    val profiles by repo.profiles.collectAsStateWithLifecycle()
    val route by repo.currentRoute.collectAsStateWithLifecycle()
    val autoByOutput by repo.autoByOutput.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableIntStateOf(-1) }
    var touching by remember { mutableStateOf(false) }
    val note = profiles.firstOrNull { it.name == eq.profile }?.note
    val output by LocalContext.current.container.audioEffects.output.collectAsStateWithLifecycle()
    // Bit perfect activo: nada de esta pantalla se aplica mientras dure (los ajustes se guardan).
    val bitPerfectOn = eq.bitPerfect && output?.pure == true

    // Al cambiar de perfil o de modo no queda elegida una banda que ya no es la misma.
    var lastKey by remember { mutableStateOf(eq.profile + eq.mode) }
    if (lastKey != eq.profile + eq.mode) {
        lastKey = eq.profile + eq.mode
        selected = -1
    }

    // Modo gráfico: al elegir un ajuste de fábrica las bandas se deslizan a su sitio; mientras
    // arrastras siguen al dedo sin ningún retraso. El paramétrico no se anima (las bandas van y vienen).
    val shownBands =
        eq.bands.mapIndexed { i, b ->
            val gain by animateFloatAsState(b.gainDb, if (touching) snap() else tween(280), label = "gain$i")
            val freq by animateFloatAsState(b.freq, if (touching) snap() else tween(280), label = "freq$i")
            b.copy(gainDb = gain, freq = freq)
        }
    val shown = if (eq.parametric) eq else eq.copy(bands = shownBands)
    val editable = eq.editable()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = BOTTOM_SPACE),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Ecualizador", style = T.h1, color = c.text)
                Text(
                    when {
                        !eq.enabled -> "Apagado, la música suena sin cambios"
                        eq.compareOff -> "A: sin la curva, al mismo volumen"
                        else -> "Perfil ${eq.profile} · ${if (eq.parametric) "paramétrico" else "gráfico"}"
                    },
                    style = T.small,
                    color = c.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (eq.enabled) {
                Spacer(Modifier.width(10.dp))
                AbToggle(eq.compareOff, repo::setCompare)
            }
        }

        if (bitPerfectOn) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(Corners.button)
                    .background(c.accent.copy(alpha = 0.16f))
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(BI.Wave, null, tint = c.accent, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    "En bit perfect el audio llega al DAC sin ningún efecto. Lo de esta pantalla vuelve a sonar al apagarlo (en Calidad, abajo).",
                    style = T.small,
                    color = c.text,
                )
            }
        }

        // Perfil activo: toca para cambiar, crear o importar.
        Row(
            Modifier
                .fillMaxWidth()
                .glass(Corners.button, strong = true, shadow = false)
                .clickable { sheets.open(Sheet.EqProfiles) }
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(BI.Headphones, null, tint = c.accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(eq.profile, style = T.body.copy(fontWeight = FontWeight.SemiBold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when {
                        route.isBlank() -> "Toca para cambiar de perfil"
                        autoByOutput -> "$route · se elige solo"
                        else -> route
                    },
                    style = T.tiny,
                    color = c.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(BI.Down, "Cambiar de perfil", tint = c.muted, modifier = Modifier.size(18.dp))
        }

        if (note != null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .glass(Corners.button, strong = true, shadow = false)
                    .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(BI.Alert, null, tint = WARN, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(10.dp))
                Text(note, style = T.small, color = c.text, modifier = Modifier.weight(1f))
                Text(
                    "Importar",
                    style = T.label,
                    color = c.accent,
                    modifier =
                        Modifier
                            .clip(Corners.button)
                            .clickable { sheets.open(Sheet.EqImport(eq.profile)) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }
        }

        Segmented(
            listOf("Gráfico (10)", "Paramétrico"),
            if (eq.parametric) 1 else 0,
            { repo.setMode(if (it == 1) MODE_PARAM else MODE_GRAPHIC) },
        )

        if (!eq.parametric) {
            PresetRow(eq.preset) {
                repo.applyPreset(it)
                selected = -1
            }
        }

        val dim = if (eq.enabled && !eq.compareOff && !bitPerfectOn) 1f else 0.45f
        Column(
            Modifier.graphicsLayer { alpha = dim },
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // El instrumento: pantalla con la curva y, en el modo gráfico, los faders debajo.
            Column(
                Modifier
                    .fillMaxWidth()
                    .glass(strong = true)
                    .padding(8.dp),
            ) {
                Display(
                    eq = shown,
                    selected = selected,
                    onSelect = { selected = it },
                )
                if (!eq.parametric) {
                    Spacer(Modifier.height(12.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(196.dp)
                            .padding(horizontal = 2.dp),
                    ) {
                        shownBands.forEachIndexed { i, b ->
                            Fader(
                                gain = b.gainDb,
                                label = fmtFreq(b.freq),
                                selected = selected == i,
                                modifier = Modifier.weight(1f),
                                onSelect = { selected = i },
                                onChange = { g -> repo.setBand(i) { it.copy(gainDb = g) } },
                                onTouching = { touching = it },
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }

            if (eq.parametric) {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    eq.params.forEachIndexed { i, b ->
                        ParamRow(
                            band = b,
                            selected = selected == i,
                            onToggle = { on -> repo.setParam(i) { it.copy(on = on) } },
                            onClick = { selected = if (selected == i) -1 else i },
                        )
                    }
                    val full = eq.params.size >= MAX_PARAM_BANDS
                    Text(
                        if (full) "Máximo $MAX_PARAM_BANDS bandas" else "＋ Añadir banda · ${eq.params.size} de $MAX_PARAM_BANDS",
                        style = T.label,
                        color = if (full) c.muted else c.accent,
                        textAlign = TextAlign.Center,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clip(Corners.button)
                                .border(1.5.dp, c.muted.copy(alpha = 0.3f), Corners.button)
                                .clickable(enabled = !full) { selected = repo.addParam() }
                                .padding(vertical = 13.dp),
                    )
                }
            }

            AnimatedVisibility(
                visible = selected in editable.indices,
                enter = expandVertically(tween(220)) + fadeIn(tween(220)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(180)),
            ) {
                val list = eq.editable()
                if (list.isNotEmpty()) {
                    val i = selected.coerceIn(0, list.lastIndex)
                    BandEditor(
                        index = i,
                        band = list[i],
                        parametric = eq.parametric,
                        onChange = { nb -> if (eq.parametric) repo.setParam(i) { nb } else repo.setBand(i) { nb } },
                        onRemove = {
                            repo.removeParam(i)
                            selected = -1
                        },
                        onTouching = { touching = it },
                        onClose = { selected = -1 },
                    )
                }
            }

            ToneCard(eq, repo::setPreamp, repo::setAutoPreamp, repo::setBass, repo::setTreble) { touching = it }

            SpatialCard(eq, repo::setSpatial, repo::setSpatialAmount) { touching = it }

            QualityCard(eq, repo::setEnabled, repo::setNormalize, repo::setHiRes, repo::setBitPerfect)

            PrimaryButton(
                "Dejar plano este perfil",
                onClick = {
                    repo.reset()
                    selected = -1
                },
                modifier = Modifier.fillMaxWidth(),
                icon = BI.Retry,
            )
        }
    }
}

/** Una banda del modo paramétrico: interruptor, tipo, frecuencia, ganancia y Q. Tocarla la edita. */
@Composable
private fun ParamRow(
    band: EqBand,
    selected: Boolean,
    onToggle: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    val c = LocalBismo.current
    val shape = RoundedCornerShape(14.dp)
    val fade = if (band.on) 1f else 0.4f
    Row(
        Modifier
            .fillMaxWidth()
            .glass(shape, strong = true, shadow = false)
            .then(if (selected) Modifier.border(1.5.dp, c.accent, shape) else Modifier)
            .clip(shape)
            .clickable { onClick() }
            .padding(start = 4.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Switch(
            checked = band.on,
            onCheckedChange = onToggle,
            colors = switchColors(),
            modifier = Modifier.scale(0.78f),
        )
        Text(
            typeShort(band.type),
            style = NumSmall,
            color = c.text,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .graphicsLayer { alpha = fade }
                    .width(34.dp)
                    .border(1.dp, c.muted.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
                    .padding(vertical = 3.dp),
        )
        Spacer(Modifier.width(12.dp))
        Row(Modifier.weight(1f).graphicsLayer { alpha = fade }, verticalAlignment = Alignment.CenterVertically) {
            Text("${fmtFreq(band.freq)}Hz", style = Num, color = c.text, modifier = Modifier.weight(1f))
            Text("${fmtDb(band.gainDb)} dB", style = Num, color = c.accent, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            Text("Q ${fmtQ(band.q)}", style = Num, color = c.muted, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        }
    }
}

private fun typeShort(t: FilterType): String =
    when (t) {
        FilterType.PEAK -> "PK"
        FilterType.LOW_SHELF -> "LS"
        FilterType.HIGH_SHELF -> "HS"
    }

private val WARN = Color(0xFFE0A040)

/** Fila de ajustes de fábrica que se desliza de lado. */
@Composable
private fun PresetRow(
    current: String,
    onPick: (String) -> Unit,
) {
    val c = LocalBismo.current
    val names = (if (current == CUSTOM_PRESET) listOf(CUSTOM_PRESET) else emptyList()) + EQ_PRESETS.map { it.first }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(names, key = { it }) { name ->
            val on = name == current
            Text(
                name,
                style = T.label,
                color = if (on) c.onAccent else c.text,
                maxLines = 1,
                modifier =
                    Modifier
                        .then(
                            if (on) {
                                Modifier.clip(Corners.button).background(c.accent)
                            } else {
                                Modifier.glass(Corners.button, strong = true, shadow = false)
                            },
                        ).clickable(enabled = name != CUSTOM_PRESET) { onPick(name) }
                        .padding(horizontal = 15.dp, vertical = 10.dp),
            )
        }
    }
}

/**
 * La pantalla oscura: lectura de la banda elegida arriba y la curva de respuesta debajo.
 * Los puntos son las bandas; se pueden arrastrar en cualquier dirección.
 */
@Composable
private fun Display(
    eq: EqSettings,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    val c = LocalBismo.current
    val ink = inkFor(c)
    val glow = glowFor(c)
    val fg = fgFor(c)
    val measurer = rememberTextMeasurer()
    val curve = remember(eq) { responseCurve(eq) }
    val bands by rememberUpdatedState(eq.editable())
    val sel by rememberUpdatedState(selected)
    val select by rememberUpdatedState(onSelect)
    val labelStyle = NumSmall.copy(color = fg.copy(alpha = if (c.dark) 0.45f else 0.55f), fontSize = 10.sp)
    val band = eq.editable().getOrNull(selected)

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(ink)
            .then(if (c.dark) Modifier else Modifier.border(1.dp, c.text.copy(alpha = 0.08f), RoundedCornerShape(14.dp))),
    ) {
        // Lectura: como el visor de un equipo de sonido.
        Row(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (band == null) {
                Text(
                    if (eq.editable().isEmpty()) "Sin bandas: añade una abajo o importa de AutoEQ" else "Toca un punto para elegir la banda",
                    style = T.small,
                    color = fg.copy(alpha = 0.55f),
                )
            } else {
                Text("${fmtFreq(band.freq)}Hz", style = NumBig, color = fg)
                Spacer(Modifier.width(14.dp))
                Text("${fmtDb(band.gainDb)} dB", style = NumBig, color = glow)
                Spacer(Modifier.weight(1f))
                Text("Q ${fmtQ(band.q)}", style = Num, color = fg.copy(alpha = 0.55f))
            }
        }

        Canvas(
            Modifier
                .fillMaxWidth()
                .height(188.dp)
                .padding(horizontal = 6.dp)
                .pointerInput(Unit) {
                    detectTapGestures { pos ->
                        val i = nearestBand(bands, pos, size.width.toFloat(), plotHeight(size.height.toFloat()), maxDist = 40.dp.toPx())
                        select(if (i == sel) -1 else i)
                    }
                },
        ) {
            val w = size.width
            val h = plotHeight(size.height)
            val grid = fg.copy(alpha = if (c.dark) 0.07f else 0.08f)
            val hair = 1.dp.toPx()

            // Rejilla de dB con sus números a la izquierda.
            for (db in listOf(12f, 6f, 0f, -6f, -12f)) {
                val y = dbToY(db, h)
                drawLine(if (db == 0f) fg.copy(alpha = 0.2f) else grid, Offset(0f, y), Offset(w, y), strokeWidth = hair)
                val text = if (db > 0) "+${db.toInt()}" else if (db < 0) "−${(-db).toInt()}" else "0"
                val layout = measurer.measure(text, labelStyle)
                drawText(layout, topLeft = Offset(2.dp.toPx(), y - layout.size.height - 1f))
            }
            // Rejilla de frecuencia con sus números abajo.
            for ((f, text) in listOf(100f to "100", 1000f to "1k", 10000f to "10k")) {
                val x = freqToX(f, w)
                drawLine(grid, Offset(x, 0f), Offset(x, h), strokeWidth = hair)
                val layout = measurer.measure(text, labelStyle)
                drawText(layout, topLeft = Offset(x - layout.size.width / 2f, h + 5.dp.toPx()))
            }
            for ((f, text) in listOf(MIN_FREQ to "20", MAX_FREQ to "20k")) {
                val layout = measurer.measure(text, labelStyle)
                val x = freqToX(f, w) - if (f == MAX_FREQ) layout.size.width.toFloat() else 0f
                drawText(layout, topLeft = Offset(x, h + 5.dp.toPx()))
            }

            // Guía vertical punteada desde la banda elegida.
            eq.editable().getOrNull(selected)?.let { b ->
                val x = freqToX(b.freq, w)
                drawLine(
                    glow.copy(alpha = 0.45f),
                    Offset(x, 0f),
                    Offset(x, h),
                    strokeWidth = hair,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
                )
            }

            // La curva: un halo ancho y suave debajo de una línea fina, como un trazo que brilla.
            val line = Path()
            for (i in 0 until CURVE_POINTS) {
                val x = w * i / (CURVE_POINTS - 1f)
                val y = dbToY(curve[i].coerceIn(-RANGE_DB, RANGE_DB), h)
                if (i == 0) line.moveTo(x, y) else line.lineTo(x, y)
            }
            val zero = dbToY(0f, h)
            val fill =
                Path().apply {
                    addPath(line)
                    lineTo(w, zero)
                    lineTo(0f, zero)
                    close()
                }
            drawPath(
                fill,
                Brush.verticalGradient(
                    0f to glow.copy(alpha = 0.32f),
                    0.5f to glow.copy(alpha = 0.04f),
                    1f to glow.copy(alpha = 0.32f),
                    startY = 0f,
                    endY = h,
                ),
            )
            drawPath(line, glow.copy(alpha = 0.18f), style = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round))
            drawPath(line, glow, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))

            // Puntos de las bandas.
            eq.editable().forEachIndexed { i, b ->
                val p = Offset(freqToX(b.freq, w), dbToY(b.gainDb, h))
                if (!b.on) {
                    // Banda apagada: un punto gris, no suma a la curva.
                    drawCircle(ink, radius = 5.dp.toPx(), center = p)
                    drawCircle(fg.copy(alpha = 0.35f), radius = 5.dp.toPx(), center = p, style = Stroke(1.5.dp.toPx()))
                } else if (i == selected) {
                    drawCircle(glow.copy(alpha = 0.2f), radius = 17.dp.toPx(), center = p)
                    drawCircle(glow, radius = 7.dp.toPx(), center = p)
                    drawCircle(ink, radius = 2.5.dp.toPx(), center = p)
                } else {
                    drawCircle(ink, radius = 5.5.dp.toPx(), center = p)
                    drawCircle(glow, radius = 5.5.dp.toPx(), center = p, style = Stroke(1.8.dp.toPx()))
                }
            }
        }
    }
}

/**
 * Fader de consola: ranura con marcas cada 6 dB y una tapa rectangular que se arrastra.
 * El color del acento rellena la ranura desde 0 dB hasta el valor.
 */
@Composable
private fun Fader(
    gain: Float,
    label: String,
    selected: Boolean,
    modifier: Modifier,
    onSelect: () -> Unit,
    onChange: (Float) -> Unit,
    onTouching: (Boolean) -> Unit,
) {
    val c = LocalBismo.current
    val current by rememberUpdatedState(gain)
    val select by rememberUpdatedState(onSelect)
    val change by rememberUpdatedState(onChange)
    val touch by rememberUpdatedState(onTouching)

    Column(
        modifier.semantics { contentDescription = "Banda de $label Hz, ${fmtDb(gain)} dB" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(fmtDb(gain), style = NumSmall, color = if (selected) c.accent else c.text, maxLines = 1)
        Spacer(Modifier.height(6.dp))
        Canvas(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { select() },
                        onDoubleTap = { change(0f) },
                    )
                }.pointerInput(Unit) {
                    var start = 0f
                    var moved = 0f
                    detectVerticalDragGestures(
                        onDragStart = {
                            start = current
                            moved = 0f
                            select()
                            touch(true)
                        },
                        onDragEnd = { touch(false) },
                        onDragCancel = { touch(false) },
                        onVerticalDrag = { ch, dy ->
                            ch.consume()
                            moved += dy
                            val dbPerPx = 2f * MAX_GAIN_DB / size.height
                            change(snapDb(start - moved * dbPerPx))
                        },
                    )
                },
        ) {
            val cx = size.width / 2f
            val capW = min(size.width - 6.dp.toPx(), 28.dp.toPx())
            val capH = 14.dp.toPx()
            val top = capH / 2f
            val bottom = size.height - capH / 2f
            val zero = (top + bottom) / 2f
            val y = zero - gain / MAX_GAIN_DB * (bottom - top) / 2f
            val slot = 3.dp.toPx()
            val tick = 1.dp.toPx()

            // Marcas cada 6 dB a los dos lados de la ranura (la de 0 dB más larga).
            for (db in listOf(15f, 12f, 6f, 0f, -6f, -12f, -15f)) {
                val ty = zero - db / MAX_GAIN_DB * (bottom - top) / 2f
                val len = if (db == 0f) 9.dp.toPx() else 5.dp.toPx()
                val col = c.muted.copy(alpha = if (db == 0f) 0.6f else 0.3f)
                drawLine(col, Offset(cx - slot - 2.dp.toPx() - len, ty), Offset(cx - slot - 2.dp.toPx(), ty), strokeWidth = tick)
                drawLine(col, Offset(cx + slot + 2.dp.toPx(), ty), Offset(cx + slot + 2.dp.toPx() + len, ty), strokeWidth = tick)
            }
            drawLine(c.text.copy(alpha = 0.14f), Offset(cx, top), Offset(cx, bottom), strokeWidth = slot, cap = StrokeCap.Round)
            drawLine(c.accent, Offset(cx, zero), Offset(cx, y), strokeWidth = slot, cap = StrokeCap.Round)

            // Tapa del fader: oscura en el tema oscuro; blanca con borde fino en el claro.
            val capColor = if (selected) c.accent else if (c.dark) c.text else Color.White
            val lineColor = if (selected) c.onAccent else if (c.dark) c.bg else c.accent
            if (selected) {
                drawRoundRect(
                    c.accent.copy(alpha = 0.22f),
                    topLeft = Offset(cx - capW / 2f - 4.dp.toPx(), y - capH / 2f - 4.dp.toPx()),
                    size = Size(capW + 8.dp.toPx(), capH + 8.dp.toPx()),
                    cornerRadius = CornerRadius(8.dp.toPx()),
                )
            }
            drawRoundRect(
                capColor,
                topLeft = Offset(cx - capW / 2f, y - capH / 2f),
                size = Size(capW, capH),
                cornerRadius = CornerRadius(4.dp.toPx()),
            )
            if (!c.dark && !selected) {
                drawRoundRect(
                    c.text.copy(alpha = 0.22f),
                    topLeft = Offset(cx - capW / 2f, y - capH / 2f),
                    size = Size(capW, capH),
                    cornerRadius = CornerRadius(4.dp.toPx()),
                    style = Stroke(1.dp.toPx()),
                )
            }
            drawLine(
                lineColor,
                Offset(cx - capW / 2f + 5.dp.toPx(), y),
                Offset(cx + capW / 2f - 5.dp.toPx(), y),
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(label, style = NumSmall, color = if (selected) c.accent else c.muted, maxLines = 1)
    }
}

/**
 * Perilla giratoria: arrastra hacia arriba para subir y hacia abajo para bajar; doble toque
 * vuelve al valor normal. [fraction] va de 0 a 1 y [origin] es desde dónde se pinta el arco
 * (0,5 para valores que pueden ser positivos o negativos, 0 para los que empiezan en el mínimo).
 */
@Composable
private fun Knob(
    label: String,
    value: String,
    unit: String,
    fraction: Float,
    origin: Float,
    onSet: (Float) -> Unit,
    onReset: () -> Unit,
    onTouching: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalBismo.current
    val current by rememberUpdatedState(fraction)
    val set by rememberUpdatedState(onSet)
    val reset by rememberUpdatedState(onReset)
    val touch by rememberUpdatedState(onTouching)

    Column(
        modifier.semantics { contentDescription = "$label: $value $unit" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(76.dp)
                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { reset() }) }
                .pointerInput(Unit) {
                    var start = 0f
                    var moved = 0f
                    detectDragGestures(
                        onDragStart = {
                            start = current
                            moved = 0f
                            touch(true)
                        },
                        onDragEnd = { touch(false) },
                        onDragCancel = { touch(false) },
                        onDrag = { ch, amount ->
                            ch.consume()
                            // Arriba o a la derecha sube; 200 dp de recorrido = de punta a punta.
                            moved += amount.x - amount.y
                            set((start + moved / 200.dp.toPx()).coerceIn(0f, 1f))
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 5.dp.toPx()
                val r = size.minDimension / 2f - stroke / 2f
                val arcSize = Size(r * 2f, r * 2f)
                val arcTopLeft = Offset(center.x - r, center.y - r)
                val startAngle = 135f
                drawArc(c.track, startAngle, 270f, false, arcTopLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                val a0 = startAngle + origin * 270f
                val a1 = startAngle + fraction.coerceIn(0f, 1f) * 270f
                if (abs(a1 - a0) > 0.5f) {
                    drawArc(c.accent, min(a0, a1), abs(a1 - a0), false, arcTopLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                }
                // Disco de la perilla con su marca.
                val inner = r - 9.dp.toPx()
                drawCircle(if (c.dark) Color.White.copy(alpha = 0.08f) else Color.White, radius = inner, center = center)
                drawCircle(c.text.copy(alpha = 0.08f), radius = inner, center = center, style = Stroke(1.dp.toPx()))
                val rad = Math.toRadians(a1.toDouble())
                val cos = kotlin.math.cos(rad).toFloat()
                val sin = kotlin.math.sin(rad).toFloat()
                drawLine(
                    c.accent,
                    Offset(center.x + cos * inner * 0.62f, center.y + sin * inner * 0.62f),
                    Offset(center.x + cos * inner * 0.88f, center.y + sin * inner * 0.88f),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(value, style = Num, color = c.text, maxLines = 1)
                Text(unit, style = T.tiny.copy(fontSize = 10.sp), color = c.muted, maxLines = 1)
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(label, style = T.small, color = c.muted, maxLines = 1)
    }
}

/** Editor de la banda elegida: forma y tres perillas (frecuencia, ganancia, ancho). */
@Composable
private fun BandEditor(
    index: Int,
    band: EqBand,
    parametric: Boolean,
    onChange: (EqBand) -> Unit,
    onRemove: () -> Unit,
    onTouching: (Boolean) -> Unit,
    onClose: () -> Unit,
) {
    val c = LocalBismo.current
    // Valor "normal" de la frecuencia: en el gráfico la de su barra; en el paramétrico la que tiene.
    val homeFreq = if (parametric) band.freq else EqSettings.FREQS.getOrElse(index) { band.freq }
    Column(
        Modifier
            .fillMaxWidth()
            .glass(strong = true)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Banda ${index + 1}", style = T.h2, color = c.text, modifier = Modifier.weight(1f))
            Text(
                "Restablecer",
                style = T.label,
                color = c.accent,
                modifier =
                    Modifier
                        .clip(Corners.button)
                        .clickable { onChange(EqBand(homeFreq, 0f, DEFAULT_Q, FilterType.PEAK, band.on)) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
            )
            Spacer(Modifier.width(4.dp))
            IconChip(BI.Close, onClose, description = "Cerrar el editor de banda")
        }

        val types = listOf(FilterType.PEAK, FilterType.LOW_SHELF, FilterType.HIGH_SHELF)
        Segmented(
            listOf("Campana (PK)", "Graves (LS)", "Agudos (HS)"),
            types.indexOf(band.type).coerceAtLeast(0),
            { onChange(band.copy(type = types[it])) },
        )
        Text(
            when (band.type) {
                FilterType.PEAK -> "Sube o baja solo la zona alrededor de la frecuencia."
                FilterType.LOW_SHELF -> "Sube o baja todo lo que está por debajo de la frecuencia."
                FilterType.HIGH_SHELF -> "Sube o baja todo lo que está por encima de la frecuencia."
            },
            style = T.small,
            color = c.muted,
        )

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Knob(
                label = "Frecuencia",
                value = fmtFreq(band.freq),
                unit = "Hz",
                fraction = freqToFraction(band.freq),
                origin = 0f,
                onSet = { onChange(band.copy(freq = roundFreq(fractionToFreq(it)))) },
                onReset = { onChange(band.copy(freq = homeFreq)) },
                onTouching = onTouching,
            )
            Knob(
                label = "Ganancia",
                value = fmtDb(band.gainDb),
                unit = "dB",
                fraction = (band.gainDb + MAX_GAIN_DB) / (2f * MAX_GAIN_DB),
                origin = 0.5f,
                onSet = { onChange(band.copy(gainDb = snapDb(it * 2f * MAX_GAIN_DB - MAX_GAIN_DB))) },
                onReset = { onChange(band.copy(gainDb = 0f)) },
                onTouching = onTouching,
            )
            Knob(
                label = "Ancho",
                value = fmtQ(band.q),
                unit = "Q",
                fraction = qToFraction(band.q),
                origin = 0f,
                onSet = { onChange(band.copy(q = fractionToQ(it))) },
                onReset = { onChange(band.copy(q = DEFAULT_Q)) },
                onTouching = onTouching,
            )
        }
        Text(
            "Ganancia de −12 a +12 dB y ancho (Q) de 0,3 a 10: más bajo afecta una zona más amplia. Doble toque en una perilla la devuelve a su valor normal.",
            style = T.tiny,
            color = c.muted,
        )
        if (parametric) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = band.on, onCheckedChange = { onChange(band.copy(on = it)) }, colors = switchColors())
                Spacer(Modifier.width(10.dp))
                Text(if (band.on) "Encendida" else "Apagada (no suena)", style = T.body, color = c.text, modifier = Modifier.weight(1f))
                Text(
                    "Quitar banda",
                    style = T.label,
                    color = c.err,
                    modifier =
                        Modifier
                            .clip(Corners.button)
                            .clickable { onRemove() }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }
        }
    }
}

/** Frecuencia redondeada como la escribe AutoEQ: entera, y de a 10 Hz por encima de 1 kHz. */
private fun roundFreq(f: Float): Float = if (f >= 1000f) (f / 10f).roundToInt() * 10f else f.roundToInt().toFloat()

// El ancho (Q) va en escala logarítmica: así 0,3–1 ocupa tanto recorrido como 3–10.
private val LOG_Q_SPAN = ln(MAX_Q / MIN_Q)

private fun qToFraction(q: Float): Float = (ln(q.coerceIn(MIN_Q, MAX_Q) / MIN_Q) / LOG_Q_SPAN).coerceIn(0f, 1f)

private fun fractionToQ(t: Float): Float = ((MIN_Q * (MAX_Q / MIN_Q).pow(t.coerceIn(0f, 1f))) * 100f).roundToInt() / 100f

/** Preamplificador (automático o manual de −12 a 0 dB), graves y agudos como perillas. */
@Composable
private fun ToneCard(
    eq: EqSettings,
    onPreamp: (Float) -> Unit,
    onAutoPreamp: (Boolean) -> Unit,
    onBass: (Float) -> Unit,
    onTreble: (Float) -> Unit,
    onTouching: (Boolean) -> Unit,
) {
    val c = LocalBismo.current
    val pre = eq.effectivePreampDb
    Column(
        Modifier
            .fillMaxWidth()
            .glass(strong = true)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Preamp y tono", style = T.h2, color = c.text, modifier = Modifier.weight(1f))
            Text("Automático", style = T.label, color = if (eq.autoPreamp) c.accent else c.muted)
            Spacer(Modifier.width(8.dp))
            Switch(checked = eq.autoPreamp, onCheckedChange = onAutoPreamp, colors = switchColors())
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Knob(
                label = if (eq.autoPreamp) "Preamp (auto)" else "Preamp",
                value = fmtDb(pre),
                unit = "dB",
                fraction = ((pre - MIN_PREAMP_DB) / -MIN_PREAMP_DB).coerceIn(0f, 1f),
                origin = 1f,
                // Con el automático la perilla solo muestra lo que se aplica.
                onSet = { if (!eq.autoPreamp) onPreamp(snapPreamp(MIN_PREAMP_DB + it * -MIN_PREAMP_DB)) },
                onReset = { if (!eq.autoPreamp) onPreamp(0f) },
                onTouching = onTouching,
                modifier = Modifier.graphicsLayer { alpha = if (eq.autoPreamp) 0.6f else 1f },
            )
            Knob(
                label = "Graves",
                value = fmtDb(eq.bassDb),
                unit = "dB",
                fraction = (eq.bassDb + MAX_TONE_DB) / (2f * MAX_TONE_DB),
                origin = 0.5f,
                onSet = { onBass(snapTone(it * 2f * MAX_TONE_DB - MAX_TONE_DB)) },
                onReset = { onBass(0f) },
                onTouching = onTouching,
            )
            Knob(
                label = "Agudos",
                value = fmtDb(eq.trebleDb),
                unit = "dB",
                fraction = (eq.trebleDb + MAX_TONE_DB) / (2f * MAX_TONE_DB),
                origin = 0.5f,
                onSet = { onTreble(snapTone(it * 2f * MAX_TONE_DB - MAX_TONE_DB)) },
                onReset = { onTreble(0f) },
                onTouching = onTouching,
            )
        }
        val top = eq.headroomDb
        Text(
            when {
                eq.autoPreamp && top < 0.25f -> "Automático: ninguna banda sube el volumen, así que no baja nada."
                eq.autoPreamp -> "Automático: baja ${fmtDb(-top)} dB, justo lo que más sube la curva, para que nada se sature. El limitador atrapa lo que se escape."
                top > -eq.preampDb + 0.25f ->
                    "Manual: la curva sube hasta +${fmtDb(top).trimStart('+')} dB y el preamp baja ${fmtDb(eq.preampDb)} dB; " +
                        "el limitador evita que se sature, pero conviene bajarlo más."
                else -> "Manual: de −12 a 0 dB. Con AutoEQ se usa el preamp del archivo."
            },
            style = T.tiny,
            color = c.muted,
        )
    }
}

/** El preamp manual va de −12 a 0 dB, de a 0,1 dB (como los de AutoEQ). */
private fun snapPreamp(db: Float): Float = (db.coerceIn(MIN_PREAMP_DB, 0f) * 10f).roundToInt() / 10f

/** Sonido 3D: elegir el modo y con cuánta fuerza se aplica. */
@Composable
private fun SpatialCard(
    eq: EqSettings,
    onMode: (String) -> Unit,
    onAmount: (Float) -> Unit,
    onTouching: (Boolean) -> Unit,
) {
    val c = LocalBismo.current
    val mode = SpatialMode.of(eq.spatial)
    Column(
        Modifier
            .fillMaxWidth()
            .glass(strong = true)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Sonido 3D", style = T.h2, color = c.text)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(SpatialMode.entries, key = { it.id }) { m ->
                val on = m == mode
                Text(
                    m.label,
                    style = T.label,
                    color = if (on) c.onAccent else c.text,
                    maxLines = 1,
                    modifier =
                        Modifier
                            .then(
                                if (on) {
                                    Modifier.clip(Corners.button).background(c.accent)
                                } else {
                                    Modifier.glass(Corners.button, strong = true, shadow = false)
                                },
                            ).clickable { onMode(m.id) }
                            .padding(horizontal = 15.dp, vertical = 10.dp),
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(mode.hint, style = T.body, color = c.text)
                Text(
                    if (mode == SpatialMode.OFF) {
                        "Pensado para audífonos. Elige un modo para probarlo"
                    } else {
                        "Pensado para audífonos. Gira la perilla para más o menos efecto"
                    },
                    style = T.tiny,
                    color = c.muted,
                )
            }
            if (mode != SpatialMode.OFF) {
                Spacer(Modifier.width(12.dp))
                Knob(
                    label = "Intensidad",
                    value = (eq.spatialAmount * 100f).roundToInt().toString(),
                    unit = "%",
                    fraction = eq.spatialAmount,
                    origin = 0f,
                    onSet = { onAmount((it * 20f).roundToInt() / 20f) },
                    onReset = { onAmount(0.7f) },
                    onTouching = onTouching,
                )
            }
        }
    }
}

/** Calidad del sonido: ecualizador encendido, volumen parejo, limitador (siempre listo, con su medidor) y alta precisión. */
@Composable
private fun QualityCard(
    eq: EqSettings,
    onEnabled: (Boolean) -> Unit,
    onNormalize: (Boolean) -> Unit,
    onHiRes: (Boolean) -> Unit,
    onBitPerfect: (Boolean) -> Unit,
) {
    val c = LocalBismo.current
    val limiting = limiterDb()
    val app = LocalContext.current.container
    val out by app.audioEffects.output.collectAsStateWithLifecycle()
    val dac by app.outputs.dac.collectAsStateWithLifecycle()
    val usbRoute by app.outputs.usbRoute.collectAsStateWithLifecycle()
    // Bit perfect funcionando ahora mismo (interruptor encendido y camino sin efectos).
    val pure = eq.bitPerfect && out?.pure == true
    val measured by LocalContext.current.container.loudnessScanner.progress.collectAsStateWithLifecycle()
    Column(
        Modifier
            .fillMaxWidth()
            .glass(strong = true)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Calidad", style = T.h2, color = c.text)
        OutputBadge()
        SwitchRow(
            icon = BI.Sliders,
            title = "Ecualizador",
            detail = if (eq.enabled) "Encendido: la curva y el preamp del perfil se aplican" else "Apagado: la música suena sin la curva ni el preamp",
            checked = eq.enabled,
            onChange = onEnabled,
        )
        val songGain = songGainDb()
        val thisSong = if (eq.normalize && songGain != null) ". Esta canción: ${fmtDb(songGain)} dB" else ""
        SwitchRow(
            icon = BI.Music,
            title = "Volumen parejo",
            detail =
                when {
                    !eq.normalize || measured.total == 0 -> "Lleva todas las canciones a −16 LUFS, sin saturar las bajitas"
                    measured.done < measured.total ->
                        "Midiendo tus canciones: ${measured.done} de ${measured.total}. Cada una se ajusta la próxima vez que suene$thisSong"
                    measured.failed > 0 ->
                        "Listo: ${measured.total - measured.failed} canciones medidas (${measured.failed} no se pudieron leer)$thisSong"
                    else -> "Listo: ${measured.total} canciones a −16 LUFS$thisSong"
                },
            checked = eq.normalize,
            onChange = onNormalize,
        )
        // El limitador ya no se apaga: está activo con el ecualizador, el volumen parejo o el 3D.
        val limiterOn = (eq.enabled || eq.normalize || eq.spatial != "OFF") && !pure
        Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(BI.Shield, null, tint = if (limiting >= 0.3f) c.accent else c.muted, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Limitador suave", style = T.body, color = c.text)
                Text(
                    when {
                        pure -> "En pausa: en bit perfect no se aplica ningún efecto"
                        !limiterOn -> "En reposo: no hay nada que pueda subir el volumen"
                        limiting >= 0.3f -> "Actuando: ${fmtDb(-limiting)} dB. Si pasa seguido, baja el preamp o las bandas"
                        else -> "Listo: si un pico se pasaría del máximo, lo baja un instante en vez de recortarlo"
                    },
                    style = T.tiny,
                    color = if (limiting >= 0.3f) c.accent else c.muted,
                )
            }
        }
        SwitchRow(
            icon = BI.Wave,
            title = "Alta precisión (32 bits)",
            detail =
                "El audio va en float de 32 bits desde el decodificador hasta Android, también los FLAC de 24 bits. " +
                    "Apagada, se procesa en 16 bits. Al cambiarla la canción se corta un instante",
            checked = eq.hiRes,
            onChange = onHiRes,
            enabled = !pure,
        )
        BitPerfectRow(eq, dac, out, onBitPerfect)
        val d = dac
        if (d != null) DacVolumeRow(d.name, onUsb = usbRoute == d.name, pure = pure)
    }
}

/**
 * Bit perfect (Android 14+): el audio llega al DAC tal cual. En Android 12 o 13 el interruptor
 * aparece deshabilitado. Si ya estaba encendido se puede apagar siempre.
 */
@Composable
private fun BitPerfectRow(
    eq: EqSettings,
    dac: UsbDac?,
    out: OutputInfo?,
    onChange: (Boolean) -> Unit,
) {
    val c = LocalBismo.current
    val modern = Build.VERSION.SDK_INT >= 34
    val offered = dac != null && dac.bitPerfect.isNotEmpty()
    val available = modern && offered
    SwitchRow(
        icon = BI.Wave,
        title = "Bit perfect (DAC USB)",
        detail =
            when {
                !modern -> "Disponible desde Android 14"
                dac == null -> "Conecta un DAC USB para usarlo"
                !offered -> "Este DAC no ofrece bit perfect en Android"
                else -> "El audio llega al DAC tal cual, sin mezclarlo con otros sonidos"
            },
        checked = eq.bitPerfect,
        onChange = onChange,
        highlight = eq.bitPerfect && available,
        enabled = available || eq.bitPerfect,
    )
    if (eq.bitPerfect && available) {
        val lines =
            buildList {
                add("En bit perfect el audio llega al DAC sin ningún efecto: el ecualizador, el volumen parejo, el 3D, el limitador y el volumen máximo quedan en pausa. Sus ajustes se guardan y vuelven al apagarlo.")
                if (out != null && out.sourceBits > 16) {
                    add("Esta canción es de ${out.sourceBits} bits: en bit perfect suena en 16 bits. Para oírla completa, apágalo (Alta precisión).")
                } else if (out != null && out.pure && !out.bitPerfect) {
                    add("Con esta canción el DAC no ofrece bit perfect a ${fmtRate(out.sampleRate)}: suena sin efectos, pero Android la mezcla.")
                }
            }
        Column(
            Modifier
                .fillMaxWidth()
                .clip(Corners.button)
                .background(c.accent.copy(alpha = 0.10f))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            lines.forEach { Text(it, style = T.tiny, color = c.text) }
        }
    }
}

/**
 * "Volumen máximo con DAC": tope para este DAC (cada uno suena distinto de fuerte). Solo se aplica
 * mientras la música sale por él. Escala de volumen: 50 % ≈ −12 dB, 70 % ≈ −6 dB, 100 % = sin tope.
 */
@Composable
private fun DacVolumeRow(
    dac: String,
    onUsb: Boolean,
    pure: Boolean,
) {
    val c = LocalBismo.current
    val repo = LocalContext.current.container.equalizer
    val caps by repo.dacCaps.collectAsStateWithLifecycle()
    val saved = caps[dac] ?: 100
    // Mientras se arrastra se muestra el valor del dedo; se guarda al soltar.
    var dragging by remember(dac) { mutableStateOf<Float?>(null) }
    val pct = (dragging ?: saved.toFloat()).roundToInt()
    Column(Modifier.padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(BI.Shield, null, tint = if (pct < 100) c.accent else c.muted, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Volumen máximo con DAC", style = T.body, color = c.text)
                Text(
                    when {
                        pure -> "$dac: ${pct} %. En bit perfect no se aplica (el audio va tal cual)"
                        pct >= 100 -> "$dac: sin tope. Bájalo si este DAC suena muy fuerte"
                        else -> "$dac: $pct % (≈ ${fmtDb(20f * log10(dacCapGain(pct)))} dB)" + if (onUsb) "" else ". Se aplica cuando suene por él"
                    },
                    style = T.tiny,
                    color = c.muted,
                )
            }
            Text("$pct %", style = Num, color = if (pct < 100) c.accent else c.muted)
        }
        Slider(
            value = pct.toFloat(),
            onValueChange = { dragging = (it / 5f).roundToInt() * 5f },
            onValueChangeFinished = {
                dragging?.let { repo.setDacCap(dac, it.roundToInt()) }
                dragging = null
            },
            valueRange = MIN_DAC_CAP.toFloat()..100f,
            steps = (100 - MIN_DAC_CAP) / 5 - 1,
            colors = SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent, inactiveTrackColor = c.track),
            modifier = Modifier.padding(start = 31.dp),
        )
    }
}

/**
 * Aviso de la salida: el DAC USB (nombre, lo que acepta y "Ver detalles"), el archivo que suena y
 * por dónde sale. Lo marcado con ✓ lo reporta Android (AudioTrack: salida enrutada, frecuencia y
 * formato con que se abrió); lo marcado con ≈ es una estimación (en Android 12 el sistema no dice a
 * qué frecuencia trabaja el DAC por dentro).
 */
@Composable
private fun OutputBadge() {
    val c = LocalBismo.current
    val app = LocalContext.current.container
    val sheets = LocalSheets.current
    val dac by app.outputs.dac.collectAsStateWithLifecycle()
    val out by app.audioEffects.output.collectAsStateWithLifecycle()
    val routed by RoutedOutput.state.collectAsStateWithLifecycle()
    val route by app.outputs.route.collectAsStateWithLifecycle()
    val fromSystem by app.outputs.routeFromSystem.collectAsStateWithLifecycle()
    val usbRoute by app.outputs.usbRoute.collectAsStateWithLifecycle()
    val player by app.player.state.collectAsStateWithLifecycle()
    val tracks by app.library.tracks.collectAsStateWithLifecycle(initialValue = emptyList())
    val track = remember(tracks, player.currentId) { tracks.firstOrNull { it.id == player.currentId } }
    val d = dac
    val now = out
    if (d == null && now == null) return
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(Corners.button)
            .background(c.accent.copy(alpha = if (d != null) 0.14f else 0.07f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (d != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(BI.Headphones, null, tint = c.accent, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "DAC USB: ${d.name}",
                    style = T.label,
                    color = c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "Ver detalles",
                    style = T.label,
                    color = c.accent,
                    modifier =
                        Modifier
                            .clip(Corners.button)
                            .clickable { sheets.open(Sheet.DacDetails) }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            Text(dacCapabilities(d), style = T.tiny, color = c.muted)
        }
        if (now != null) {
            // 1. El archivo (lo que dice la biblioteca).
            track?.let { t -> fileLine(t, now)?.let { Text("Archivo: $it", style = T.tiny, color = c.text) } }
            // 2. Lo que Android abrió (✓) o lo que la app le entrega si todavía no lo dice (≈).
            val r = routed
            if (r != null && fromSystem) {
                Text(
                    "✓ Salida: $route · ${fmtRate(r.sampleRate)} · ${encodingLabel(r.encoding)}",
                    style = T.tiny,
                    color = c.text,
                )
            } else {
                Text(
                    "≈ Salida: $route · la app entrega ${fmtRate(now.sampleRate)} · ${encodingLabel(now.outEncoding)} (Android aún no lo confirma)",
                    style = T.tiny,
                    color = c.text,
                )
            }
            // 3. Cómo se procesa por dentro.
            Text(
                when {
                    now.pure -> "Sin efectos (bit perfect encendido)"
                    now.hiResPath ->
                        when (now.decodedEncoding) {
                            C.ENCODING_PCM_16BIT ->
                                "El archivo llega en 16 bits (así viene, normal en MP3 y AAC) y todo se procesa en float: no se pierde nada"
                            else -> "Llega en ${encodingLabel(now.decodedEncoding)} y se procesa en float: nada se recorta a 16 bits"
                        }
                    else -> "Camino clásico: se procesa en 16 bits"
                },
                style = T.tiny,
                color = c.muted,
            )
            // 4. Qué hace Android con la frecuencia antes del DAC (solo si suena por el DAC).
            if (d != null && usbRoute == d.name) Text(systemRateNote(now, d), style = T.tiny, color = c.muted)
            Text("✓ lo reporta Android · ≈ estimado", style = T.tiny.copy(fontSize = 10.sp), color = c.muted.copy(alpha = 0.7f))
        }
    }
}

/** "FLAC · 24 bits · 96 kHz" o "MP3 · 320 kbps · 48 kHz" con lo que se sepa del archivo. */
private fun fileLine(
    t: com.bismopower.app.data.db.TrackEntity,
    now: OutputInfo,
): String? {
    val parts = ArrayList<String>()
    if (t.format.isNotBlank()) parts += t.format
    if (t.bits > 0) parts += "${t.bits} bits" else if (t.bitrate > 0) parts += "${t.bitrate / 1000} kbps"
    val rate = if (t.sampleRate > 0) t.sampleRate else now.sampleRate
    if (rate > 0) parts += fmtRate(rate)
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

/** Lo que el DAC dice aceptar. Lista de frecuencias vacía = Android dice que acepta cualquiera. */
private fun dacCapabilities(d: UsbDac): String {
    val rates = if (d.rates.isEmpty()) "Acepta cualquier frecuencia (según Android)" else "Acepta hasta ${fmtRate(d.rates.max())}"
    val bits = if (d.bits > 0) (if (d.float) " · ${d.bits} bits (float)" else " · ${d.bits} bits") else ""
    return rates + bits
}

/** Qué hace Android con la frecuencia antes del DAC: seguro (✓) en Android 14+, estimado (≈) antes. */
private fun systemRateNote(
    now: OutputInfo,
    d: UsbDac,
): String {
    val rate = now.sampleRate
    return when {
        now.bitPerfect && now.mixerRate != null -> "✓ Bit perfect: el DAC recibe las muestras tal cual a ${fmtRate(now.mixerRate)}"
        now.mixerRate != null -> "✓ Android abrió el DAC a ${fmtRate(now.mixerRate)}: llega sin convertir"
        Build.VERSION.SDK_INT >= 34 && (now.hiResPath || now.pure) -> "✓ El DAC no ofrece ${fmtRate(rate)} en este modo: Android la convierte"
        Build.VERSION.SDK_INT >= 34 -> "Con Alta precisión, la app le pide al DAC la frecuencia de la canción"
        d.rates.isEmpty() || rate in d.rates -> "≈ Android decide la frecuencia final (la app no puede pedirla antes de Android 14)"
        else -> "≈ Android probablemente la convierte a ${fmtRate(likelyRate(d.rates, rate))}: el DAC no dice aceptar ${fmtRate(rate)}"
    }
}

/** A qué frecuencia es probable que Android lleve [rate] si el DAC no la acepta: 48 kHz si la tiene; si no, la más cercana por debajo. */
private fun likelyRate(
    rates: List<Int>,
    rate: Int,
): Int =
    when {
        48000 in rates -> 48000
        else -> rates.filter { it <= rate }.maxOrNull() ?: rates.min()
    }

private fun fmtRate(hz: Int): String =
    if (hz % 1000 == 0) "${hz / 1000} kHz" else String.format(Locale.US, "%.1f kHz", hz / 1000f).replace('.', ',')

private fun encodingLabel(encoding: Int): String =
    when (encoding) {
        C.ENCODING_PCM_FLOAT -> "32 bits float"
        C.ENCODING_PCM_32BIT -> "32 bits"
        C.ENCODING_PCM_24BIT -> "24 bits"
        C.ENCODING_PCM_16BIT -> "16 bits"
        C.ENCODING_PCM_8BIT -> "8 bits"
        else -> "PCM"
    }

/** Cuánto sube o baja "Volumen parejo" la canción que suena (null = sin medir todavía). */
@Composable
private fun songGainDb(): Float? {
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

/** Fila con ícono, título, explicación y un interruptor; se puede tocar toda la fila. */
@Composable
private fun SwitchRow(
    icon: ImageVector,
    title: String,
    detail: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    highlight: Boolean = false,
    enabled: Boolean = true,
) {
    val c = LocalBismo.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(Corners.button)
            .clickable(enabled = enabled) { onChange(!checked) }
            .padding(vertical = 6.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.55f },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (highlight) c.accent else c.muted, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = T.body, color = c.text)
            Text(detail, style = T.tiny, color = if (highlight) c.accent else c.muted)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onChange, colors = switchColors(), enabled = enabled)
    }
}

/**
 * Cuántos dB está bajando el limitador ahora. Sube al instante y baja despacio para que se
 * alcance a leer; en pausa el motor deja de medir y vuelve a 0.
 */
@Composable
private fun limiterDb(): Float {
    val effects = LocalContext.current.container.audioEffects
    var shown by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(effects) {
        while (true) {
            val fresh = SystemClock.elapsedRealtime() - effects.limiterAt < 400L
            val now = if (fresh) effects.limiterReductionDb else 0f
            shown = if (now > shown) now else max(now, shown - 0.5f)
            delay(90)
        }
    }
    return shown
}

@Composable
private fun switchColors() =
    LocalBismo.current.let { c ->
        SwitchDefaults.colors(
            checkedTrackColor = c.accent,
            checkedThumbColor = c.onAccent,
            uncheckedTrackColor = c.track,
            uncheckedBorderColor = Color.Transparent,
        )
    }

/** Graves y agudos van de −10 a +10 dB. */
private fun snapTone(db: Float): Float = (db.coerceIn(-MAX_TONE_DB, MAX_TONE_DB) * 2f).roundToInt() / 2f

private fun fmtQ(q: Float): String = String.format(Locale.US, "%.2f", q)

// ---------- Cuentas del gráfico ----------

private val LOG_MIN = ln(MIN_FREQ)
private val LOG_SPAN = ln(MAX_FREQ) - ln(MIN_FREQ)

/** El oído escucha las frecuencias en escala logarítmica: 20→200 Hz ocupa lo mismo que 2k→20k. */
private fun freqToFraction(f: Float): Float = ((ln(f.coerceIn(MIN_FREQ, MAX_FREQ)) - LOG_MIN) / LOG_SPAN)

private fun fractionToFreq(t: Float): Float = MIN_FREQ * (MAX_FREQ / MIN_FREQ).pow(t.coerceIn(0f, 1f))

private fun freqToX(
    f: Float,
    w: Float,
): Float = freqToFraction(f) * w

/** Alto del área del gráfico: abajo quedan 20 dp para los números de frecuencia. */
private fun androidx.compose.ui.unit.Density.plotHeight(total: Float): Float = total - 20.dp.toPx()

private fun dbToY(
    db: Float,
    h: Float,
): Float = h / 2f - db / RANGE_DB * (h / 2f)

/** Redondea a pasos de medio dB, como los ecualizadores de los equipos de sonido. */
private fun snapDb(db: Float): Float = (db.coerceIn(-MAX_GAIN_DB, MAX_GAIN_DB) * 2f).roundToInt() / 2f

private fun nearestBand(
    bands: List<EqBand>,
    pos: Offset,
    w: Float,
    h: Float,
    maxDist: Float,
): Int {
    var best = -1
    var bestDist = maxDist
    bands.forEachIndexed { i, b ->
        val d = hypot(freqToX(b.freq, w) - pos.x, dbToY(b.gainDb, h) - pos.y)
        if (d < bestDist) {
            bestDist = d
            best = i
        }
    }
    return best
}

/** Respuesta total (en dB) de las bandas y las perillas de tono, en frecuencias repartidas en escala logarítmica. */
private fun responseCurve(eq: EqSettings): FloatArray {
    val fs = 48000.0
    val filters =
        // La curva del perfil, aunque el A/B esté en "A" (así se ve qué se está comparando).
        eq.curveFilters()
            .filter { abs(it.gainDb) >= 0.05f }
            .map { BiquadCoefs.design(it.type, it.freq.toDouble(), it.gainDb.toDouble(), it.q.toDouble(), fs) }
    return FloatArray(CURVE_POINTS) { i ->
        val f = fractionToFreq(i / (CURVE_POINTS - 1f)).toDouble()
        filters.sumOf { it.magnitudeDb(f, fs) }.toFloat()
    }
}

private fun fmtFreq(f: Float): String =
    when {
        f >= 10000f -> "${(f / 1000f).roundToInt()}k"
        f >= 1000f -> {
            val k = (f / 100f).roundToInt() / 10f
            if (k == k.toInt().toFloat()) "${k.toInt()}k" else String.format(Locale.US, "%.1fk", k)
        }
        else -> "${f.roundToInt()}"
    }

private fun fmtDb(db: Float): String {
    val v = (db * 2f).roundToInt() / 2f
    if (v == 0f) return "0"
    val num = if (v == v.toInt().toFloat()) "${abs(v.toInt())}" else String.format(Locale.US, "%.1f", abs(v))
    return (if (v > 0) "+" else "−") + num
}
