package com.bismopower.app.ui.sheets

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bismopower.app.audio.AutoEq
import com.bismopower.app.audio.RoutedOutput
import com.bismopower.app.audio.EqProfile
import com.bismopower.app.audio.MAX_PROFILES
import com.bismopower.app.audio.MODE_PARAM
import com.bismopower.app.container
import com.bismopower.app.ui.common.BI
import com.bismopower.app.ui.common.Corners
import com.bismopower.app.ui.common.IconChip
import com.bismopower.app.ui.common.PrimaryButton
import com.bismopower.app.ui.common.glass
import com.bismopower.app.ui.theme.LocalBismo
import com.bismopower.app.ui.theme.T
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs

// ---------------------------------------------------------------- lista de perfiles

/** Perfiles del ecualizador: elegir, crear, importar de AutoEQ, exportar y "según la salida". */
@Composable
internal fun ColumnScope.EqProfilesSheet(controller: SheetController) {
    val c = LocalBismo.current
    val repo = LocalContext.current.container.equalizer
    val eq by repo.state.collectAsStateWithLifecycle()
    val profiles by repo.profiles.collectAsStateWithLifecycle()
    val routes by repo.routes.collectAsStateWithLifecycle()
    val auto by repo.autoByOutput.collectAsStateWithLifecycle()
    val route by repo.currentRoute.collectAsStateWithLifecycle()
    val context = LocalContext.current

    SheetTitle("Perfiles de ecualizador")
    Text(
        "Toca uno para usarlo. ⋯ para cambiar el nombre, duplicar, exportar o borrar.",
        style = T.small,
        color = c.muted,
        modifier = Modifier.padding(start = 6.dp, bottom = 10.dp),
    )
    val maxH = (LocalConfiguration.current.screenHeightDp * 0.45f).dp
    Column(
        Modifier
            .heightIn(max = maxH)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        profiles.forEach { p ->
            val tags = routes.filterValues { it == p.name }.keys.map(::routeTag).distinct()
            ProfileRow(
                p = p,
                current = p.name == eq.profile,
                tags = tags,
                onClick = { repo.select(p.name) },
                onMenu = { controller.open(Sheet.EqProfileMenu(p.name)) },
            )
        }
    }
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SmallButton("Nuevo", BI.Plus, Modifier.weight(1f)) {
            if (profiles.size >= MAX_PROFILES) context.toast("Ya tienes $MAX_PROFILES perfiles: borra alguno") else controller.open(Sheet.EqName(null))
        }
        SmallButton("Importar AutoEQ", BI.Download, Modifier.weight(1.3f), filled = true) { controller.open(Sheet.EqImport(null)) }
        SmallButton("Exportar", BI.Share, Modifier.weight(1f)) { controller.open(Sheet.EqProfileMenu(eq.profile)) }
    }
    Row(
        Modifier
            .padding(top = 12.dp)
            .fillMaxWidth()
            .glass(Corners.button, strong = true, shadow = false)
            .clickable { repo.setAutoByOutput(!auto) }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Cambiar solo según la salida", style = T.body, color = c.text)
            Text(
                "Recuerda el perfil de cada salida: con cable, Bluetooth (por aparato), USB y altavoz",
                style = T.tiny,
                color = c.muted,
            )
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = auto, onCheckedChange = { repo.setAutoByOutput(it) }, colors = sheetSwitchColors())
    }
    if (route.isNotBlank()) {
        Text(
            "Ahora suena por: $route" + (if (auto) " → ${routes[route] ?: eq.profile}" else ""),
            style = T.tiny,
            color = c.muted,
            modifier = Modifier.padding(start = 6.dp, top = 10.dp),
        )
    }
}

