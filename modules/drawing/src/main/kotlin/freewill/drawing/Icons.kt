package freewill.drawing

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The icons, drawn as thin lines on a 24 by 24 grid. */
internal object Icons {
    val back = icon("M15 5l-7 7 7 7")
    val right = icon("M9 5l7 7-7 7")
    val down = icon("M6 9l6 6 6-6")
    val close = icon("M6 6l12 12M18 6L6 18")
    val check = icon("M5 12.5l4.5 4.5L19 7")
    val plus = icon("M12 5v14M5 12h14")
    val search = icon("M4.5 11a6.5 6.5 0 1 0 13 0a6.5 6.5 0 1 0 -13 0zM16 16l5 5")
    val phone = icon("M6 3h3l2 5-2.5 1.8a12 12 0 0 0 5.7 5.7L16 13l5 2v3a3 3 0 0 1-3 3A15 15 0 0 1 3 6a3 3 0 0 1 3-3z")
    val text = icon("M4 5h16v11H9l-5 4z")
    val person = icon("M8 8a4 4 0 1 0 8 0a4 4 0 1 0 -8 0zM4 21c1-5 4-7 8-7s7 2 8 7")
    val pencil = icon("M4 20l1-4.5L16 4.500l3.500 3.500L8.500 19zM13.500 7l3.500 3.500")
    val photo = icon("M5 5h14a2 2 0 0 1 2 2v10a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-10a2 2 0 0 1 2 -2zM7.2 10a1.8 1.8 0 1 0 3.6 0a1.8 1.8 0 1 0 -3.6 0zM4 18l6-5 3 2 3-3 5 5")
    val camera = icon("M4 8h4l1.5-3h5L16 8h4v11H4zM8.5 13a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0z")
    val hide = icon("M3 12c2-4 5-6 9-6s7 2 9 6c-2 4-5 6-9 6s-7-2-9-6zM4 20L20 4")
    val bin = icon("M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13M10 11v5M14 11v5")
    val clock = icon("M3.500 12a8.500 8.500 0 1 0 17 0a8.500 8.500 0 1 0 -17 0zM12 7v5l3.500 2")
    val sim = icon("M10 2.500h7.500a2 2 0 0 1 2 2v15a2 2 0 0 1-2 2h-11a2 2 0 0 1-2-2V8z")
    val swap = icon("M7 4L3.500 7.500 7 11M3.500 7.500H20M17 13l3.500 3.500L17 20M20.500 16.500H4")
    val gear = icon("M10.21 5.34L10.51 2.62A9.5 9.5 0 0 1 13.49 2.62L13.79 5.34A6.9 6.9 0 0 1 16.88 7.12L19.38 6.02A9.5 9.5 0 0 1 20.87 8.60L18.66 10.21A6.9 6.9 0 0 1 18.66 13.79L20.87 15.40A9.5 9.5 0 0 1 19.38 17.98L16.88 16.88A6.9 6.9 0 0 1 13.79 18.66L13.49 21.38A9.5 9.5 0 0 1 10.51 21.38L10.21 18.66A6.9 6.9 0 0 1 7.12 16.88L4.62 17.98A9.5 9.5 0 0 1 3.13 15.40L5.34 13.79A6.9 6.9 0 0 1 5.34 10.21L3.13 8.60A9.5 9.5 0 0 1 4.62 6.02L7.12 7.12A6.9 6.9 0 0 1 10.21 5.34zM9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z")
    val about = icon("M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0zM12 11.2v5M12 7.7v.1")
    val clip = icon("M20 11.5l-8 8a5 5 0 0 1-7-7l8.500-8.500a3.400 3.400 0 0 1 4.800 4.800L10 17a1.700 1.700 0 0 1-2.400-2.400l7.400-7.400")
    val send = icon("M4 12l16-8-6 16-3-7z")
    val copy = icon("M9 8h11v13H9zM5 16V3h11")
    val calendar = icon("M4 6h16v14H4zM4 10h16M8 3v5M16 3v5")
    val forward = icon("M14 5l6 6-6 6M20 11H9a5 5 0 0 0-5 5v3")
    val save = icon("M12 3v12M8 11l4 4 4-4M5 17v3h14v-3")
    val quiet = icon("M6 17V11a6 6 0 0 1 12 0v6l2 2H4zM10 21h4M4 3l16 18")
    val block = icon("M3.500 12a8.500 8.500 0 1 0 17 0a8.500 8.500 0 1 0 -17 0zM6 6l12 12")
    val file = icon("M6 3h8l4 4v14H6zM14 3v4h4")
    val sync = icon("M4 12a8 8 0 0 1 14-5l2 2M20 4v5h-5M20 12a8 8 0 0 1-14 5l-2-2M4 20v-5h5")

    /** The launcher's own line. It is always orange. */
    val wave = icon("M2 12c2 0 2-3 4-3s2.5 8 5 8 2.500-11 5-11 2.500 6 6 6", 2.4f)


    private fun icon(path: String, width: Float = 1.8f, filled: Boolean = false) = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(addPathNodes(path), fill = if (filled) SolidColor(Color.Black) else null, stroke = SolidColor(Color.Black), strokeLineWidth = width, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build()
}
