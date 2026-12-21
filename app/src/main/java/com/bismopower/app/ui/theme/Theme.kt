package com.bismopower.app.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.bismopower.app.R

/** Estilo visual general de los paneles, barras y fondos de la app (Ajustes → Apariencia). */
enum class VisualStyle(
    val id: String,
    val label: String,
    val summary: String,
) {
    BRUMA("BRUMA", "Bruma", "Vidrio esmerilado suave"),
    LIQUID("LIQUID", "Liquid Glass", "Refracción curva y borde líquido"),
    MINIMAL("MINIMAL", "Minimalista", "Plano, limpio y sin desenfoques"),
    OLED("OLED", "OLED Puro", "Negro absoluto #000000"),
    ;

    companion object {
        fun of(id: String): VisualStyle = entries.firstOrNull { it.id == id } ?: BRUMA
    }
}

/** Colores de BismoPower: fondo con manchas de color y paneles de vidrio translúcido o planos. */
data class BismoColors(
    val dark: Boolean,
    val bg: Color,
    val blobs: List<Color>,
    val glass: Color,
    val glassStrong: Color,
    val solid: Color,
    val border: Color,
    val selected: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    /** Color del texto y los íconos que van encima del acento (botones llenos). */
    val onAccent: Color,
    val accentSoft: Color,
    val ok: Color,
    val err: Color,
    val track: Color,
)

/**
 * Un tema de color: el acento y las cuatro manchas del fondo, en versión clara y oscura.
 * Todo lo demás (vidrio, textos, bordes) se adapta según el [VisualStyle].
 */
data class ColorTheme(
    val id: String,
    val name: String,
    val lightAccent: Color,
    val darkAccent: Color,
    val lightBlobs: List<Color>,
    val darkBlobs: List<Color>,
    val lightOnAccent: Color = Color.White,
    val darkOnAccent: Color = Color(0xFF0B0F1A),
)

/** Usa los colores del fondo de pantalla (Material You). Solo existe desde Android 12. */
const val DYNAMIC_THEME = "DINAMICO"

val dynamicSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

