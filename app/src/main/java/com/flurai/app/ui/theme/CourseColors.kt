package com.flurai.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * The grammar course's own colors: the train and the right/wrong feedback. They are worked out from the app's
 * color scheme, so a new theme or light/dark only changes the scheme. The A-car and the B-engine stay dark in
 * both modes and white cars stay light, as in the original course's pictures.
 */
@Immutable
data class CourseColors(
    /** The A-car and the B-engine (the black cars of the core). */
    val coreCar: Color,
    val onCoreCar: Color,
    /** Their outline, so a dark car still stands out on a dark page. */
    val coreBorder: Color,
    /** White cars and white engines. */
    val whiteCar: Color,
    val onWhiteCar: Color,
    val whiteBorder: Color,
    /** The zero car (∅) and unseen cars: dashed, see-through. */
    val ghost: Color,
    /** The は/も flag: cloth, its text, and the pole. */
    val flag: Color,
    val onFlag: Color,
    val pole: Color,
    /** The particle badge on a car (が, を…). */
    val particle: Color,
    val onParticle: Color,
    val wheel: Color,
    val track: Color,
    val chimney: Color,
    val lamp: Color,
    /** The A and B letters over the core cars, and other labels. */
    val letter: Color,
    /** The right / wrong banners after an answer. */
    val right: Color,
    val onRight: Color,
    val wrong: Color,
    val onWrong: Color,
    /** A panel the train sits on. */
    val panel: Color,
)

fun courseColors(scheme: ColorScheme): CourseColors {
    val dark = scheme.background.luminance() < 0.5f
    return CourseColors(
        coreCar = if (dark) Color(0xFF101117) else Ink,
        onCoreCar = Washi,
        coreBorder = if (dark) scheme.outline else Ink,
        whiteCar = if (dark) Color(0xFFE9E5DC) else Color.White,
        onWhiteCar = Ink,
        whiteBorder = if (dark) Color(0xFFE9E5DC) else Ink,
        ghost = scheme.onSurfaceVariant,
        flag = scheme.tertiaryContainer,
        onFlag = scheme.onTertiaryContainer,
        pole = scheme.onSurfaceVariant,
        particle = Vermilion40,
        onParticle = Color.White,
        wheel = if (dark) Vermilion80 else Vermilion40,
        track = scheme.outlineVariant,
        chimney = if (dark) scheme.outline else Ink,
        lamp = Color(0xFFFFC83D),
        letter = scheme.onSurfaceVariant,
        right = if (dark) Color(0xFF1E5B3D) else Color(0xFF2C7A4F),
        onRight = Color.White,
        wrong = if (dark) Color(0xFF8C1D12) else Vermilion40,
        onWrong = Color.White,
        panel = scheme.surfaceContainerHigh,
    )
}

/** The course colors of the current theme. */
@Composable
fun rememberCourseColors(): CourseColors {
    val scheme = MaterialTheme.colorScheme
    return remember(scheme) { courseColors(scheme) }
}
