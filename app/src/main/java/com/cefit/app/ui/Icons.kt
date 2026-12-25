package com.cefit.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Cefit's icons are drawn with a line, as in the sketches César chose (Ce/docs/diseno-cefit). */
private fun lineIcon(name: String, path: String): ImageVector =
    ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(
            pathData = addPathNodes(path), stroke = SolidColor(Color.Black), strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
        ).build()

val HomeIcon: ImageVector by lazy { lineIcon("Home", "M4 11l8-7 8 7v9h-5v-6H9v6H4z") }
val FoodIcon: ImageVector by lazy { lineIcon("Food", "M7 3v7a2 2 0 0 0 4 0V3M9 12v9M17 3c-2 1.5-3 4-3 7h3zM17 10v11") }
val BookIcon: ImageVector by lazy { lineIcon("Book", "M5 4h11a3 3 0 0 1 3 3v13H8a3 3 0 0 1-3-3zM5 17a3 3 0 0 1 3-3h11") }
val GymIcon: ImageVector by lazy { lineIcon("Gym", "M3 10v4M6 7v10M6 12h12M18 7v10M21 10v4") }
val ScaleIcon: ImageVector by lazy { lineIcon("Scale", "M4 5h16v15H4zM8 9a5.5 5.5 0 0 1 8 0l-2 2.5a2.6 2.6 0 0 0-4 0z") }
val MoonIcon: ImageVector by lazy { lineIcon("Moon", "M20 14.5A8.5 8.5 0 0 1 9.5 4a8.5 8.5 0 1 0 10.5 10.5z") }
val HeartIcon: ImageVector by lazy { lineIcon("Heart", "M12 20s-7.5-4.6-7.5-10A4.2 4.2 0 0 1 12 7.4 4.2 4.2 0 0 1 19.5 10c0 5.4-7.5 10-7.5 10z") }
/** A heartbeat: exercise and what it does for the body. */
val PulseIcon: ImageVector by lazy { lineIcon("Pulse", "M3 12h4l3-7 4 14 3-7h4") }
val PersonIcon: ImageVector by lazy { lineIcon("Person", "M12 4a4 4 0 1 0 0 8 4 4 0 0 0 0-8zM4.500 20.500c.6-4 3.500-6 7.500-6s6.900 2 7.500 6") }
val CakeIcon: ImageVector by lazy { lineIcon("Cake", "M4 20h16v-6a3 3 0 0 0-3-3H7a3 3 0 0 0-3 3zM4 16c2.700 1.600 5.300 1.600 8 0s5.300-1.600 8 0M12 11V8M12 4.500v.01") }
val HeightIcon: ImageVector by lazy { lineIcon("Height", "M12 3v18M8.500 6.500L12 3l3.500 3.500M8.500 17.500L12 21l3.500-3.500") }
val MoveIcon: ImageVector by lazy { lineIcon("Move", "M4 20l5-6 4 3 7-10M20 12V7h-5") }
val IdeaIcon: ImageVector by lazy { lineIcon("Idea", "M9 18h6M10 21h4M12 3a6 6 0 0 0-3.500 10.900V15h7v-1.100A6 6 0 0 0 12 3z") }
val PotIcon: ImageVector by lazy { lineIcon("Pot", "M4 10h16v7a3 3 0 0 1-3 3H7a3 3 0 0 1-3-3zM2 11h2M20 11h2M9 6V4M12 6V3M15 6V4") }
val PlanIcon: ImageVector by lazy { lineIcon("Plan", "M4 6h16v14H4zM4 10h16M8 3v4M16 3v4") }
val CartIcon: ImageVector by lazy { lineIcon("Cart", "M3 4h2.500l2 11h10l2-8H6.500M9 19.500h.01M16.500 19.500h.01") }
val ShareIcon: ImageVector by lazy { lineIcon("Share", "M8.200 10.800l7.600-4.400M8.200 13.200l7.600 4.400M6 9.500a2.500 2.500 0 1 0 0 5 2.500 2.500 0 0 0 0-5zM18 2.800a2.500 2.500 0 1 0 0 5 2.500 2.500 0 0 0 0-5zM18 16.200a2.500 2.500 0 1 0 0 5 2.500 2.500 0 0 0 0-5z") }
val TimerIcon: ImageVector by lazy { lineIcon("Timer", "M12 7.500V13l3 2M9.500 3h5M12 5.500a8 8 0 1 0 0 16 8 8 0 0 0 0-16z") }
val PhotoIcon: ImageVector by lazy { lineIcon("Photo", "M4 8h3l2-3h6l2 3h3v11H4zM12 10.500a3 3 0 1 0 0 6 3 3 0 0 0 0-6z") }
val WaistIcon: ImageVector by lazy { lineIcon("Waist", "M3 8h18v8H3zM7 8v3M11 8v4M15 8v3M19 8v4") }
val EyeIcon: ImageVector by lazy { lineIcon("Eye", "M2.500 12S6 5.500 12 5.500 21.500 12 21.500 12 18 18.500 12 18.500 2.500 12 2.500 12zM12 9.500a2.500 2.500 0 1 0 0 5 2.500 2.500 0 0 0 0-5z") }
val TwoIcon: ImageVector by lazy { lineIcon("Two", "M3 6h8v12H3zM13 6h8v12h-8M15.500 10h3M15.500 14h3") }