@Composable
private fun ProfileRow(
    p: EqProfile,
    current: Boolean,
    tags: List<String>,
    onClick: () -> Unit,
    onMenu: () -> Unit,
) {
    val c = LocalBismo.current
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .glass(shape, strong = true, shadow = false)
            .then(if (current) Modifier.border(1.5.dp, c.accent, shape) else Modifier)
            .clip(shape)
            .clickable { onClick() }
            .padding(start = 12.dp, end = 4.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(if (current) c.accent else c.muted.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            when {
                current -> Icon(BI.Check, null, tint = c.onAccent, modifier = Modifier.size(18.dp))
                p.note != null -> Icon(BI.Alert, null, tint = c.muted, modifier = Modifier.size(18.dp))
                else -> Icon(BI.Sliders, null, tint = c.muted, modifier = Modifier.size(17.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, style = T.body.copy(fontWeight = FontWeight.SemiBold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                p.note ?: describe(p),
                style = T.tiny,
                color = if (p.note != null) WARN else c.muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        tags.take(2).forEach { tag ->
            Spacer(Modifier.width(6.dp))
            Text(
                tag,
                style = T.tiny.copy(fontWeight = FontWeight.Bold, fontSize = 10.sp),
                color = c.muted,
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(c.muted.copy(alpha = 0.14f))
                        .padding(horizontal = 6.dp, vertical = 3.dp),
            )
        }
        IconChip(BI.More, onMenu, description = "Opciones de ${p.name}")
    }
}

/** "Paramétrico · 6 bandas · preamp −4 dB". */
private fun describe(p: EqProfile): String {
    val curve =
        if (p.mode == MODE_PARAM) {
            "Paramétrico · ${p.params.size} ${if (p.params.size == 1) "banda" else "bandas"}"
        } else if (p.bands.all { abs(it.gainDb) < 0.05f } && abs(p.bassDb) < 0.05f && abs(p.trebleDb) < 0.05f) {
            "Sin cambios"
        } else {
            "Gráfico · ${p.preset}"
        }
    val pre = if (p.autoPreamp) "preamp automático" else "preamp ${fmtDb(p.preampDb)} dB"
    return "$curve · $pre"
}

/** Etiqueta corta de una salida para la lista de perfiles. */
internal fun routeTag(route: String): String =
    when {
        route.startsWith("Bluetooth") -> "BLUETOOTH"
        route == "Audífonos con cable" -> "CABLE"
        route == "Altavoz del teléfono" -> "ALTAVOZ"
        else -> "USB"
    }

// ---------------------------------------------------------------- menú de un perfil

@Composable
internal fun ColumnScope.EqProfileMenuSheet(
    sheet: Sheet.EqProfileMenu,
    controller: SheetController,
) {
    val context = LocalContext.current
    val repo = context.container.equalizer
    val profiles by repo.profiles.collectAsStateWithLifecycle()
    var confirm by remember(sheet) { mutableStateOf(false) }
    val text = remember(sheet, profiles) { repo.exportAutoEq(sheet.name) }
    val saver =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            if (uri != null && text != null) {
                val ok = runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } != null }.getOrDefault(false)
                context.toast(if (ok) "Guardado en formato AutoEQ" else "No se pudo guardar el archivo")
                controller.close()
            }
        }

    SheetTitle(sheet.name)
    AnimatedContent(confirm, label = "confirm") { asking ->
        Column {
            if (!asking) {
                SheetRow(BI.Check, "Usar este perfil") {
                    repo.select(sheet.name)
                    controller.close()
                }
                SheetRow(BI.Edit, "Cambiar el nombre") { controller.open(Sheet.EqName(sheet.name)) }
                SheetRow(BI.PlaylistAdd, "Duplicar") {
                    if (!repo.duplicate(sheet.name)) context.toast("Ya tienes $MAX_PROFILES perfiles: borra alguno")
                    controller.close()
                }
                SheetRow(BI.Download, "Importar de AutoEQ en este perfil") { controller.open(Sheet.EqImport(sheet.name)) }
                if (text != null) {
                    SheetRow(BI.Download, "Exportar como archivo (ParametricEQ.txt)") {
                        saver.launch("${sheet.name} ParametricEQ.txt")
                    }
                    SheetRow(BI.Share, "Compartir o copiar el texto") {
                        copyText(context, text)
                        shareText(context, sheet.name, text)
                        controller.close()
                    }
                }
                if (profiles.size > 1) SheetRow(BI.Trash, "Borrar el perfil", danger = true) { confirm = true }
            } else {
                Text(
                    "¿Borrar el perfil «${sheet.name}»? No se puede deshacer.",
                    style = T.body,
                    color = LocalBismo.current.text,
                    modifier = Modifier.padding(start = 6.dp, bottom = 8.dp),
                )
                SheetRow(BI.Trash, "Sí, borrarlo", danger = true) {
                    repo.delete(sheet.name)
                    controller.close()
                }
                SheetRow(BI.Close, "No, dejarlo") { confirm = false }
            }
        }
    }
}

private fun copyText(
    context: Context,
    text: String,
) {
    runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("ParametricEQ.txt", text))
    }
}

