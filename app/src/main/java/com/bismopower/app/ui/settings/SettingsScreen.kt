package com.bismopower.app.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bismopower.app.BuildConfig
import com.bismopower.app.container
import com.bismopower.app.data.AppSettings
import com.bismopower.app.data.SONG_TEXT_SCALES
import com.bismopower.app.data.SettingsRepository
import com.bismopower.app.ui.common.BI
import com.bismopower.app.ui.common.Segmented
import com.bismopower.app.ui.common.glass
import com.bismopower.app.ui.common.plural
import com.bismopower.app.ui.library.BOTTOM_SPACE
import com.bismopower.app.ui.theme.COLOR_THEMES
import com.bismopower.app.ui.theme.DYNAMIC_THEME
import com.bismopower.app.ui.theme.LocalBismo
import com.bismopower.app.ui.theme.T
import com.bismopower.app.ui.theme.VisualStyle
import kotlinx.coroutines.launch

private val THEMES = listOf("SYSTEM", "LIGHT", "DARK")
private val CROSSFADE_SECONDS = listOf(0, 3, 6, 10)
private val SONG_TEXT_LABELS = listOf("Pequeña", "Normal", "Grande", "Muy grande")
private val CROSSFADE_LABELS = listOf("Apagado", "3 s", "6 s", "10 s")

/** Nombre legible de la carpeta elegida ("primary:Music/Letras" → "Music/Letras"). */
private fun folderName(treeUri: String): String =
    runCatching {
        val id = DocumentsContract.getTreeDocumentId(Uri.parse(treeUri))
        id.substringAfter(':').ifBlank { "Almacenamiento interno" }
    }.getOrDefault("la carpeta elegida")

