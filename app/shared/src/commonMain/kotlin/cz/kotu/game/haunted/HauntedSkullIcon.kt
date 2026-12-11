package cz.kotu.game.haunted

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

internal val HauntedSkullIcon = ImageVector.Builder(
    name = "HauntedSkull",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply {
    path(
        fill = SolidColor(Color.Black),
        pathFillType = PathFillType.EvenOdd,
    ) {
        moveTo(12f, 2f)
        curveTo(6.5f, 2f, 2f, 6.5f, 2f, 12f)
        curveTo(2f, 15.4f, 3.7f, 18.4f, 6.5f, 20.1f)
        lineTo(6.5f, 22f)
        curveTo(6.5f, 22.6f, 7f, 23f, 7.5f, 23f)
        lineTo(16.5f, 23f)
        curveTo(17f, 23f, 17.5f, 22.6f, 17.5f, 22f)
        lineTo(17.5f, 20.1f)
        curveTo(20.3f, 18.4f, 22f, 15.4f, 22f, 12f)
        curveTo(22f, 6.5f, 17.5f, 2f, 12f, 2f)
        close()
        moveTo(7.5f, 10.5f)
        curveTo(7.5f, 9.1f, 8.6f, 8f, 10f, 8f)
        curveTo(11.4f, 8f, 12.5f, 9.1f, 12.5f, 10.5f)
        curveTo(12.5f, 11.9f, 11.4f, 13f, 10f, 13f)
        curveTo(8.6f, 13f, 7.5f, 11.9f, 7.5f, 10.5f)
        close()
        moveTo(14f, 10.5f)
        curveTo(14f, 9.1f, 15.1f, 8f, 16.5f, 8f)
        curveTo(17.9f, 8f, 19f, 9.1f, 19f, 10.5f)
        curveTo(19f, 11.9f, 17.9f, 13f, 16.5f, 13f)
        curveTo(15.1f, 13f, 14f, 11.9f, 14f, 10.5f)
        close()
        moveTo(10f, 15f)
        lineTo(14f, 15f)
        lineTo(12f, 18f)
        close()
    }
}.build()