val COLOR_THEMES =
    listOf(
        ColorTheme(
            id = "BRUMA",
            name = "Bruma",
            lightAccent = Color(0xFF4B5BFF),
            darkAccent = Color(0xFF8B98FF),
            lightBlobs = listOf(Color(0xFFB9D2FF), Color(0xFFD8C8FF), Color(0xFFFFDCE9), Color(0xFFC6F0E4)),
            darkBlobs = listOf(Color(0xFF26357A), Color(0xFF3E2A6E), Color(0xFF4A2140), Color(0xFF0F4A40)),
            darkOnAccent = Color.White,
        ),
        ColorTheme(
            id = "OCEANO",
            name = "Océano",
            lightAccent = Color(0xFF0A7FBF),
            darkAccent = Color(0xFF5CC8F5),
            lightBlobs = listOf(Color(0xFFB3E1FF), Color(0xFFBDEFEA), Color(0xFFC9D6FF), Color(0xFFD3F4FF)),
            darkBlobs = listOf(Color(0xFF0B3A5C), Color(0xFF0E4A52), Color(0xFF1A2F6B), Color(0xFF08404A)),
        ),
        ColorTheme(
            id = "ATARDECER",
            name = "Atardecer",
            lightAccent = Color(0xFFD9480F),
            darkAccent = Color(0xFFFF9D5C),
            lightBlobs = listOf(Color(0xFFFFD6BC), Color(0xFFFFCFDB), Color(0xFFFFE6B3), Color(0xFFF3D0FF)),
            darkBlobs = listOf(Color(0xFF6B2A12), Color(0xFF5E1F3A), Color(0xFF5C4210), Color(0xFF4A1E52)),
        ),
        ColorTheme(
            id = "BOSQUE",
            name = "Bosque",
            lightAccent = Color(0xFF1B8655),
            darkAccent = Color(0xFF5FD49A),
            lightBlobs = listOf(Color(0xFFC2EDD3), Color(0xFFDDF1C0), Color(0xFFC0E7E4), Color(0xFFE6EFC2)),
            darkBlobs = listOf(Color(0xFF0F4A30), Color(0xFF2E4A12), Color(0xFF0E4446), Color(0xFF1F3D1F)),
        ),
        ColorTheme(
            id = "UVA",
            name = "Uva",
            lightAccent = Color(0xFF8B3FD9),
            darkAccent = Color(0xFFC08CFF),
            lightBlobs = listOf(Color(0xFFE2CCFF), Color(0xFFFFCCEE), Color(0xFFD6D0FF), Color(0xFFF2D4FF)),
            darkBlobs = listOf(Color(0xFF3E1A6E), Color(0xFF5A1A4E), Color(0xFF2A2470), Color(0xFF4A1460)),
        ),
        ColorTheme(
            id = "CEREZA",
            name = "Cereza",
            lightAccent = Color(0xFFD12F48),
            darkAccent = Color(0xFFFF7A8C),
            lightBlobs = listOf(Color(0xFFFFCCD5), Color(0xFFFFD8C6), Color(0xFFF5C8E0), Color(0xFFFFE0E6)),
            darkBlobs = listOf(Color(0xFF5E1422), Color(0xFF5A2A14), Color(0xFF4E1438), Color(0xFF3E0F1A)),
        ),
        ColorTheme(
            id = "ORO",
            name = "Oro Hi-Fi",
            lightAccent = Color(0xFFB77908),
            darkAccent = Color(0xFFF4C96B),
            lightBlobs = listOf(Color(0xFFFFEAB3), Color(0xFFFFD9A8), Color(0xFFFCE8C8), Color(0xFFFFF2C6)),
            darkBlobs = listOf(Color(0xFF5C3D08), Color(0xFF4A2810), Color(0xFF4E3B10), Color(0xFF3B2408)),
            darkOnAccent = Color(0xFF1A1100),
        ),
        ColorTheme(
            id = "SAKURA",
            name = "Sakura",
            lightAccent = Color(0xFFC92A76),
            darkAccent = Color(0xFFFF85C0),
            lightBlobs = listOf(Color(0xFFFFC9E3), Color(0xFFF2CCFF), Color(0xFFFFD6E0), Color(0xFFFFE2F0)),
            darkBlobs = listOf(Color(0xFF5E163C), Color(0xFF481A58), Color(0xFF54142E), Color(0xFF3D1444)),
            darkOnAccent = Color(0xFF240614),
        ),
        ColorTheme(
            id = "ARTICO",
            name = "Ártico",
            lightAccent = Color(0xFF0D8A7E),
            darkAccent = Color(0xFF5EEAD4),
            lightBlobs = listOf(Color(0xFFB8F5EA), Color(0xFFC2E9FF), Color(0xFFC8F7DC), Color(0xFFD4F4FA)),
            darkBlobs = listOf(Color(0xFF0A4A48), Color(0xFF0E3B5E), Color(0xFF0A4436), Color(0xFF0C364C)),
            darkOnAccent = Color(0xFF04221F),
        ),
        ColorTheme(
            id = "ZAFIRO",
            name = "Zafiro",
            lightAccent = Color(0xFF1D4ED8),
            darkAccent = Color(0xFF60A5FA),
            lightBlobs = listOf(Color(0xFFBFDBFE), Color(0xFFC7D2FE), Color(0xFFBAE6FD), Color(0xFFDDD6FE)),
            darkBlobs = listOf(Color(0xFF102C7A), Color(0xFF1E2268), Color(0xFF0C3868), Color(0xFF172554)),
            darkOnAccent = Color(0xFF061533),
        ),
        ColorTheme(
            id = "LAVANDA",
            name = "Lavanda",
            lightAccent = Color(0xFF6D4AFF),
            darkAccent = Color(0xFFC4B5FD),
            lightBlobs = listOf(Color(0xFFDDD6FE), Color(0xFFF3D8FF), Color(0xFFCFE0FF), Color(0xFFE9D5FF)),
            darkBlobs = listOf(Color(0xFF3B2278), Color(0xFF4C1D6E), Color(0xFF242B70), Color(0xFF381A5E)),
            darkOnAccent = Color(0xFF160D33),
        ),
        ColorTheme(
            id = "COBRE",
            name = "Cobre",
            lightAccent = Color(0xFFB44B22),
            darkAccent = Color(0xFFF59A73),
            lightBlobs = listOf(Color(0xFFFFD5C2), Color(0xFFFFE4C4), Color(0xFFFAD1D1), Color(0xFFF5DEC9)),
            darkBlobs = listOf(Color(0xFF5E2612), Color(0xFF4E1D26), Color(0xFF523214), Color(0xFF421C14)),
            darkOnAccent = Color(0xFF240E05),
        ),
        ColorTheme(
            id = "LIMA",
            name = "Lima",
            lightAccent = Color(0xFF458B00),
            darkAccent = Color(0xFFB6F542),
            lightBlobs = listOf(Color(0xFFDCFCC0), Color(0xFFC4F5DC), Color(0xFFEAF9B8), Color(0xFFCFF7E8)),
            darkBlobs = listOf(Color(0xFF264A08), Color(0xFF0E4432), Color(0xFF33480C), Color(0xFF143C24)),
            darkOnAccent = Color(0xFF112100),
        ),
        ColorTheme(
            id = "GRAFITO",
            name = "Grafito",
            lightAccent = Color(0xFF353D4D),
            darkAccent = Color(0xFFE2E2E6),
            lightBlobs = listOf(Color(0xFFDCE0E7), Color(0xFFE7E7EB), Color(0xFFD3D8E1), Color(0xFFEBEDF1)),
            darkBlobs = listOf(Color(0xFF1E1E22), Color(0xFF26262A), Color(0xFF1A1A1D), Color(0xFF2A2A2E)),
        ),
        ColorTheme(
            id = "MONOCROMO",
            name = "Monocromo",
            lightAccent = Color(0xFF111318),
            darkAccent = Color(0xFFF7F8FA),
            lightBlobs = listOf(Color(0xFFE4E6EC), Color(0xFFECEEF2), Color(0xFFDFE2E9), Color(0xFFF1F2F6)),
            darkBlobs = listOf(Color(0xFF1A1B20), Color(0xFF222328), Color(0xFF141519), Color(0xFF25262C)),
            lightOnAccent = Color.White,
            darkOnAccent = Color(0xFF0A0B0E),
        ),
    )