private fun shareText(
    context: Context,
    name: String,
    text: String,
) {
    val send =
        Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "$name - ParametricEQ.txt")
            .putExtra(Intent.EXTRA_TEXT, text)
    runCatching { context.startActivity(Intent.createChooser(send, "Compartir el perfil").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

// ---------------------------------------------------------------- nombre (nuevo o renombrar)

@Composable
internal fun ColumnScope.EqNameSheet(
    sheet: Sheet.EqName,
    controller: SheetController,
) {
    val c = LocalBismo.current
    val context = LocalContext.current
    val repo = context.container.equalizer
    val renaming = sheet.old != null
    var name by remember(sheet) { mutableStateOf(sheet.old ?: repo.freeName("Mis audífonos")) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(250)
        runCatching { focus.requestFocus() }
    }
    val clean = EqProfile.clean(name)
    val taken = clean.isNotBlank() && !clean.equals(sheet.old, ignoreCase = true) && repo.exists(clean)

    fun submit() {
        if (clean.isBlank() || taken) return
        val old = sheet.old
        if (old != null) {
            repo.rename(old, clean)
        } else if (!repo.create(clean)) {
            context.toast("Ya tienes $MAX_PROFILES perfiles: borra alguno")
        }
        controller.close()
    }

    SheetTitle(if (renaming) "Cambiar el nombre" else "Perfil nuevo")
    NameField(name, { name = it }, "Por ejemplo: KZ AK6", Modifier.focusRequester(focus)) { submit() }
    Text(
        when {
            taken -> "Ya hay un perfil con ese nombre"
            renaming -> "Las salidas que usaban este perfil lo siguen usando."
            else -> "Empieza plano y paramétrico: añade bandas o importa de AutoEQ."
        },
        style = T.tiny,
        color = if (taken) c.err else c.muted,
        modifier = Modifier.padding(start = 6.dp, top = 8.dp, bottom = 12.dp),
    )
    PrimaryButton(
        if (renaming) "Guardar" else "Crear perfil",
        onClick = { submit() },
        modifier = Modifier.fillMaxWidth(),
        icon = BI.Check,
        enabled = clean.isNotBlank() && !taken,
    )
}

@Composable
private fun NameField(
    value: String,
    onChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    onDone: () -> Unit,
) {
    val c = LocalBismo.current
    BasicTextField(
        value = value,
        onValueChange = { if (it.length <= 40) onChange(it) },
        singleLine = true,
        textStyle = T.body.copy(color = c.text, fontSize = 16.sp),
        cursorBrush = SolidColor(c.accent),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = modifier.fillMaxWidth(),
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .glass(Corners.button, strong = true, shadow = false)
                    .padding(horizontal = 14.dp, vertical = 14.dp),
            ) {
                if (value.isEmpty()) Text(hint, style = T.body.copy(fontSize = 16.sp), color = c.muted)
                inner()
            }
        },
    )
}

// ---------------------------------------------------------------- importar de AutoEQ