@Composable
fun SettingsScreen(
    onOpenFolders: () -> Unit = {},
    onOpenDuplicates: () -> Unit = {},
) {
    val c = LocalBismo.current
    val app = LocalContext.current.container
    val scope = rememberCoroutineScope()
    val s by app.settings.flow.collectAsState(initial = AppSettings())
    val scanning by app.library.scanning.collectAsStateWithLifecycle()
    val tracks by app.library.tracks.collectAsState(initial = emptyList())
    var lastResult by remember { mutableStateOf<Int?>(null) }
    val context = LocalContext.current

    // Elegir la carpeta de letras: Android pregunta y la app guarda el permiso para siempre.
    val pickLyrics =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                scope.launch {
                    app.settings.set(SettingsRepository.LYRICS_FOLDER, uri.toString())
                    app.lyrics.invalidate()
                }
            }
        }

    LazyColumn(
        Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = BOTTOM_SPACE),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Text("Ajustes", style = T.h1, color = c.text) }

        item { GroupTitle("APARIENCIA") }
        item {
            val activeStyle = VisualStyle.of(s.visualStyle)
            Group {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (c.dark) BI.Moon else BI.Sun, null, tint = c.muted, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(12.dp))
                        Text("Tema", style = T.body, color = c.text)
                    }
                    Spacer(Modifier.size(10.dp))
                    Segmented(
                        listOf("Sistema", "Claro", "Oscuro"),
                        THEMES.indexOf(s.theme).coerceAtLeast(0),
                        { scope.launch { app.settings.set(SettingsRepository.THEME, THEMES[it]) } },
                    )
                    if (activeStyle == VisualStyle.OLED) {
                        Spacer(Modifier.size(6.dp))
                        Text("OLED Puro usa siempre fondo negro absoluto (#000000).", style = T.tiny, color = c.muted)
                    }
                }
                Divider()
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(BI.Wave, null, tint = c.muted, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Estilo visual", style = T.body, color = c.text)
                            Text(activeStyle.summary, style = T.tiny, color = c.muted)
                        }
                    }
                    Spacer(Modifier.size(12.dp))
                    VisualStylePicker(activeStyle) { picked ->
                        scope.launch { app.settings.set(SettingsRepository.VISUAL_STYLE, picked.id) }
                    }
                }
                Divider()
                Column(Modifier.padding(top = 12.dp, bottom = 12.dp)) {
                    Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(BI.Sliders, null, tint = c.muted, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(12.dp))
                        Text("Color", style = T.body, color = c.text)
                    }
                    Spacer(Modifier.size(10.dp))
                    ColorThemePicker(s.colorTheme) { id -> scope.launch { app.settings.set(SettingsRepository.COLOR_THEME, id) } }
                }
                if (activeStyle == VisualStyle.BRUMA || activeStyle == VisualStyle.LIQUID) {
                    Divider()
                    ToggleRow(
                        BI.Wave,
                        "Reducir transparencia",
                        "Paneles opacos y sin desenfoque. Se lee mejor y ahorra batería.",
                        checked = s.reduceTransparency,
                    ) { scope.launch { app.settings.set(SettingsRepository.REDUCE_TRANSPARENCY, it) } }
                }
            }
        }

        item { GroupTitle("REPRODUCCIÓN") }
        item {
            Group {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(BI.Wave, null, tint = c.muted, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(12.dp))
                        Text("Fundido entre canciones", style = T.body, color = c.text)
                    }
                    Spacer(Modifier.size(10.dp))
                    Segmented(
                        CROSSFADE_LABELS,
                        CROSSFADE_SECONDS.indexOf(s.crossfadeSec).coerceAtLeast(0),
                        { scope.launch { app.settings.set(SettingsRepository.CROSSFADE_SEC, CROSSFADE_SECONDS[it]) } },
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        if (s.crossfadeSec == 0) {
                            "Apagado: una canción empieza justo donde termina la otra, sin silencios (ideal para discos en vivo o mezclados)."
                        } else {
                            "La canción que termina baja mientras la siguiente sube, durante ${s.crossfadeSec} segundos."
                        },
                        style = T.tiny,
                        color = c.muted,
                    )
                }
                Divider()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { pickLyrics.launch(null) }
                        .padding(start = 14.dp, end = 6.dp, top = 13.dp, bottom = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(BI.Lyrics, null, tint = c.muted, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Carpeta de letras", style = T.body, color = c.text)
                        Text(
                            s.lyricsFolder?.let { "Buscando archivos .lrc en «${folderName(it)}»" }
                                ?: "Elige dónde guardas tus archivos .lrc",
                            style = T.tiny,
                            color = c.muted,
                        )
                    }
                    if (s.lyricsFolder != null) {
                        Icon(
                            BI.Close,
                            "Quitar la carpeta de letras",
                            tint = c.muted,
                            modifier =
                                Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        scope.launch {
                                            app.settings.set(SettingsRepository.LYRICS_FOLDER, "")
                                            app.lyrics.invalidate()
                                        }
                                    }.padding(11.dp),
                        )
                    } else {
                        Icon(BI.Chevron, null, tint = c.muted, modifier = Modifier.size(18.dp).padding(end = 2.dp))
                    }
                }
                Divider()
                ToggleRow(
                    BI.Search,
                    "Letras de internet",
                    "Si una canción no tiene letra, la busca sola: SimpMusic, LRCLIB, Musixmatch, NetEase, KuGou y QQ Music. Solo se envía el título, el artista, la duración y el enlace de YouTube.",
                    checked = s.onlineLyrics,
                ) { on -> scope.launch { app.settings.set(SettingsRepository.ONLINE_LYRICS, on) } }
            }
        }

        item { GroupTitle("BIBLIOTECA") }
        item {
            Group {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onOpenFolders() }
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(BI.Folder, null, tint = c.muted, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Carpetas de música", style = T.body, color = c.text)
                        Text(
                            if (s.onlyChosenFolders) {
                                "Solo " + plural(s.musicFolders.size, "carpeta elegida", "carpetas elegidas")
                            } else {
                                "Todas las carpetas del teléfono"
                            },
                            style = T.tiny,
                            color = c.muted,
                        )
                    }
                    Icon(BI.Chevron, null, tint = c.muted, modifier = Modifier.size(18.dp))
                }
                Divider()
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(BI.Music, null, tint = c.muted, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(12.dp))
                        Text("Tamaño de los nombres", style = T.body, color = c.text)
                    }
                    Spacer(Modifier.size(10.dp))
                    Segmented(
                        SONG_TEXT_LABELS,
                        s.songTextSize,
                        { scope.launch { app.settings.set(SettingsRepository.SONG_TEXT_SIZE, it) } },
                    )
                    Spacer(Modifier.size(10.dp))
                    // Muestra cómo queda el nombre de una canción con el tamaño elegido.
                    Text(
                        "Así se ve el nombre de una canción",
                        style = T.title.copy(fontSize = 16.5.sp * SONG_TEXT_SCALES[s.songTextSize]),
                        color = c.text,
                        maxLines = 1,
                    )
                }
                Divider()
                ToggleRow(
                    BI.Music,
                    "Ocultar canciones repetidas",
                    "Si tienes la misma canción varias veces, se ve solo una (la de mejor calidad).",
                    checked = s.hideDuplicates,
                ) { on ->
                    scope.launch {
                        app.settings.set(SettingsRepository.HIDE_DUPLICATES, on)
                        lastResult = app.library.scan()
                    }
                }
                if (s.hiddenTracks.isNotEmpty()) {
                    Divider()
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { scope.launch { app.library.unhideAll() } }
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(BI.Retry, null, tint = c.muted, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Mostrar las canciones quitadas", style = T.body, color = c.text)
                            Text(
                                plural(s.hiddenTracks.size, "canción quitada", "canciones quitadas") + " de la biblioteca (siguen en el teléfono)",
                                style = T.tiny,
                                color = c.muted,
                            )
                        }
                    }
                }
                Divider()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onOpenDuplicates() }
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(BI.Trash, null, tint = c.muted, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Borrar copias repetidas", style = T.body, color = c.text)
                        Text("Revisa las canciones que tienes más de una vez", style = T.tiny, color = c.muted)
                    }
                    Icon(BI.Chevron, null, tint = c.muted, modifier = Modifier.size(18.dp))
                }
                Divider()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !scanning) {
                            scope.launch { lastResult = app.library.scan() }
                        }.padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(BI.Retry, null, tint = c.muted, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Volver a buscar música", style = T.body, color = c.text)
                        val sub =
                            when {
                                scanning -> "Buscando…"
                                lastResult != null -> "Listo: ${plural(lastResult ?: 0, "canción", "canciones")}"
                                else -> plural(tracks.size, "canción", "canciones") + " en tu biblioteca"
                            }
                        Text(sub, style = T.tiny, color = c.muted)
                    }
                    if (scanning) CircularProgressIndicator(Modifier.size(18.dp), color = c.accent, strokeWidth = 2.dp)
                }
            }
        }

        item { GroupTitle("ACERCA DE") }
        item {
            Group {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(BI.Info, null, tint = c.muted, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("BismoPower", style = T.body, color = c.text)
                        Text("Versión ${BuildConfig.VERSION_NAME} · Sin anuncios ni rastreadores", style = T.tiny, color = c.muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupTitle(text: String) {
    val c = LocalBismo.current
    Text(text, style = T.overline, color = c.muted, modifier = Modifier.padding(start = 6.dp, top = 10.dp))
}

@Composable
private fun Group(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .glass(),
    ) { content() }
}

@Composable
private fun Divider() {
    val c = LocalBismo.current
    HorizontalDivider(color = c.track, modifier = Modifier.padding(start = 45.dp))
}

@Composable
private fun ToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    val c = LocalBismo.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = c.muted, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = T.body, color = c.text)
            if (subtitle != null) Text(subtitle, style = T.tiny, color = c.muted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            enabled = enabled,
            colors =
                SwitchDefaults.colors(
                    checkedTrackColor = c.accent,
                    checkedThumbColor = c.onAccent,
                    uncheckedTrackColor = c.track,
                    uncheckedBorderColor = Color.Transparent,
                ),
        )
    }
}