private fun lightColors(
    accent: Color,
    onAccent: Color,
    blobs: List<Color>,
    style: VisualStyle = VisualStyle.BRUMA,
): BismoColors =
    when (style) {
        VisualStyle.MINIMAL ->
            BismoColors(
                dark = false,
                bg = Color(0xFFF6F6F3),
                blobs = emptyList(),
                glass = Color(0xFFFFFFFF),
                glassStrong = Color(0xFFFFFFFF),
                solid = Color(0xFFFFFFFF),
                border = Color(0xFFE1E4EC),
                selected = Color(0xFFECEEF4),
                text = Color(0xFF111318),
                muted = Color(0xFF606775),
                accent = accent,
                onAccent = onAccent,
                accentSoft = accent.copy(alpha = 0.11f),
                ok = Color(0xFF13A58E),
                err = Color(0xFFE5484D),
                track = Color(0x14111318),
            )
        VisualStyle.LIQUID ->
            BismoColors(
                dark = false,
                bg = Color(0xFFEAF0FA),
                blobs = blobs,
                glass = Color(0x78FFFFFF),
                glassStrong = Color(0x9EFFFFFF),
                solid = Color(0xE0FFFFFF),
                border = Color(0xF5FFFFFF),
                selected = Color(0xEBFFFFFF),
                text = Color(0xFF101624),
                muted = Color(0xFF545E72),
                accent = accent,
                onAccent = onAccent,
                accentSoft = accent.copy(alpha = 0.14f),
                ok = Color(0xFF13A58E),
                err = Color(0xFFE5484D),
                track = Color(0x16121826),
            )
        else ->
            BismoColors(
                dark = false,
                bg = Color(0xFFEEF1F7),
                blobs = blobs,
                glass = Color(0x9EFFFFFF), // blanco 62 %
                glassStrong = Color(0xBFFFFFFF),
                solid = Color(0xD9FFFFFF), // sin desenfoque: 85 %
                border = Color(0xE6FFFFFF), // blanco 90 %
                selected = Color(0xFFFFFFFF),
                text = Color(0xFF121826),
                muted = Color(0xFF5B6475),
                accent = accent,
                onAccent = onAccent,
                accentSoft = accent.copy(alpha = 0.12f),
                ok = Color(0xFF13A58E),
                err = Color(0xFFE5484D),
                track = Color(0x14121826),
            )
    }

