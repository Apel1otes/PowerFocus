package dev.powerfocus.theme

import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import dev.powerfulcalendar.ui.v2.AxisPalette
import dev.powerfulcalendar.ui.v2.SkinVisualTokens

enum class AppearanceMode(val label: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色"),
    DARK("深色")
}

enum class UiTextScale(val label: String, val scale: Float) {
    COMPACT("紧凑", 0.94f),
    STANDARD("标准", 1.0f),
    COMFORTABLE("大字护眼", 1.12f)
}

enum class Handedness(val label: String) {
    RIGHT("右手习惯"),
    LEFT("左手习惯")
}

@Immutable
data class CuratedSkin(
    val id: String,
    val name: String,
    val subtitle: String,
    val cardRadiusDp: Float,
    val barRadiusDp: Float,
    val lightColors: ColorScheme,
    val darkColors: ColorScheme,
    val lightAxis: AxisPalette,
    val darkAxis: AxisPalette,
    /** Four representative swatch colors for the skin gallery preview card. */
    val previewSwatches: List<Color>
) {
    fun visualTokens(fontScale: Float): SkinVisualTokens = SkinVisualTokens(
        cardRadiusDp = cardRadiusDp.coerceIn(12f, 40f),
        barRadiusDp = barRadiusDp.coerceIn(8f, 32f),
        pointLineDp = 2f,
        fontScale = fontScale.coerceIn(0.85f, 1.20f)
    )
}

/**
 * Six studio-curated visual skins for PowerFocus (GPL-2.0).
 * Every regular text/background pair is tuned for >= 4.5:1 readability in both light and dark modes,
 * while High Contrast targets AAA clarity for bright sunlight and accessibility.
 */
object PowerFocusSkins {