@Composable
internal fun ColumnScope.EqImportSheet(
    sheet: Sheet.EqImport,
    controller: SheetController,
) {
    val c = LocalBismo.current
    val context = LocalContext.current
    val repo = context.container.equalizer
    var text by remember(sheet) { mutableStateOf("") }
    var name by remember(sheet) { mutableStateOf(sheet.target ?: "") }
    val parsed = remember(text) { AutoEq.parse(text) }
    val opener =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                val read =
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes().take(64 * 1024).toByteArray().toString(Charsets.UTF_8) }
                    }.getOrNull()
                if (read == null) context.toast("No se pudo leer el archivo") else text = read
                // Sin nombre todavía: se toma el del archivo ("KZ EDX Pro ParametricEQ.txt" → "KZ EDX Pro").
                if (name.isBlank()) {
                    val file = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: ""
                    name = file.replace("ParametricEQ", "", ignoreCase = true).trim(' ', '-', '_').take(40)
                }
            }
        }

    SheetTitle("Importar de AutoEQ")
    Text(
        "Pega el texto de “ParametricEQ.txt” de autoeq.app o ábrelo desde el teléfono.",
        style = T.small,
        color = c.muted,
        modifier = Modifier.padding(start = 6.dp, bottom = 10.dp),
    )
    BasicTextField(
        value = text,
        onValueChange = { if (it.length <= 64 * 1024) text = it },
        textStyle = T.small.copy(color = c.text, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 17.sp),
        cursorBrush = SolidColor(c.accent),
        modifier =
            Modifier
                .fillMaxWidth()
                .height(150.dp),
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .glass(Corners.button, strong = true, shadow = false)
                    .padding(12.dp),
            ) {
                if (text.isEmpty()) {
                    Text(
                        "Preamp: -6.2 dB\nFilter 1: ON LSC Fc 105 Hz Gain 4.5 dB Q 0.70\nFilter 2: ON PK Fc 160 Hz Gain -5.0 dB Q 0.80",
                        style = T.small.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 17.sp),
                        color = c.muted.copy(alpha = 0.6f),
                    )
                }
                inner()
            }
        },
    )
    Text(
        when {
            text.isBlank() -> "Se lee mientras pegas."
            parsed.ok -> "✓ Leído: ${parsed.summary()}"
            else -> "No encontré filtros. Cada línea debe verse como “Filter 1: ON PK Fc 160 Hz Gain -5.0 dB Q 0.80”."
        },
        style = T.tiny,
        color = if (parsed.ok) OK else if (text.isBlank()) c.muted else c.err,
        modifier = Modifier.padding(start = 6.dp, top = 8.dp, bottom = 10.dp),
    )
    NameField(name, { name = it }, "Nombre del perfil (por ejemplo: KZ EDX Pro)") {}
    val clean = EqProfile.clean(name)
    val replaces = clean.isNotBlank() && repo.exists(clean)
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SmallButton("Abrir archivo .txt", BI.Folder, Modifier.weight(1f)) {
            runCatching { opener.launch(arrayOf("text/plain", "text/*", "application/octet-stream")) }
        }
        SmallButton(
            if (replaces) "Guardar en «$clean»" else "Crear perfil",
            BI.Check,
            Modifier.weight(1.2f),
            filled = true,
            enabled = parsed.ok && clean.isNotBlank(),
        ) {
            if (repo.importAutoEq(clean, parsed)) {
                context.toast("Perfil «$clean» listo")
                controller.close()
            } else {
                context.toast("Ya tienes $MAX_PROFILES perfiles: borra alguno")
            }
        }
    }
    Text(
        "Si el nombre ya existe, se reemplaza ese perfil. Exportar escribe este mismo formato.",
        style = T.tiny,
        color = c.muted,
        modifier = Modifier.padding(start = 6.dp, top = 10.dp),
    )
}

// ---------------------------------------------------------------- hoja rápida (reproductor)