private fun darkColors(
    accent: Color,
    onAccent: Color,
    blobs: List<Color>,
    style: VisualStyle = VisualStyle.BRUMA,
): BismoColors =
    when (style) {
        VisualStyle.OLED ->
            BismoColors(
                dark = true,
                bg = Color(0xFF000000),
                blobs = emptyList(),
                glass = Color(0xFF070709),
                glassStrong = Color(0xFF0B0B0F),
                solid = Color(0xFF070709),
                border = Color(0x24FFFFFF),
                selected = Color(0xFF181920),
                text = Color(0xFFF4F6FB),
                muted = Color(0xFF969AA6),
                accent = accent,
                onAccent = onAccent,
                accentSoft = accent.copy(alpha = 0.18f),
                ok = Color(0xFF3CCFB4),
                err = Color(0xFFFF6B6F),
                track = Color(0x1FFFFFFF),
            )
        VisualStyle.MINIMAL ->
            BismoColors(
                dark = true,
                bg = Color(0xFF0E1014),
                blobs = emptyList(),
                glass = Color(0xFF16181E),
                glassStrong = Color(0xFF1B1E26),
                solid = Color(0xFF16181E),
                border = Color(0xFF262A34),
                selected = Color(0xFF252934),
                text = Color(0xFFF2F4F8),
                muted = Color(0xFF8E95A5),
                accent = accent,
                onAccent = onAccent,
                accentSoft = accent.copy(alpha = 0.15f),
                ok = Color(0xFF3CCFB4),
                err = Color(0xFFFF6B6F),
                track = Color(0x1AFFFFFF),
            )
        VisualStyle.LIQUID ->
            BismoColors(
                dark = true,
                bg = Color(0xFF05070E),
                blobs = blobs,
                glass = Color(0x17FFFFFF),
                glassStrong = Color(0x24FFFFFF),
                solid = Color(0xD910131C),
                border = Color(0x3DFFFFFF),
                selected = Color(0x36FFFFFF),
                text = Color(0xFFF2F5FC),
                muted = Color(0xFFA4ACC0),
                accent = accent,
                onAccent = onAccent,
                accentSoft = accent.copy(alpha = 0.20f),
                ok = Color(0xFF3CCFB4),
                err = Color(0xFFFF6B6F),
                track = Color(0x22FFFFFF),
            )
        else ->
            BismoColors(
                dark = true,
                bg = Color(0xFF050507), // casi negro puro (antes era azul oscuro)
                blobs = blobs,
                glass = Color(0x12FFFFFF), // blanco 7 %
                glassStrong = Color(0x1CFFFFFF),
                solid = Color(0xD9141416), // sin desenfoque: 85 %
                border = Color(0x1FFFFFFF), // blanco 12 %
                selected = Color(0x2EFFFFFF),
                text = Color(0xFFEEF1F8),
                muted = Color(0xFFA0A0A8),
                accent = accent,
                onAccent = onAccent,
                accentSoft = accent.copy(alpha = 0.16f),
                ok = Color(0xFF3CCFB4),
                err = Color(0xFFFF6B6F),
                track = Color(0x1FFFFFFF),
            )
    }