/** Cuadrícula 2×2 para elegir entre Bruma, Liquid Glass, Minimalista y OLED Puro con miniatura en vivo. */
@Composable
private fun VisualStylePicker(
    current: VisualStyle,
    onPick: (VisualStyle) -> Unit,
) {
    val c = LocalBismo.current
    val rows = remember { VisualStyle.entries.chunked(2) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { style ->
                    val on = style == current
                    val cardShape = RoundedCornerShape(14.dp)
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(cardShape)
                            .clickable { onPick(style) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(58.dp)
                                .clip(cardShape)
                                .border(
                                    width = if (on) 1.8.dp else 1.dp,
                                    color = if (on) c.accent else c.border,
                                    shape = cardShape,
                                ),
                        ) {
                            StylePreviewCanvas(style = style, accent = c.accent, dark = c.dark)
                            if (on) {
                                Box(
                                    Modifier
                                        .padding(7.dp)
                                        .size(19.dp)
                                        .clip(CircleShape)
                                        .background(c.accent),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(BI.Check, null, tint = c.onAccent, modifier = Modifier.size(12.dp))
                                }
                            }
                        }
                        Spacer(Modifier.height(5.dp))
                        Text(
                            style.label,
                            style = if (on) T.small.copy(fontWeight = FontWeight.SemiBold) else T.small,
                            color = if (on) c.accent else c.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StylePreviewCanvas(
    style: VisualStyle,
    accent: Color,
    dark: Boolean,
) {
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        when (style) {
            VisualStyle.BRUMA -> {
                drawRect(if (dark) Color(0xFF0A0C14) else Color(0xFFE9EEF8))
                drawCircle(
                    brush = Brush.radialGradient(listOf(accent.copy(alpha = if (dark) 0.48f else 0.55f), Color.Transparent), Offset(w * 0.28f, h * 0.35f), w * 0.55f),
                    radius = w * 0.55f,
                    center = Offset(w * 0.28f, h * 0.35f),
                )
                val padX = w * 0.16f
                val padY = h * 0.26f
                drawRoundRect(
                    color = if (dark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.72f),
                    topLeft = Offset(padX, padY),
                    size = androidx.compose.ui.geometry.Size(w - padX * 2, h - padY * 2),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(18f, 18f),
                )
            }
            VisualStyle.LIQUID -> {
                drawRect(if (dark) Color(0xFF05070E) else Color(0xFFEAF0FA))
                drawCircle(
                    brush = Brush.radialGradient(listOf(accent.copy(alpha = 0.60f), Color.Transparent), Offset(w * 0.62f, h * 0.48f), w * 0.52f),
                    radius = w * 0.52f,
                    center = Offset(w * 0.62f, h * 0.48f),
                )
                // Cápsula 100 % redondeada transparente con filo plateado de vidrio líquido (sin gota ni burbuja).
                val padX = w * 0.14f
                val padY = h * 0.27f
                val pillSize = androidx.compose.ui.geometry.Size(w - padX * 2, h - padY * 2)
                val pillRadius = androidx.compose.ui.geometry.CornerRadius(pillSize.height / 2f, pillSize.height / 2f)
                drawRoundRect(
                    color = if (dark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.35f),
                    topLeft = Offset(padX, padY),
                    size = pillSize,
                    cornerRadius = pillRadius,
                )
                drawRoundRect(
                    brush =
                        Brush.linearGradient(
                            colors = listOf(Color.White.copy(alpha = 0.85f), Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.60f)),
                            start = Offset(padX, padY),
                            end = Offset(w - padX, h - padY),
                        ),
                    topLeft = Offset(padX, padY),
                    size = pillSize,
                    cornerRadius = pillRadius,
                    style = Stroke(width = 2.4f),
                )
            }
            VisualStyle.MINIMAL -> {
                drawRect(if (dark) Color(0xFF101217) else Color(0xFFF6F6F3))
                val padX = w * 0.16f
                val padY = h * 0.26f
                val boxSize = androidx.compose.ui.geometry.Size(w - padX * 2, h - padY * 2)
                drawRoundRect(
                    color = if (dark) Color(0xFF1A1D25) else Color.White,
                    topLeft = Offset(padX, padY),
                    size = boxSize,
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(14f, 14f),
                )
                drawRoundRect(
                    color = if (dark) Color(0xFF2E3340) else Color(0xFFD9DDE6),
                    topLeft = Offset(padX, padY),
                    size = boxSize,
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(14f, 14f),
                    style = Stroke(width = 2f),
                )
            }
            VisualStyle.OLED -> {
                drawRect(Color.Black)
                val padX = w * 0.16f
                val padY = h * 0.26f
                val boxSize = androidx.compose.ui.geometry.Size(w - padX * 2, h - padY * 2)
                drawRoundRect(
                    color = Color(0xFF070709),
                    topLeft = Offset(padX, padY),
                    size = boxSize,
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(14f, 14f),
                )
                drawRoundRect(
                    color = accent.copy(alpha = 0.45f),
                    topLeft = Offset(padX, padY),
                    size = boxSize,
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(14f, 14f),
                    style = Stroke(width = 2f),
                )
            }
        }
    }
}

/** Cuadrícula completa de 4 columnas con las 15 paletas fijas + Dinámico (Material You). */
@Composable
private fun ColorThemePicker(
    current: String,
    onPick: (String) -> Unit,
) {
    val c = LocalBismo.current
    val context = LocalContext.current
    val options =
        buildList {
            COLOR_THEMES.forEach { t ->
                val blobs = if (c.dark) t.darkBlobs else t.lightBlobs
                add(Triple(t.id, t.name, Triple(blobs[0], blobs[1], if (c.dark) t.darkAccent else t.lightAccent)))
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val d = if (c.dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
                add(Triple(DYNAMIC_THEME, "Dinámico", Triple(d.primaryContainer, d.tertiaryContainer, d.primary)))
            }
        }
    val rows = options.chunked(4)
    Column(
        Modifier.padding(horizontal = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        rows.forEach { rowItems ->
            Row(Modifier.fillMaxWidth()) {
                rowItems.forEach { (id, name, colors) ->
                    val on = id == current
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onPick(id) }
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier
                                .size(44.dp)
                                .border(2.2.dp, if (on) colors.third else Color.Transparent, CircleShape)
                                .padding(4.dp)
                                .clip(CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            when (id) {
                                "MONOCROMO" ->
                                    Canvas(Modifier.fillMaxSize()) {
                                        drawArc(Color.White, 90f, 180f, useCenter = true)
                                        drawArc(Color(0xFF14161C), 270f, 180f, useCenter = true)
                                    }
                                DYNAMIC_THEME ->
                                    Box(
                                        Modifier
                                            .fillMaxSize()
                                            .background(
                                                Brush.sweepGradient(
                                                    listOf(
                                                        Color(0xFF60A5FA),
                                                        Color(0xFFC084FC),
                                                        Color(0xFFF472B6),
                                                        Color(0xFFFBBF24),
                                                        Color(0xFF34D399),
                                                        Color(0xFF60A5FA),
                                                    ),
                                                ),
                                            ),
                                    )
                                else ->
                                    Box(
                                        Modifier
                                            .fillMaxSize()
                                            .background(Brush.linearGradient(listOf(colors.first, colors.second))),
                                    )
                            }
                            if (on) {
                                Box(
                                    Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(colors.third),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    val checkTint = if (id == "MONOCROMO" && c.dark) Color(0xFF0A0B0E) else c.onAccent
                                    Icon(BI.Check, null, tint = checkTint, modifier = Modifier.size(12.dp))
                                }
                            } else if (id != "MONOCROMO") {
                                Box(
                                    Modifier
                                        .size(15.dp)
                                        .clip(CircleShape)
                                        .background(colors.third),
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            name,
                            style = if (on) T.tiny.copy(fontWeight = FontWeight.SemiBold) else T.tiny,
                            color = if (on) c.text else c.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                repeat(4 - rowItems.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