    val ClearGlass = CuratedSkin(
        id = "clear-glass",
        name = "Clear 极简玻璃",
        subtitle = "Apple iOS × Liquid Glass",
        cardRadiusDp = 22f,
        barRadiusDp = 28f,
        lightColors = lightColorScheme(
            primary = Color(0xFF006AE6),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFE0EEFF),
            onPrimaryContainer = Color(0xFF003B82),
            secondary = Color(0xFF006AE6),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFE3F0FF),
            onSecondaryContainer = Color(0xFF004599),
            tertiary = Color(0xFF0B789E),
            onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFDDF4FC),
            onTertiaryContainer = Color(0xFF064C66),
            background = Color(0xFFFFFFFF),
            onBackground = Color(0xFF000000),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF000000),
            surfaceVariant = Color(0xFFEBEBF0),
            onSurfaceVariant = Color(0xFF5A5A60),
            surfaceContainerLow = Color(0xFFF7F7FA),
            surfaceContainer = Color(0xFFF2F2F7),
            surfaceContainerHigh = Color(0xFFEBEBF0),
            surfaceContainerHighest = Color(0xFFE2E2E8),
            outline = Color(0xFF8E8E93),
            outlineVariant = Color(0xFFD1D1D6),
            error = Color(0xFFD7261E),
            onError = Color(0xFFFFFFFF)
        ),
        darkColors = darkColorScheme(
            primary = Color(0xFF3A9BFF),
            onPrimary = Color(0xFF001C3D),
            primaryContainer = Color(0xFF0D2F5E),
            onPrimaryContainer = Color(0xFFD6E9FF),
            secondary = Color(0xFF3A9BFF),
            onSecondary = Color(0xFF001C3D),
            secondaryContainer = Color(0xFF0D2F5E),
            onSecondaryContainer = Color(0xFFD6E9FF),
            tertiary = Color(0xFF64D2FF),
            onTertiary = Color(0xFF002636),
            tertiaryContainer = Color(0xFF0D3547),
            onTertiaryContainer = Color(0xFFC8F0FF),
            background = Color(0xFF000000),
            onBackground = Color(0xFFFFFFFF),
            surface = Color(0xFF1C1C1E),
            onSurface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFF2C2C2E),
            onSurfaceVariant = Color(0xFFA8A8B0),
            surfaceContainerLow = Color(0xFF121214),
            surfaceContainer = Color(0xFF000000),
            surfaceContainerHigh = Color(0xFF1C1C1E),
            surfaceContainerHighest = Color(0xFF2C2C2E),
            outline = Color(0xFF787880),
            outlineVariant = Color(0xFF38383A),
            error = Color(0xFFFF453A),
            onError = Color(0xFF3B0603)
        ),
        lightAxis = AxisPalette(
            alarm = Color(0xFF7A29A8),
            activity = Color(0xFF197A32),
            deadline = Color(0xFF995700),
            nowLine = Color(0xFFD7261E),
            gridLine = Color(0x163C3C43),
            glassFill = Color(0x9EFFFFFF),
            glassBorder = Color(0x30FFFFFF),
            glassHighlight = Color(0xFAFFFFFF)
        ),
        darkAxis = AxisPalette(
            alarm = Color(0xFFBF5AF2),
            activity = Color(0xFF30D158),
            deadline = Color(0xFFFF9F0A),
            nowLine = Color(0xFFFF453A),
            gridLine = Color(0x20FFFFFF),
            glassFill = Color(0x9022242C),
            glassBorder = Color(0x32FFFFFF),
            glassHighlight = Color(0x6BFFFFFF)
        ),
        previewSwatches = listOf(Color(0xFFF2F2F7), Color(0xFF007AFF), Color(0xFFAF52DE), Color(0xFFFF3B30))
    )

    val PaperNotebook = CuratedSkin(
        id = "paper-notebook",
        name = "纸白手账",
        subtitle = "温润纸感 · 安静清晰",
        cardRadiusDp = 16f,
        barRadiusDp = 14f,
        lightColors = lightColorScheme(
            primary = Color(0xFF2563EB),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFE9F0FE),
            onPrimaryContainer = Color(0xFF133A8A),
            secondary = Color(0xFF0F766E),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFD9F2EE),
            onSecondaryContainer = Color(0xFF0A3D38),
            tertiary = Color(0xFFB45309),
            onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFFDF3E2),
            onTertiaryContainer = Color(0xFF7C3706),
            background = Color(0xFFFAF9F6),
            onBackground = Color(0xFF242622),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF242622),
            surfaceVariant = Color(0xFFF1EFEA),
            onSurfaceVariant = Color(0xFF575B54),
            surfaceContainerLow = Color(0xFFFFFFFF),
            surfaceContainer = Color(0xFFF4F2ED),
            surfaceContainerHigh = Color(0xFFECEAE3),
            surfaceContainerHighest = Color(0xFFE4E2DC),
            outline = Color(0xFF8C8E86),
            outlineVariant = Color(0xFFE0DDD5),
            error = Color(0xFFB91C1C),
            onError = Color(0xFFFFFFFF)
        ),
        darkColors = darkColorScheme(
            primary = Color(0xFF82B6FF),
            onPrimary = Color(0xFF0B2454),
            primaryContainer = Color(0xFF22304A),
            onPrimaryContainer = Color(0xFFDCE8FF),
            secondary = Color(0xFF5EEAD4),
            onSecondary = Color(0xFF08312C),
            secondaryContainer = Color(0xFF1A3A36),
            onSecondaryContainer = Color(0xFFCCFBF1),
            tertiary = Color(0xFFF6C177),
            onTertiary = Color(0xFF3E2307),
            tertiaryContainer = Color(0xFF332818),
            onTertiaryContainer = Color(0xFFF7CA88),
            background = Color(0xFF1C1D1B),
            onBackground = Color(0xFFF2F2EE),
            surface = Color(0xFF252724),
            onSurface = Color(0xFFF2F2EE),
            surfaceVariant = Color(0xFF2E312D),
            onSurfaceVariant = Color(0xFFB4B7AE),
            surfaceContainerLow = Color(0xFF232522),
            surfaceContainer = Color(0xFF282A27),
            surfaceContainerHigh = Color(0xFF2F322E),
            surfaceContainerHighest = Color(0xFF383B36),
            outline = Color(0xFF868A81),
            outlineVariant = Color(0xFF3D403A),
            error = Color(0xFFFCA5A5),
            onError = Color(0xFF591414)
        ),
        lightAxis = AxisPalette(
            alarm = Color(0xFF2563EB),
            activity = Color(0xFF0F766E),
            deadline = Color(0xFFB45309),
            nowLine = Color(0xFF2563EB),
            gridLine = Color(0x18242622),
            glassFill = Color(0xF5FFFFFF),
            glassBorder = Color(0x559B988E),
            glassHighlight = Color(0x66FFFFFF)
        ),
        darkAxis = AxisPalette(
            alarm = Color(0xFF82B6FF),
            activity = Color(0xFF5EEAD4),
            deadline = Color(0xFFF6C177),
            nowLine = Color(0xFF82B6FF),
            gridLine = Color(0x24F2F2EE),
            glassFill = Color(0xEB252724),
            glassBorder = Color(0x66787E73),
            glassHighlight = Color(0x18FFFFFF)
        ),
        previewSwatches = listOf(Color(0xFFFAF9F6), Color(0xFF2563EB), Color(0xFF0F766E), Color(0xFFB45309))
    )

    val FrostGlass = CuratedSkin(
        id = "frost-glass",
        name = "冷雾琉璃",
        subtitle = "清透冷灰 · 经典琉璃",
        cardRadiusDp = 24f,
        barRadiusDp = 20f,
        lightColors = lightColorScheme(
            primary = Color(0xFF2457D6),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFDCE5FF),
            onPrimaryContainer = Color(0xFF0B2A66),
            secondary = Color(0xFF2E7D6B),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFD3EFE7),
            onSecondaryContainer = Color(0xFF0B3A30),
            tertiary = Color(0xFF9A4A1F),
            onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFFFE4CE),
            onTertiaryContainer = Color(0xFF5E2D0D),
            background = Color(0xFFF3F5FA),
            onBackground = Color(0xFF11151C),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF11151C),
            surfaceVariant = Color(0xFFE4E8F1),
            onSurfaceVariant = Color(0xFF4A5261),
            surfaceContainerLow = Color(0xFFF6F8FC),
            surfaceContainer = Color(0xFFEFF2F8),
            surfaceContainerHigh = Color(0xFFE7EBF4),
            surfaceContainerHighest = Color(0xFFDFE4EF),
            outline = Color(0xFF6B7485),
            outlineVariant = Color(0xFFC3CAD8),
            error = Color(0xFFB3261E),
            onError = Color(0xFFFFFFFF)
        ),
        darkColors = darkColorScheme(
            primary = Color(0xFF9DB8FF),
            onPrimary = Color(0xFF0B2A66),
            primaryContainer = Color(0xFF1B3A7A),
            onPrimaryContainer = Color(0xFFDCE5FF),
            secondary = Color(0xFF7FD6C2),
            onSecondary = Color(0xFF07281F),
            secondaryContainer = Color(0xFF173B33),
            onSecondaryContainer = Color(0xFFD3EFE7),
            tertiary = Color(0xFFFFB68C),
            onTertiary = Color(0xFF4A2007),
            tertiaryContainer = Color(0xFF4A2A18),
            onTertiaryContainer = Color(0xFFFFDCC1),
            background = Color(0xFF0A0D13),
            onBackground = Color(0xFFE6EAF2),
            surface = Color(0xFF12161E),
            onSurface = Color(0xFFE6EAF2),
            surfaceVariant = Color(0xFF2A303B),
            onSurfaceVariant = Color(0xFFB4BCCB),
            surfaceContainerLow = Color(0xFF141922),
            surfaceContainer = Color(0xFF171D27),
            surfaceContainerHigh = Color(0xFF1C2330),
            surfaceContainerHighest = Color(0xFF222A38),
            outline = Color(0xFF8A93A3),
            outlineVariant = Color(0xFF39414F),
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005)
        ),
        lightAxis = AxisPalette(
            alarm = Color(0xFF3D5FD8),
            activity = Color(0xFF177A63),
            deadline = Color(0xFFA8501C),
            nowLine = Color(0xFF2457D6),
            gridLine = Color(0x1A0B1220),
            glassFill = Color(0xCCFFFFFF),
            glassBorder = Color(0x380B1220),
            glassHighlight = Color(0x80FFFFFF)
        ),
        darkAxis = AxisPalette(
            alarm = Color(0xFF9DB8FF),
            activity = Color(0xFF7FD6C2),
            deadline = Color(0xFFFFB68C),
            nowLine = Color(0xFF9DB8FF),
            gridLine = Color(0x22FFFFFF),
            glassFill = Color(0xB31A2130),
            glassBorder = Color(0x3DFFFFFF),
            glassHighlight = Color(0x1AFFFFFF)
        ),
        previewSwatches = listOf(Color(0xFFF3F5FA), Color(0xFF2457D6), Color(0xFF2E7D6B), Color(0xFF9A4A1F))
    )

    val PineInk = CuratedSkin(
        id = "pine-ink",
        name = "松烟墨韵",
        subtitle = "青松护眼 · 沉静专注",
        cardRadiusDp = 18f,
        barRadiusDp = 16f,
        lightColors = lightColorScheme(
            primary = Color(0xFF1F6E58),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFD7EFE6),
            onPrimaryContainer = Color(0xFF0A3B2D),
            secondary = Color(0xFF2E5F8A),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFDCEAF7),
            onSecondaryContainer = Color(0xFF10304D),
            tertiary = Color(0xFFA9621B),
            onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFFBECDB),
            onTertiaryContainer = Color(0xFF5D3408),
            background = Color(0xFFF4F7F4),
            onBackground = Color(0xFF1A241E),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF1A241E),
            surfaceVariant = Color(0xFFE6EDE7),
            onSurfaceVariant = Color(0xFF4B5B51),
            surfaceContainerLow = Color(0xFFF8FBF8),
            surfaceContainer = Color(0xFFEDF3EE),
            surfaceContainerHigh = Color(0xFFE3ECE5),
            surfaceContainerHighest = Color(0xFFD9E4DC),
            outline = Color(0xFF74857A),
            outlineVariant = Color(0xFFCAD6CD),
            error = Color(0xFFB3261E),
            onError = Color(0xFFFFFFFF)
        ),
        darkColors = darkColorScheme(
            primary = Color(0xFF7AD6B8),
            onPrimary = Color(0xFF073326),
            primaryContainer = Color(0xFF154436),
            onPrimaryContainer = Color(0xFFD7EFE6),
            secondary = Color(0xFF93C5FD),
            onSecondary = Color(0xFF0F2D49),
            secondaryContainer = Color(0xFF1A3752),
            onSecondaryContainer = Color(0xFFDCEAF7),
            tertiary = Color(0xFFF4BE7C),
            onTertiary = Color(0xFF3E2204),
            tertiaryContainer = Color(0xFF3A2A17),
            onTertiaryContainer = Color(0xFFFBECDB),
            background = Color(0xFF131A16),
            onBackground = Color(0xFFEAF1EC),
            surface = Color(0xFF1B241F),
            onSurface = Color(0xFFEAF1EC),
            surfaceVariant = Color(0xFF25312A),
            onSurfaceVariant = Color(0xFFAAB9AF),
            surfaceContainerLow = Color(0xFF18201B),
            surfaceContainer = Color(0xFF1E2923),
            surfaceContainerHigh = Color(0xFF24312A),
            surfaceContainerHighest = Color(0xFF2D3C34),
            outline = Color(0xFF7B8E82),
            outlineVariant = Color(0xFF35453C),
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005)
        ),
        lightAxis = AxisPalette(
            alarm = Color(0xFF2E5F8A),
            activity = Color(0xFF1F6E58),
            deadline = Color(0xFFA9621B),
            nowLine = Color(0xFF1F6E58),
            gridLine = Color(0x1A1A241E),
            glassFill = Color(0xECFFFFFF),
            glassBorder = Color(0x4D5E7065),
            glassHighlight = Color(0x70FFFFFF)
        ),
        darkAxis = AxisPalette(
            alarm = Color(0xFF93C5FD),
            activity = Color(0xFF7AD6B8),
            deadline = Color(0xFFF4BE7C),
            nowLine = Color(0xFF7AD6B8),
            gridLine = Color(0x22EAF1EC),
            glassFill = Color(0xE01B241F),
            glassBorder = Color(0x557B8E82),
            glassHighlight = Color(0x1AFFFFFF)
        ),
        previewSwatches = listOf(Color(0xFFF4F7F4), Color(0xFF1F6E58), Color(0xFF2E5F8A), Color(0xFFA9621B))
    )

    val SunsetClay = CuratedSkin(
        id = "sunset-clay",
        name = "落日陶土",
        subtitle = "暖色亚麻 · 柔和温暖",
        cardRadiusDp = 20f,
        barRadiusDp = 16f,
        lightColors = lightColorScheme(
            primary = Color(0xFFC24E2A),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFFDE3DA),
            onPrimaryContainer = Color(0xFF5D1F0D),
            secondary = Color(0xFF266D68),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFD8F0ED),
            onSecondaryContainer = Color(0xFF0C3B38),
            tertiary = Color(0xFFA66B14),
            onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFFCF0D7),
            onTertiaryContainer = Color(0xFF563604),
            background = Color(0xFFFBF6F1),
            onBackground = Color(0xFF29211D),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF29211D),
            surfaceVariant = Color(0xFFF2E8DF),
            onSurfaceVariant = Color(0xFF63544B),
            surfaceContainerLow = Color(0xFFFFFAF6),
            surfaceContainer = Color(0xFFF6EFE8),
            surfaceContainerHigh = Color(0xFFEFE5DC),
            surfaceContainerHighest = Color(0xFFE6D9CE),
            outline = Color(0xFF8F7E73),
            outlineVariant = Color(0xFFDFD2C7),
            error = Color(0xFFB91C1C),
            onError = Color(0xFFFFFFFF)
        ),
        darkColors = darkColorScheme(
            primary = Color(0xFFFFA588),
            onPrimary = Color(0xFF4F1807),
            primaryContainer = Color(0xFF4B251A),
            onPrimaryContainer = Color(0xFFFDE3DA),
            secondary = Color(0xFF7AD8CF),
            onSecondary = Color(0xFF083532),
            secondaryContainer = Color(0xFF1A3E3B),
            onSecondaryContainer = Color(0xFFD8F0ED),
            tertiary = Color(0xFFF3C677),
            onTertiary = Color(0xFF3E2603),
            tertiaryContainer = Color(0xFF3D2E15),
            onTertiaryContainer = Color(0xFFFCF0D7),
            background = Color(0xFF1D1714),
            onBackground = Color(0xFFF4ECE6),
            surface = Color(0xFF27201C),
            onSurface = Color(0xFFF4ECE6),
            surfaceVariant = Color(0xFF332A25),
            onSurfaceVariant = Color(0xFFC2B2A7),
            surfaceContainerLow = Color(0xFF231C18),
            surfaceContainer = Color(0xFF2B231E),
            surfaceContainerHigh = Color(0xFF342B26),
            surfaceContainerHighest = Color(0xFF3E342E),
            outline = Color(0xFF948277),
            outlineVariant = Color(0xFF463B34),
            error = Color(0xFFFCA5A5),
            onError = Color(0xFF591414)
        ),
        lightAxis = AxisPalette(
            alarm = Color(0xFFC24E2A),
            activity = Color(0xFF266D68),
            deadline = Color(0xFFA66B14),
            nowLine = Color(0xFFC24E2A),
            gridLine = Color(0x1A29211D),
            glassFill = Color(0xF0FFFFFF),
            glassBorder = Color(0x4D8F7E73),
            glassHighlight = Color(0x70FFFFFF)
        ),
        darkAxis = AxisPalette(
            alarm = Color(0xFFFFA588),
            activity = Color(0xFF7AD8CF),
            deadline = Color(0xFFF3C677),
            nowLine = Color(0xFFFFA588),
            gridLine = Color(0x22F4ECE6),
            glassFill = Color(0xE027201C),
            glassBorder = Color(0x55948277),
            glassHighlight = Color(0x1AFFFFFF)
        ),
        previewSwatches = listOf(Color(0xFFFBF6F1), Color(0xFFC24E2A), Color(0xFF266D68), Color(0xFFA66B14))
    )

    val MidnightIndigo = CuratedSkin(
        id = "midnight-indigo",
        name = "星夜靛蓝",
        subtitle = "深邃紫靛 · 夜间友好",
        cardRadiusDp = 20f,
        barRadiusDp = 18f,
        lightColors = lightColorScheme(
            primary = Color(0xFF4338CA),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFE4E2FF),
            onPrimaryContainer = Color(0xFF1D176E),
            secondary = Color(0xFF0369A1),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFD8F0FD),
            onSecondaryContainer = Color(0xFF08344F),
            tertiary = Color(0xFFB45309),
            onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFFEF0D8),
            onTertiaryContainer = Color(0xFF632D05),
            background = Color(0xFFF4F5FA),
            onBackground = Color(0xFF171928),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF171928),
            surfaceVariant = Color(0xFFE6E8F4),
            onSurfaceVariant = Color(0xFF4E536E),
            surfaceContainerLow = Color(0xFFF8F9FD),
            surfaceContainer = Color(0xFFEEEFF8),
            surfaceContainerHigh = Color(0xFFE5E7F3),
            surfaceContainerHighest = Color(0xFFDBDDF0),
            outline = Color(0xFF737896),
            outlineVariant = Color(0xFFCBCFE3),
            error = Color(0xFFB91C1C),
            onError = Color(0xFFFFFFFF)
        ),
        darkColors = darkColorScheme(
            primary = Color(0xFFA5B4FC),
            onPrimary = Color(0xFF181459),
            primaryContainer = Color(0xFF27265E),
            onPrimaryContainer = Color(0xFFE4E2FF),
            secondary = Color(0xFF7DD3FC),
            onSecondary = Color(0xFF072D44),
            secondaryContainer = Color(0xFF16354B),
            onSecondaryContainer = Color(0xFFD8F0FD),
            tertiary = Color(0xFFFBBF24),
            onTertiary = Color(0xFF3E2302),
            tertiaryContainer = Color(0xFF3B2B14),
            onTertiaryContainer = Color(0xFFFEF0D8),
            background = Color(0xFF0F1322),
            onBackground = Color(0xFFECEEF9),
            surface = Color(0xFF171C30),
            onSurface = Color(0xFFECEEF9),
            surfaceVariant = Color(0xFF232942),
            onSurfaceVariant = Color(0xFFB1B6D0),
            surfaceContainerLow = Color(0xFF14182A),
            surfaceContainer = Color(0xFF1B2036),
            surfaceContainerHigh = Color(0xFF222843),
            surfaceContainerHighest = Color(0xFF2B3252),
            outline = Color(0xFF7F86A8),
            outlineVariant = Color(0xFF333B5C),
            error = Color(0xFFFCA5A5),
            onError = Color(0xFF591414)
        ),
        lightAxis = AxisPalette(
            alarm = Color(0xFF4338CA),
            activity = Color(0xFF0369A1),
            deadline = Color(0xFFB45309),
            nowLine = Color(0xFF4338CA),
            gridLine = Color(0x1A171928),
            glassFill = Color(0xEBFFFFFF),
            glassBorder = Color(0x4D737896),
            glassHighlight = Color(0x75FFFFFF)
        ),
        darkAxis = AxisPalette(
            alarm = Color(0xFFA5B4FC),
            activity = Color(0xFF7DD3FC),
            deadline = Color(0xFFFBBF24),
            nowLine = Color(0xFFA5B4FC),
            gridLine = Color(0x24ECEEF9),
            glassFill = Color(0xDD171C30),
            glassBorder = Color(0x557F86A8),
            glassHighlight = Color(0x1EFFFFFF)
        ),
        previewSwatches = listOf(Color(0xFF171C30), Color(0xFF4338CA), Color(0xFF0369A1), Color(0xFFFBBF24))
    )

    val HighContrast = CuratedSkin(
        id = "high-contrast",
        name = "高对比护眼",
        subtitle = "AAA 级清晰度 · 户外强光",
        cardRadiusDp = 12f,
        barRadiusDp = 10f,
        lightColors = lightColorScheme(
            primary = Color(0xFF0B46C8),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFD7E4FF),
            onPrimaryContainer = Color(0xFF001C57),
            secondary = Color(0xFF065F56),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFC8F0EA),
            onSecondaryContainer = Color(0xFF002B26),
            tertiary = Color(0xFF8F3D00),
            onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFFFE6C7),
            onTertiaryContainer = Color(0xFF421900),
            background = Color(0xFFFFFFFF),
            onBackground = Color(0xFF0A0B0A),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF0A0B0A),
            surfaceVariant = Color(0xFFECEEEB),
            onSurfaceVariant = Color(0xFF2F332E),
            surfaceContainerLow = Color(0xFFFFFFFF),
            surfaceContainer = Color(0xFFF5F6F4),
            surfaceContainerHigh = Color(0xFFEBECE9),
            surfaceContainerHighest = Color(0xFFDFE1DD),
            outline = Color(0xFF464A45),
            outlineVariant = Color(0xFF8B9089),
            error = Color(0xFFA00F0F),
            onError = Color(0xFFFFFFFF)
        ),
        darkColors = darkColorScheme(
            primary = Color(0xFF9AC5FF),
            onPrimary = Color(0xFF001B47),
            primaryContainer = Color(0xFF163266),
            onPrimaryContainer = Color(0xFFEAF2FF),
            secondary = Color(0xFF72F3E3),
            onSecondary = Color(0xFF002823),
            secondaryContainer = Color(0xFF0F3E38),
            onSecondaryContainer = Color(0xFFE1FCF8),
            tertiary = Color(0xFFFFCE7A),
            onTertiary = Color(0xFF331B00),
            tertiaryContainer = Color(0xFF472C0A),
            onTertiaryContainer = Color(0xFFFFF0D4),
            background = Color(0xFF0E0F0E),
            onBackground = Color(0xFFFFFFFF),
            surface = Color(0xFF161816),
            onSurface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFF252825),
            onSurfaceVariant = Color(0xFFD5D9D2),
            surfaceContainerLow = Color(0xFF141614),
            surfaceContainer = Color(0xFF1B1E1B),
            surfaceContainerHigh = Color(0xFF232723),
            surfaceContainerHighest = Color(0xFF2C302C),
            outline = Color(0xFFA8AEA5),
            outlineVariant = Color(0xFF5D625B),
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF500000)
        ),
        lightAxis = AxisPalette(
            alarm = Color(0xFF0B46C8),
            activity = Color(0xFF065F56),
            deadline = Color(0xFF8F3D00),
            nowLine = Color(0xFF0B46C8),
            gridLine = Color(0x33000000),
            glassFill = Color(0xFFFFFFFF),
            glassBorder = Color(0x992F332E),
            glassHighlight = Color.Transparent
        ),
        darkAxis = AxisPalette(
            alarm = Color(0xFF9AC5FF),
            activity = Color(0xFF72F3E3),
            deadline = Color(0xFFFFCE7A),
            nowLine = Color(0xFF9AC5FF),
            gridLine = Color(0x38FFFFFF),
            glassFill = Color(0xFF161816),
            glassBorder = Color(0x99A8AEA5),
            glassHighlight = Color.Transparent
        ),
        previewSwatches = listOf(Color(0xFFFFFFFF), Color(0xFF0B46C8), Color(0xFF065F56), Color(0xFF8F3D00))
    )

    val all: List<CuratedSkin> = listOf(
        ClearGlass,
        PaperNotebook,
        FrostGlass,
        PineInk,
        SunsetClay,
        MidnightIndigo,
        HighContrast
    )

    fun byId(id: String): CuratedSkin = all.firstOrNull { it.id == id } ?: ClearGlass
}