fun bismoColors(
    theme: ColorTheme,
    dark: Boolean,
    style: VisualStyle = VisualStyle.BRUMA,
): BismoColors =
    if (dark) {
        darkColors(theme.darkAccent, theme.darkOnAccent, theme.darkBlobs, style)
    } else {
        lightColors(theme.lightAccent, theme.lightOnAccent, theme.lightBlobs, style)
    }

val LightBismo = bismoColors(COLOR_THEMES[0], dark = false)
val DarkBismo = bismoColors(COLOR_THEMES[0], dark = true)

val LocalBismo = staticCompositionLocalOf { LightBismo }

/** La versión oscura del tema actual (el reproductor siempre es oscuro). */
val LocalBismoDark = staticCompositionLocalOf { DarkBismo }

/** Estilo visual activo (Bruma, Liquid Glass, Minimalista u OLED Puro). */
val LocalVisualStyle = staticCompositionLocalOf { VisualStyle.BRUMA }

/** true = paneles sólidos sin desenfoque (Android 8 a 11, "Reducir transparencia", Minimalista u OLED). */
val LocalSolid = staticCompositionLocalOf { false }

/** true = el usuario activó manualmente "Reducir transparencia" en Ajustes. */
val LocalReduceTransparency = staticCompositionLocalOf { false }

/** El desenfoque real (RenderEffect) solo es eficiente desde Android 12. */
val blurSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

val Inter =
    FontFamily(
        Font(R.font.inter_regular, FontWeight.Normal),
        Font(R.font.inter_medium, FontWeight.Medium),
        Font(R.font.inter_semibold, FontWeight.SemiBold),
        Font(R.font.inter_bold, FontWeight.Bold),
    )

/** Estilos de texto usados en toda la app (iguales a Bruma). */
object T {
    val h1 = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 28.sp, letterSpacing = (-0.6).sp)
    val h2 = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, letterSpacing = (-0.2).sp)
    val title = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    val body = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp)
    val small = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 12.sp)
    val tiny = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 11.sp)
    val label = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
    val overline = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 0.8.sp)
    val big = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 22.sp, letterSpacing = (-0.4).sp)
}

private fun TextStyle.inter() = copy(fontFamily = Inter)

private val BaseTypography = Typography()
private val BismoTypography =
    Typography(
        displayLarge = BaseTypography.displayLarge.inter(),
        displayMedium = BaseTypography.displayMedium.inter(),
        displaySmall = BaseTypography.displaySmall.inter(),
        headlineLarge = BaseTypography.headlineLarge.inter(),
        headlineMedium = BaseTypography.headlineMedium.inter(),
        headlineSmall = BaseTypography.headlineSmall.inter(),
        titleLarge = BaseTypography.titleLarge.inter(),
        titleMedium = BaseTypography.titleMedium.inter(),
        titleSmall = BaseTypography.titleSmall.inter(),
        bodyLarge = BaseTypography.bodyLarge.inter(),
        bodyMedium = BaseTypography.bodyMedium.inter(),
        bodySmall = BaseTypography.bodySmall.inter(),
        labelLarge = BaseTypography.labelLarge.inter(),
        labelMedium = BaseTypography.labelMedium.inter(),
        labelSmall = BaseTypography.labelSmall.inter(),
    )