/** Desde el reproductor: A/B, cambiar de perfil y abrir el ecualizador completo. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.EqQuickSheet(
    sheet: Sheet.EqQuick,
    controller: SheetController,
) {
    val c = LocalBismo.current
    val repo = LocalContext.current.container.equalizer
    val eq by repo.state.collectAsStateWithLifecycle()
    val profiles by repo.profiles.collectAsStateWithLifecycle()
    val route by repo.currentRoute.collectAsStateWithLifecycle()

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Ecualizador", style = T.h2, color = c.text, modifier = Modifier.weight(1f).padding(start = 6.dp))
        if (eq.enabled) AbToggle(eq.compareOff, repo::setCompare, long = true)
    }
    Text(
        if (eq.enabled) route.ifBlank { "Perfil ${eq.profile}" } else "Apagado: la música suena sin cambios",
        style = T.small,
        color = c.muted,
        modifier = Modifier.padding(start = 6.dp, top = 2.dp, bottom = 12.dp),
    )
    if (!eq.enabled) {
        PrimaryButton("Encender el ecualizador", onClick = { repo.setEnabled(true) }, modifier = Modifier.fillMaxWidth(), icon = BI.Sliders)
        Spacer(Modifier.height(12.dp))
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        profiles.forEach { p ->
            val on = p.name == eq.profile
            Text(
                p.name,
                style = T.label,
                color = if (on) c.onAccent else c.text,
                maxLines = 1,
                modifier =
                    Modifier
                        .then(if (on) Modifier.clip(Corners.button).background(c.accent) else Modifier.glass(Corners.button, strong = true, shadow = false))
                        .clickable { repo.select(p.name) }
                        .padding(horizontal = 13.dp, vertical = 9.dp),
            )
        }
    }
    Spacer(Modifier.height(14.dp))
    SmallButton("Abrir el ecualizador completo", BI.Sliders, Modifier.fillMaxWidth()) {
        controller.close()
        sheet.onOpenFull()
    }
}

// ---------------------------------------------------------------- piezas compartidas

/**
 * Botón A/B: "A" = sin la curva (mismo preamp, mismo volumen), "B" = con la curva.
 * [long] muestra "A · sin EQ" / "B · con EQ".
 */