/**
 * Live observable theme & ergonomic presentation state shared across Compose screens.
 * Changes persist immediately to SharedPreferences and recompose cleanly without restarting Activity.
 */
object PowerFocusThemeController {
    private const val PREFS = "powerfocus_theme_v1"
    private const val KEY_SKIN = "curated_skin_id"
    private const val KEY_APPEARANCE = "appearance_mode"
    private const val KEY_TEXT_SCALE = "ui_text_scale"
    private const val KEY_HANDEDNESS = "handedness"

    var curatedSkinId by mutableStateOf(PowerFocusSkins.ClearGlass.id)
        private set
    var appearanceMode by mutableStateOf(AppearanceMode.SYSTEM)
        private set
    var textScale by mutableStateOf(UiTextScale.STANDARD)
        private set
    var handedness by mutableStateOf(Handedness.RIGHT)
        private set

    val activeCuratedSkin: CuratedSkin
        get() = PowerFocusSkins.byId(curatedSkinId)

    fun restore(context: Context) {
        val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        curatedSkinId = sp.getString(KEY_SKIN, PowerFocusSkins.ClearGlass.id)
            ?.takeIf { id -> PowerFocusSkins.all.any { it.id == id } }
            ?: PowerFocusSkins.ClearGlass.id
        appearanceMode = runCatching {
            AppearanceMode.valueOf(sp.getString(KEY_APPEARANCE, AppearanceMode.SYSTEM.name).orEmpty())
        }.getOrDefault(AppearanceMode.SYSTEM)
        textScale = runCatching {
            UiTextScale.valueOf(sp.getString(KEY_TEXT_SCALE, UiTextScale.STANDARD.name).orEmpty())
        }.getOrDefault(UiTextScale.STANDARD)
        handedness = runCatching {
            Handedness.valueOf(sp.getString(KEY_HANDEDNESS, Handedness.RIGHT.name).orEmpty())
        }.getOrDefault(Handedness.RIGHT)
    }

    fun selectSkin(context: Context, skinId: String) {
        val valid = PowerFocusSkins.byId(skinId).id
        curatedSkinId = valid
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_SKIN, valid).apply()
    }

    fun selectAppearance(context: Context, mode: AppearanceMode) {
        appearanceMode = mode
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_APPEARANCE, mode.name).apply()
    }

    fun selectTextScale(context: Context, scale: UiTextScale) {
        textScale = scale
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_TEXT_SCALE, scale.name).apply()
    }

    fun selectHandedness(context: Context, hand: Handedness) {
        handedness = hand
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_HANDEDNESS, hand.name).apply()
    }

    fun resolveDarkTheme(systemDark: Boolean): Boolean = when (appearanceMode) {
        AppearanceMode.SYSTEM -> systemDark
        AppearanceMode.LIGHT -> false
        AppearanceMode.DARK -> true
    }

    fun resetForTest() {
        curatedSkinId = PowerFocusSkins.ClearGlass.id
        appearanceMode = AppearanceMode.SYSTEM
        textScale = UiTextScale.STANDARD
        handedness = Handedness.RIGHT
    }
}