/** Busca el tema de color guardado; si es el de fondo de pantalla, lo arma con Material You. */
@Composable
private fun resolveColorTheme(id: String): ColorTheme {
    val context = LocalContext.current
    if (id == DYNAMIC_THEME && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        return remember(context) {
            val l = dynamicLightColorScheme(context)
            val d = dynamicDarkColorScheme(context)
            ColorTheme(
                id = DYNAMIC_THEME,
                name = "Fondo de pantalla",
                lightAccent = l.primary,
                darkAccent = d.primary,
                lightBlobs = listOf(l.primaryContainer, l.tertiaryContainer, l.secondaryContainer, l.primaryContainer),
                darkBlobs = listOf(d.primaryContainer, d.tertiaryContainer, d.secondaryContainer, d.primaryContainer),
                lightOnAccent = l.onPrimary,
                darkOnAccent = d.onPrimary,
            )
        }
    }
    return COLOR_THEMES.firstOrNull { it.id == id } ?: COLOR_THEMES[0]
}

@Composable
fun BismoTheme(
    theme: String,
    colorTheme: String,
    reduceTransparency: Boolean,
    visualStyle: String = "BRUMA",
    content: @Composable () -> Unit,
) {
    val vStyle = VisualStyle.of(visualStyle)
    // OLED Puro fuerza siempre el modo oscuro con negro #000000 absoluto.
    val dark =
        when {
            vStyle == VisualStyle.OLED -> true
            theme == "LIGHT" -> false
            theme == "DARK" -> true
            else -> isSystemInDarkTheme()
        }
    val palette = resolveColorTheme(colorTheme)
    val base = bismoColors(palette, dark, vStyle)
    val darkBase = bismoColors(palette, dark = true, vStyle)

    val flatStyle = vStyle == VisualStyle.MINIMAL || vStyle == VisualStyle.OLED
    val c =
        if (reduceTransparency && !flatStyle) {
            base.copy(solid = if (dark) Color(0xFF141416) else Color.White)
        } else {
            base
        }

    val scheme =
        if (dark) {
            darkColorScheme(
                primary = c.accent,
                onPrimary = c.onAccent,
                secondary = c.ok,
                error = c.err,
                background = c.bg,
                onBackground = c.text,
                surface = if (vStyle == VisualStyle.OLED) Color(0xFF070709) else Color(0xFF121214),
                onSurface = c.text,
                surfaceVariant = if (vStyle == VisualStyle.OLED) Color(0xFF0E0E12) else Color(0xFF1A1A1E),
                onSurfaceVariant = c.muted,
                surfaceContainer = if (vStyle == VisualStyle.OLED) Color(0xFF0A0A0D) else Color(0xFF161618),
                surfaceContainerHigh = if (vStyle == VisualStyle.OLED) Color(0xFF121216) else Color(0xFF1C1C20),
                outline = c.border,
            )
        } else {
            lightColorScheme(
                primary = c.accent,
                onPrimary = c.onAccent,
                secondary = c.ok,
                error = c.err,
                background = c.bg,
                onBackground = c.text,
                surface = if (vStyle == VisualStyle.MINIMAL) Color.White else Color(0xFFF8F9FC),
                onSurface = c.text,
                surfaceVariant = Color(0xFFE9ECF4),
                onSurfaceVariant = c.muted,
                surfaceContainer = Color(0xFFF3F5FA),
                surfaceContainerHigh = Color(0xFFF7F8FC),
                outline = c.border,
            )
        }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }

    val solid = flatStyle || reduceTransparency || !blurSupported
    CompositionLocalProvider(
        LocalBismo provides c,
        LocalBismoDark provides darkBase,
        LocalVisualStyle provides vStyle,
        LocalSolid provides solid,
        LocalReduceTransparency provides reduceTransparency,
    ) {
        MaterialTheme(colorScheme = scheme, typography = BismoTypography, content = content)
    }
}