@Composable
internal fun AbToggle(
    compareOff: Boolean,
    onChange: (Boolean) -> Unit,
    long: Boolean = false,
) {
    val c = LocalBismo.current
    Row(
        Modifier
            .clip(Corners.button)
            .border(1.dp, c.muted.copy(alpha = 0.3f), Corners.button),
    ) {
        listOf(true to (if (long) "A · sin EQ" else "A"), false to (if (long) "B · con EQ" else "B")).forEach { (off, label) ->
            val on = compareOff == off
            Text(
                label,
                style = T.label.copy(fontWeight = FontWeight.Bold),
                color = if (on) c.onAccent else c.muted,
                modifier =
                    Modifier
                        .then(if (on) Modifier.background(c.accent) else Modifier)
                        .clickable { onChange(off) }
                        .padding(horizontal = 13.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun SmallButton(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val c = LocalBismo.current
    Row(
        modifier
            .then(if (filled) Modifier.clip(Corners.button).background(if (enabled) c.accent else c.muted.copy(alpha = 0.3f)) else Modifier.glass(Corners.button, strong = true, shadow = false))
            .clip(Corners.button)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 10.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (filled) c.onAccent else c.text, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, style = T.label, color = if (filled) c.onAccent else c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun sheetSwitchColors() =
    LocalBismo.current.let { c ->
        SwitchDefaults.colors(
            checkedTrackColor = c.accent,
            checkedThumbColor = c.onAccent,
            uncheckedTrackColor = c.track,
            uncheckedBorderColor = Color.Transparent,
        )
    }

private val WARN = Color(0xFFE0A040)
private val OK = Color(0xFF4CB874)

private fun fmtDb(db: Float): String {
    val v = (db * 10f).toInt() / 10f
    if (abs(v) < 0.05f) return "0"
    return (if (v > 0) "+" else "−") + String.format(Locale.forLanguageTag("es"), if (v == v.toInt().toFloat()) "%.0f" else "%.1f", abs(v))
}

// ---------------------------------------------------------------- detalles del DAC

/** Lo que el DAC USB conectado le dice a Android, sin resumir. */
@Composable
internal fun ColumnScope.DacDetailsSheet() {
    val c = LocalBismo.current
    val app = LocalContext.current.container
    val dac by app.outputs.dac.collectAsStateWithLifecycle()
    val routed by RoutedOutput.state.collectAsStateWithLifecycle()
    val fromSystem by app.outputs.routeFromSystem.collectAsStateWithLifecycle()
    val usbRoute by app.outputs.usbRoute.collectAsStateWithLifecycle()
    val d = dac
    SheetTitle(d?.name ?: "DAC USB")
    if (d == null) {
        Text(
            "No hay un DAC USB conectado.",
            style = T.body,
            color = c.muted,
            modifier = Modifier.padding(start = 6.dp, bottom = 8.dp),
        )
        return
    }
    val maxH = (LocalConfiguration.current.screenHeightDp * 0.6f).dp
    Column(
        Modifier
            .heightIn(max = maxH)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DetailBlock(
            "Tipo",
            when (d.type) {
                android.media.AudioDeviceInfo.TYPE_USB_HEADSET -> "Audífonos USB (USB headset)"
                else -> "Dispositivo de audio USB (USB device)"
            } + " · id ${d.id}",
        )
        DetailBlock(
            "Frecuencias",
            if (d.rates.isEmpty()) "Acepta cualquier frecuencia (según Android)" else d.rates.joinToString(" · ") { rateText(it) },
        )
        DetailBlock(
            "Formatos",
            if (d.encodings.isEmpty()) "Android no dice qué formatos acepta" else d.encodings.joinToString(" · ") { formatText(it) },
        )
        DetailBlock(
            "Canales",
            if (d.channels.isEmpty()) "Cualquier número de canales (según Android)" else d.channels.joinToString(" · ") { if (it == 1) "1 (mono)" else if (it == 2) "2 (estéreo)" else "$it" },
        )
        DetailBlock(
            "Bit perfect",
            when {
                android.os.Build.VERSION.SDK_INT < 34 -> "Disponible desde Android 14 (este teléfono tiene Android ${android.os.Build.VERSION.RELEASE})"
                d.bitPerfect.isEmpty() -> "Este DAC no lo ofrece en Android"
                else -> d.bitPerfect.joinToString("\n") { "${rateText(it.sampleRate)} · ${formatText(it.encoding)} · ${it.channels} canales" }
            },
        )
        val r = routed
        DetailBlock(
            "Ahora",
            when {
                usbRoute != d.name -> "La música no está saliendo por este DAC"
                r != null && fromSystem -> "✓ Android abrió la salida a ${rateText(r.sampleRate)} · ${formatText(r.encoding)} · ${r.channels} canales"
                else -> "≈ Todavía no hay datos de Android: pon a sonar una canción"
            },
        )
        Text(
            "Todo esto es lo que el DAC le dice a Android. En Android 12 la frecuencia final a la que trabaja el DAC la decide el sistema y no se puede leer.",
            style = T.tiny,
            color = c.muted,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

@Composable
private fun DetailBlock(
    title: String,
    text: String,
) {
    val c = LocalBismo.current
    Column(
        Modifier
            .fillMaxWidth()
            .glass(Corners.button, strong = true, shadow = false)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(title, style = T.label, color = c.accent)
        Spacer(Modifier.height(3.dp))
        Text(text, style = T.small, color = c.text)
    }
}

private fun rateText(hz: Int): String =
    if (hz % 1000 == 0) "${hz / 1000} kHz" else String.format(Locale.US, "%.1f kHz", hz / 1000f).replace('.', ',')

/** Formato de `android.media.AudioFormat.ENCODING_*` en palabras. */
private fun formatText(encoding: Int): String =
    when (encoding) {
        android.media.AudioFormat.ENCODING_PCM_16BIT -> "16 bits"
        android.media.AudioFormat.ENCODING_PCM_24BIT_PACKED -> "24 bits"
        android.media.AudioFormat.ENCODING_PCM_32BIT -> "32 bits"
        android.media.AudioFormat.ENCODING_PCM_FLOAT -> "32 bits float"
        android.media.AudioFormat.ENCODING_PCM_8BIT -> "8 bits"
        else -> "formato $encoding"
    }
