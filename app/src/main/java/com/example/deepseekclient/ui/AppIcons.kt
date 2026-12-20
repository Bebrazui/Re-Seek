package com.example.deepseekclient.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object AppIcons {
    val Send: ImageVector by lazy {
        stroke16("Send") {
            moveTo(8f, 13f)
            verticalLineTo(3.5f)
            moveTo(4.2f, 7.3f)
            lineTo(8f, 3.5f)
            lineTo(11.8f, 7.3f)
        }
    }

    val Stop: ImageVector by lazy {
        vector24("Stop") {
            moveTo(7f, 7f)
            horizontalLineTo(17f)
            verticalLineTo(17f)
            horizontalLineTo(7f)
            close()
        }
    }

    val Menu: ImageVector by lazy {
        stroke16("Menu") {
            moveTo(2.5f, 4.5f)
            horizontalLineTo(13.5f)
            moveTo(2.5f, 8f)
            horizontalLineTo(13.5f)
            moveTo(2.5f, 11.5f)
            horizontalLineTo(13.5f)
        }
    }

    val MoreDots: ImageVector by lazy {
        ImageVector.Builder(
            name = "MoreDots",
            defaultWidth = 16.dp,
            defaultHeight = 16.dp,
            viewportWidth = 16f,
            viewportHeight = 16f
        ).apply {
            listOf(3.5f, 8f, 12.5f).forEach { cx ->
                path(fill = SolidColor(Color.Black), pathFillType = PathFillType.NonZero) {
                    moveTo(cx - 1.1f, 8f)
                    arcTo(1.1f, 1.1f, 0f, isMoreThanHalf = true, isPositiveArc = false, cx + 1.1f, 8f)
                    arcTo(1.1f, 1.1f, 0f, isMoreThanHalf = true, isPositiveArc = false, cx - 1.1f, 8f)
                    close()
                }
            }
        }.build()
    }

    val Add: ImageVector by lazy {
        stroke16("Add") {
            moveTo(8f, 3f)
            verticalLineTo(13f)
            moveTo(3f, 8f)
            horizontalLineTo(13f)
        }
    }

    val Search: ImageVector by lazy {
        stroke16("Search") {
            moveTo(11.5f, 7f)
            arcTo(4.5f, 4.5f, 0f, isMoreThanHalf = true, isPositiveArc = true, 2.5f, 7f)
            arcTo(4.5f, 4.5f, 0f, isMoreThanHalf = true, isPositiveArc = true, 11.5f, 7f)
            close()
            moveTo(10.5f, 10.5f)
            lineTo(13.5f, 13.5f)
        }
    }

    val Globe: ImageVector by lazy {
        stroke16("Globe", strokeWidth = 1.35f) {
            moveTo(13.5f, 8f)
            arcTo(5.5f, 5.5f, 0f, isMoreThanHalf = true, isPositiveArc = true, 2.5f, 8f)
            arcTo(5.5f, 5.5f, 0f, isMoreThanHalf = true, isPositiveArc = true, 13.5f, 8f)
            close()
            moveTo(2.6f, 8f)
            horizontalLineTo(13.4f)
            moveTo(8f, 2.5f)
            curveTo(9.9f, 4.4f, 9.9f, 11.6f, 8f, 13.5f)
            curveTo(6.1f, 11.6f, 6.1f, 4.4f, 8f, 2.5f)
            close()
        }
    }

    val Think: ImageVector by lazy {
        stroke16("Think", strokeWidth = 1.35f) {
            moveTo(6.2f, 11.5f)
            horizontalLineTo(9.8f)
            moveTo(6.8f, 13.5f)
            horizontalLineTo(9.2f)
            moveTo(5.6f, 9.8f)
            curveTo(4.1f, 8.9f, 3.6f, 7.1f, 4.2f, 5.4f)
            curveTo(4.8f, 3.8f, 6.3f, 2.8f, 8f, 2.8f)
            curveTo(9.7f, 2.8f, 11.2f, 3.8f, 11.8f, 5.4f)
            curveTo(12.4f, 7.1f, 11.9f, 8.9f, 10.4f, 9.8f)
            curveTo(9.9f, 10.1f, 9.6f, 10.7f, 9.6f, 11.5f)
            horizontalLineTo(6.4f)
            curveTo(6.4f, 10.7f, 6.1f, 10.1f, 5.6f, 9.8f)
            close()
        }
    }

    val Sun: ImageVector by lazy {
        stroke16("Sun") {
            moveTo(11f, 8f)
            arcTo(3f, 3f, 0f, isMoreThanHalf = true, isPositiveArc = true, 5f, 8f)
            arcTo(3f, 3f, 0f, isMoreThanHalf = true, isPositiveArc = true, 11f, 8f)
            close()
            moveTo(8f, 1.5f)
            verticalLineTo(2.9f)
            moveTo(8f, 13.1f)
            verticalLineTo(14.5f)
            moveTo(3.4f, 3.4f)
            lineTo(4.4f, 4.4f)
            moveTo(11.6f, 11.6f)
            lineTo(12.6f, 12.6f)
            moveTo(1.5f, 8f)
            horizontalLineTo(2.9f)
            moveTo(13.1f, 8f)
            horizontalLineTo(14.5f)
            moveTo(3.4f, 12.6f)
            lineTo(4.4f, 11.6f)
            moveTo(11.6f, 4.4f)
            lineTo(12.6f, 3.4f)
        }
    }

    val Moon: ImageVector by lazy {
        stroke16("Moon") {
            moveTo(13f, 9.7f)
            arcTo(5.3f, 5.3f, 0f, isMoreThanHalf = false, isPositiveArc = true, 6.3f, 3f)
            arcTo(5.3f, 5.3f, 0f, isMoreThanHalf = true, isPositiveArc = false, 13f, 9.7f)
            close()
        }
    }

    val Account: ImageVector by lazy {
        stroke16("Account") {
            moveTo(10.3f, 5.5f)
            arcTo(2.3f, 2.3f, 0f, isMoreThanHalf = true, isPositiveArc = true, 5.7f, 5.5f)
            arcTo(2.3f, 2.3f, 0f, isMoreThanHalf = true, isPositiveArc = true, 10.3f, 5.5f)
            close()
            moveTo(3.5f, 13f)
            curveTo(4.2f, 11f, 5.9f, 10f, 8f, 10f)
            curveTo(10.1f, 10f, 11.8f, 11f, 12.5f, 13f)
        }
    }

    val Copy: ImageVector by lazy {
        stroke16("Copy", strokeWidth = 1.35f) {
            moveTo(5.5f, 5.5f)
            horizontalLineTo(12.5f)
            verticalLineTo(13.5f)
            horizontalLineTo(5.5f)
            close()
            moveTo(3.5f, 10.5f)
            verticalLineTo(3.5f)
            horizontalLineTo(10.5f)
        }
    }

    val Check: ImageVector by lazy {
        stroke16("Check") {
            moveTo(3.5f, 8.5f)
            lineTo(6.5f, 11.5f)
            lineTo(12.5f, 5f)
        }
    }

    val Close: ImageVector by lazy {
        stroke16("Close") {
            moveTo(4f, 4f)
            lineTo(12f, 12f)
            moveTo(12f, 4f)
            lineTo(4f, 12f)
        }
    }

    val Refresh: ImageVector by lazy {
        stroke16("Refresh", strokeWidth = 1.35f) {
            moveTo(13f, 8f)
            arcTo(5f, 5f, 0f, isMoreThanHalf = true, isPositiveArc = true, 11.6f, 4.5f)
            moveTo(12.5f, 2.5f)
            verticalLineTo(5f)
            horizontalLineTo(10f)
        }
    }

    val Play: ImageVector by lazy {
        vector24("Play") {
            moveTo(8f, 5f)
            verticalLineTo(19f)
            lineTo(19f, 12f)
            close()
        }
    }

    val Edit: ImageVector by lazy {
        stroke16("Edit", strokeWidth = 1.35f) {
            moveTo(11.3f, 2.9f)
            lineTo(13.1f, 4.7f)
            lineTo(5.3f, 12.5f)
            horizontalLineTo(3.5f)
            verticalLineTo(10.7f)
            close()
        }
    }

    val ThumbUp: ImageVector by lazy {
        stroke16("ThumbUp", strokeWidth = 1.35f) {
            moveTo(5f, 7.5f)
            horizontalLineTo(3f)
            verticalLineTo(13f)
            horizontalLineTo(5f)
            verticalLineTo(7.5f)
            close()
            moveTo(5f, 7.5f)
            lineTo(7.8f, 2.8f)
            curveTo(8.5f, 2.8f, 9.2f, 3.4f, 9.2f, 4.3f)
            verticalLineTo(6.5f)
            horizontalLineTo(12.2f)
            curveTo(13f, 6.5f, 13.6f, 7.2f, 13.4f, 8f)
            lineTo(12.6f, 11.9f)
            curveTo(12.4f, 12.6f, 11.8f, 13f, 11.1f, 13f)
            horizontalLineTo(5f)
        }
    }

    val ThumbDown: ImageVector by lazy {
        stroke16("ThumbDown", strokeWidth = 1.35f) {
            moveTo(11f, 8.5f)
            horizontalLineTo(13f)
            verticalLineTo(3f)
            horizontalLineTo(11f)
            verticalLineTo(8.5f)
            close()
            moveTo(11f, 8.5f)
            lineTo(8.2f, 13.2f)
            curveTo(7.5f, 13.2f, 6.8f, 12.6f, 6.8f, 11.7f)
            verticalLineTo(9.5f)
            horizontalLineTo(3.8f)
            curveTo(3f, 9.5f, 2.4f, 8.8f, 2.6f, 8f)
            lineTo(3.4f, 4.1f)
            curveTo(3.6f, 3.4f, 4.2f, 3f, 4.9f, 3f)
            horizontalLineTo(11f)
        }
    }

    val History: ImageVector by lazy {
        stroke16("History", strokeWidth = 1.35f) {
            // Clock arc from 10 o'clock clockwise around to 9 o'clock (~300 deg)
            moveTo(3.2f, 6.2f)
            arcTo(5.1f, 5.1f, 0f, isMoreThanHalf = true, isPositiveArc = true, 3.0f, 8.8f)
            // Arrow head pointing back at 10 o'clock
            moveTo(3.2f, 3.4f)
            verticalLineTo(6.2f)
            horizontalLineTo(6.0f)
            // Clock hands
            moveTo(8f, 5.2f)
            verticalLineTo(8.2f)
            lineTo(10.2f, 9.6f)
        }
    }

    val BarChart: ImageVector by lazy {
        stroke16("BarChart", strokeWidth = 1.5f) {
            moveTo(2.4f, 13.2f)
            horizontalLineTo(13.6f)
            moveTo(4.4f, 10.6f)
            verticalLineTo(8.2f)
            moveTo(8.0f, 10.6f)
            verticalLineTo(3.6f)
            moveTo(11.6f, 10.6f)
            verticalLineTo(6.0f)
        }
    }

    val Logout: ImageVector by lazy {
        stroke16("Logout", strokeWidth = 1.4f) {
            moveTo(6.5f, 3f)
            horizontalLineTo(3.8f)
            curveTo(3.2f, 3f, 2.8f, 3.4f, 2.8f, 4f)
            verticalLineTo(12f)
            curveTo(2.8f, 12.6f, 3.2f, 13f, 3.8f, 13f)
            horizontalLineTo(6.5f)
            moveTo(10f, 5.2f)
            lineTo(13f, 8f)
            lineTo(10f, 10.8f)
            moveTo(6f, 8f)
            horizontalLineTo(13f)
        }
    }

    val ExpandMore: ImageVector by lazy {
        stroke16("ExpandMore") {
            moveTo(4f, 6f)
            lineTo(8f, 10f)
            lineTo(12f, 6f)
        }
    }

    val ExpandLess: ImageVector by lazy {
        stroke16("ExpandLess") {
            moveTo(4f, 10f)
            lineTo(8f, 6f)
            lineTo(12f, 10f)
        }
    }

    val Delete: ImageVector by lazy {
        stroke16("Delete", strokeWidth = 1.35f) {
            moveTo(3f, 4.5f)
            horizontalLineTo(13f)
            moveTo(6f, 4.5f)
            verticalLineTo(3f)
            horizontalLineTo(10f)
            verticalLineTo(4.5f)
            moveTo(4.5f, 4.5f)
            lineTo(5.2f, 13f)
            horizontalLineTo(10.8f)
            lineTo(11.5f, 4.5f)
        }
    }

    val Terminal: ImageVector by lazy {
        stroke16("Terminal", strokeWidth = 1.35f) {
            moveTo(2.5f, 3.5f)
            horizontalLineTo(13.5f)
            verticalLineTo(12.5f)
            horizontalLineTo(2.5f)
            close()
            moveTo(4.8f, 6.2f)
            lineTo(6.8f, 8f)
            lineTo(4.8f, 9.8f)
            moveTo(8f, 9.8f)
            horizontalLineTo(11f)
        }
    }

    val Settings: ImageVector by lazy {
        stroke16("Settings", strokeWidth = 1.35f) {
            moveTo(6.8f, 2.2f)
            horizontalLineTo(9.2f)
            lineTo(9.6f, 3.7f)
            lineTo(10.7f, 4.3f)
            lineTo(12.1f, 3.7f)
            lineTo(13.3f, 5.8f)
            lineTo(12.2f, 6.8f)
            verticalLineTo(9.2f)
            lineTo(13.3f, 10.2f)
            lineTo(12.1f, 12.3f)
            lineTo(10.7f, 11.7f)
            lineTo(9.6f, 12.3f)
            lineTo(9.2f, 13.8f)
            horizontalLineTo(6.8f)
            lineTo(6.4f, 12.3f)
            lineTo(5.3f, 11.7f)
            lineTo(3.9f, 12.3f)
            lineTo(2.7f, 10.2f)
            lineTo(3.8f, 9.2f)
            verticalLineTo(6.8f)
            lineTo(2.7f, 5.8f)
            lineTo(3.9f, 3.7f)
            lineTo(5.3f, 4.3f)
            lineTo(6.4f, 3.7f)
            close()
            moveTo(9.8f, 8f)
            arcTo(1.8f, 1.8f, 0f, isMoreThanHalf = true, isPositiveArc = true, 6.2f, 8f)
            arcTo(1.8f, 1.8f, 0f, isMoreThanHalf = true, isPositiveArc = true, 9.8f, 8f)
            close()
        }
    }

    val Photo: ImageVector by lazy {
        stroke16("Photo", strokeWidth = 1.35f) {
            // Rounded outer frame (2.2..13.8, r = 1.8)
            moveTo(4.0f, 2.6f)
            horizontalLineTo(12.0f)
            curveTo(13.0f, 2.6f, 13.8f, 3.4f, 13.8f, 4.4f)
            verticalLineTo(11.6f)
            curveTo(13.8f, 12.6f, 13.0f, 13.4f, 12.0f, 13.4f)
            horizontalLineTo(4.0f)
            curveTo(3.0f, 13.4f, 2.2f, 12.6f, 2.2f, 11.6f)
            verticalLineTo(4.4f)
            curveTo(2.2f, 3.4f, 3.0f, 2.6f, 4.0f, 2.6f)
            close()
            // Sun dot
            moveTo(6.35f, 5.75f)
            arcTo(0.85f, 0.85f, 0f, isMoreThanHalf = true, isPositiveArc = true, 4.65f, 5.75f)
            arcTo(0.85f, 0.85f, 0f, isMoreThanHalf = true, isPositiveArc = true, 6.35f, 5.75f)
            close()
            // Clean mountain silhouette
            moveTo(2.6f, 11.9f)
            lineTo(6.1f, 8.6f)
            curveTo(6.5f, 8.2f, 7.1f, 8.2f, 7.5f, 8.6f)
            lineTo(9.4f, 10.5f)
            moveTo(8.6f, 9.7f)
            lineTo(10.4f, 7.9f)
            curveTo(10.8f, 7.5f, 11.4f, 7.5f, 11.8f, 7.9f)
            lineTo(13.6f, 9.8f)
        }
    }

    val FileDoc: ImageVector by lazy {
        stroke16("FileDoc", strokeWidth = 1.35f) {
            moveTo(4f, 2.2f)
            horizontalLineTo(9.5f)
            lineTo(12.5f, 5.2f)
            verticalLineTo(13.8f)
            horizontalLineTo(4f)
            close()
            moveTo(9.2f, 2.5f)
            verticalLineTo(5.5f)
            horizontalLineTo(12.2f)
        }
    }

    val Folder: ImageVector by lazy {
        stroke16("Folder", strokeWidth = 1.35f) {
            moveTo(2.2f, 4f)
            horizontalLineTo(6.5f)
            lineTo(8f, 5.5f)
            horizontalLineTo(13.8f)
            verticalLineTo(12.5f)
            horizontalLineTo(2.2f)
            close()
        }
    }

    val Paperclip: ImageVector by lazy {
        stroke16("Paperclip", strokeWidth = 1.35f) {
            // Classic diagonal paperclip strictly within 2.0..14.0 viewport
            moveTo(12.9f, 7.1f)
            lineTo(7.4f, 12.6f)
            curveTo(6.1f, 13.9f, 4.0f, 13.9f, 2.7f, 12.6f)
            curveTo(1.4f, 11.3f, 1.4f, 9.2f, 2.7f, 7.9f)
            lineTo(8.5f, 2.1f)
            curveTo(9.4f, 1.2f, 10.8f, 1.2f, 11.7f, 2.1f)
            curveTo(12.6f, 3.0f, 12.6f, 4.4f, 11.7f, 5.3f)
            lineTo(6.2f, 10.8f)
            curveTo(5.7f, 11.3f, 4.9f, 11.3f, 4.4f, 10.8f)
            curveTo(3.9f, 10.3f, 3.9f, 9.5f, 4.4f, 9.0f)
            lineTo(9.4f, 4.0f)
        }
    }

    val TextDoc: ImageVector by lazy {
        stroke16("TextDoc", strokeWidth = 1.4f) {
            moveTo(3f, 4f)
            horizontalLineTo(13f)
            moveTo(3f, 8f)
            horizontalLineTo(13f)
            moveTo(3f, 12f)
            horizontalLineTo(9.2f)
        }
    }

    val Connectors: ImageVector by lazy {
        stroke16("Connectors", strokeWidth = 1.35f) {
            moveTo(5.2f, 5.6f)
            horizontalLineTo(10.8f)
            verticalLineTo(9.4f)
            horizontalLineTo(5.2f)
            close()
            moveTo(6.4f, 5.6f)
            verticalLineTo(3.2f)
            moveTo(9.6f, 5.6f)
            verticalLineTo(3.2f)
            moveTo(8f, 9.4f)
            verticalLineTo(12.4f)
            curveTo(8f, 13.2f, 8.6f, 13.8f, 9.4f, 13.8f)
            horizontalLineTo(11.4f)
        }
    }

    val Download: ImageVector by lazy {
        stroke16("Download", strokeWidth = 1.35f) {
            moveTo(8f, 2.8f)
            verticalLineTo(10.2f)
            moveTo(4.7f, 7f)
            lineTo(8f, 10.3f)
            lineTo(11.3f, 7f)
            moveTo(2.8f, 12.6f)
            horizontalLineTo(13.2f)
        }
    }

    val ArrowBack: ImageVector by lazy {
        stroke16("ArrowBack") {
            moveTo(12.5f, 8f)
            horizontalLineTo(3.5f)
            moveTo(7.2f, 4.3f)
            lineTo(3.5f, 8f)
            lineTo(7.2f, 11.7f)
        }
    }

    val VoiceLive: ImageVector by lazy {
        stroke16("VoiceLive") {
            moveTo(2.5f, 6.5f)
            verticalLineTo(9.5f)
            moveTo(5.2f, 4.2f)
            verticalLineTo(11.8f)
            moveTo(8f, 2.5f)
            verticalLineTo(13.5f)
            moveTo(10.8f, 4.8f)
            verticalLineTo(11.2f)
            moveTo(13.5f, 6.5f)
            verticalLineTo(9.5f)
        }
    }

    val Mic: ImageVector by lazy {
        stroke16("Mic") {
            moveTo(6.2f, 4.2f)
            lineTo(6.2f, 8.2f)
            arcTo(1.8f, 1.8f, 0f, isMoreThanHalf = false, isPositiveArc = false, 9.8f, 8.2f)
            lineTo(9.8f, 4.2f)
            arcTo(1.8f, 1.8f, 0f, isMoreThanHalf = false, isPositiveArc = false, 6.2f, 4.2f)
            moveTo(4f, 8.2f)
            arcTo(4f, 4f, 0f, isMoreThanHalf = false, isPositiveArc = false, 12f, 8.2f)
            moveTo(8f, 12.2f)
            verticalLineTo(14f)
            moveTo(5.8f, 14f)
            horizontalLineTo(10.2f)
        }
    }

    val MicOff: ImageVector by lazy {
        stroke16("MicOff") {
            moveTo(6.2f, 4.2f)
            lineTo(6.2f, 7.6f)
            moveTo(9.8f, 8.2f)
            lineTo(9.8f, 4.2f)
            arcTo(1.8f, 1.8f, 0f, isMoreThanHalf = false, isPositiveArc = false, 6.2f, 4.2f)
            moveTo(4f, 8.2f)
            arcTo(4f, 4f, 0f, isMoreThanHalf = false, isPositiveArc = false, 11.4f, 10.2f)
            moveTo(8f, 12.2f)
            verticalLineTo(14f)
            moveTo(5.8f, 14f)
            horizontalLineTo(10.2f)
            moveTo(2.5f, 2.5f)
            lineTo(13.5f, 13.5f)
        }
    }

    val Eye: ImageVector by lazy {
        stroke16("Eye", strokeWidth = 1.35f) {
            moveTo(1.8f, 8f)
            curveTo(3.3f, 5.1f, 5.5f, 3.8f, 8f, 3.8f)
            curveTo(10.5f, 3.8f, 12.7f, 5.1f, 14.2f, 8f)
            curveTo(12.7f, 10.9f, 10.5f, 12.2f, 8f, 12.2f)
            curveTo(5.5f, 12.2f, 3.3f, 10.9f, 1.8f, 8f)
            close()
            moveTo(9.8f, 8f)
            arcTo(1.8f, 1.8f, 0f, isMoreThanHalf = true, isPositiveArc = true, 6.2f, 8f)
            arcTo(1.8f, 1.8f, 0f, isMoreThanHalf = true, isPositiveArc = true, 9.8f, 8f)
        }
    }

    val Code: ImageVector by lazy {
        stroke16("Code", strokeWidth = 1.4f) {
            moveTo(5.5f, 4.5f)
            lineTo(2.3f, 8f)
            lineTo(5.5f, 11.5f)
            moveTo(10.5f, 4.5f)
            lineTo(13.7f, 8f)
            lineTo(10.5f, 11.5f)
            moveTo(9f, 3.2f)
            lineTo(7f, 12.8f)
        }
    }

    val Fullscreen: ImageVector by lazy {
        stroke16("Fullscreen", strokeWidth = 1.4f) {
            moveTo(2.5f, 5.8f)
            verticalLineTo(2.5f)
            horizontalLineTo(5.8f)
            moveTo(10.2f, 2.5f)
            horizontalLineTo(13.5f)
            verticalLineTo(5.8f)
            moveTo(13.5f, 10.2f)
            verticalLineTo(13.5f)
            horizontalLineTo(10.2f)
            moveTo(5.8f, 13.5f)
            horizontalLineTo(2.5f)
            verticalLineTo(10.2f)
        }
    }

    val Work: ImageVector by lazy {
        stroke16("Work", strokeWidth = 1.35f) {
            moveTo(8f, 2.5f)
            lineTo(13.5f, 5.4f)
            lineTo(8f, 8.3f)
            lineTo(2.5f, 5.4f)
            close()
            moveTo(2.5f, 8.1f)
            lineTo(8f, 11f)
            lineTo(13.5f, 8.1f)
            moveTo(2.5f, 10.8f)
            lineTo(8f, 13.7f)
            lineTo(13.5f, 10.8f)
        }
    }

    val VolumeUp: ImageVector by lazy {
        stroke16("VolumeUp", strokeWidth = 1.35f) {
            moveTo(2.5f, 6.2f)
            horizontalLineTo(5.2f)
            lineTo(8.5f, 3.4f)
            verticalLineTo(12.6f)
            lineTo(5.2f, 9.8f)
            horizontalLineTo(2.5f)
            close()
            moveTo(10.8f, 5.6f)
            curveTo(11.9f, 6.8f, 11.9f, 9.2f, 10.8f, 10.4f)
            moveTo(12.7f, 3.8f)
            curveTo(14.4f, 6f, 14.4f, 10f, 12.7f, 12.2f)
        }
    }

    val ChevronRight: ImageVector by lazy {
        stroke16("ChevronRight", strokeWidth = 1.5f) {
            moveTo(6f, 3.5f)
            lineTo(10.5f, 8f)
            lineTo(6f, 12.5f)
        }
    }

    val Gauge: ImageVector by lazy {
        stroke16("Gauge", strokeWidth = 1.35f) {
            moveTo(2.4f, 11.4f)
            curveTo(1.7f, 8.2f, 3.7f, 4.4f, 8f, 4.4f)
            curveTo(12.3f, 4.4f, 14.3f, 8.2f, 13.6f, 11.4f)
            moveTo(8f, 10.6f)
            lineTo(10.8f, 7.2f)
            moveTo(7.2f, 11.2f)
            lineTo(8.8f, 11.2f)
        }
    }

    val AlertCircle: ImageVector by lazy {
        stroke16("AlertCircle", strokeWidth = 1.35f) {
            moveTo(8f, 2.2f)
            curveTo(11.2f, 2.2f, 13.8f, 4.8f, 13.8f, 8f)
            curveTo(13.8f, 11.2f, 11.2f, 13.8f, 8f, 13.8f)
            curveTo(4.8f, 13.8f, 2.2f, 11.2f, 2.2f, 8f)
            curveTo(2.2f, 4.8f, 4.8f, 2.2f, 8f, 2.2f)
            close()
            moveTo(8f, 5.2f)
            verticalLineTo(8.4f)
            moveTo(8f, 10.7f)
            verticalLineTo(10.9f)
        }
    }

    val Quote: ImageVector by lazy {
        stroke16("Quote", strokeWidth = 1.35f) {
            moveTo(3.2f, 6.2f)
            horizontalLineTo(6.8f)
            verticalLineTo(9.4f)
            curveTo(6.8f, 11.1f, 5.6f, 12.1f, 3.8f, 12.5f)
            moveTo(3.2f, 6.2f)
            verticalLineTo(9.2f)
            horizontalLineTo(6.8f)
            moveTo(9.2f, 6.2f)
            horizontalLineTo(12.8f)
            verticalLineTo(9.4f)
            curveTo(12.8f, 11.1f, 11.6f, 12.1f, 9.8f, 12.5f)
            moveTo(9.2f, 6.2f)
            verticalLineTo(9.2f)
            horizontalLineTo(12.8f)
        }
    }

    val Incognito: ImageVector by lazy {
        stroke16("Incognito", strokeWidth = 1.35f) {
            moveTo(2.4f, 7.6f)
            horizontalLineTo(13.6f)
            moveTo(4.2f, 7.6f)
            lineTo(5.3f, 3.6f)
            lineTo(8f, 4.4f)
            lineTo(10.7f, 3.6f)
            lineTo(11.8f, 7.6f)
            moveTo(5.4f, 10.2f)
            curveTo(6.4f, 10.2f, 7.1f, 10.9f, 7.1f, 11.8f)
            curveTo(7.1f, 12.7f, 6.4f, 13.4f, 5.4f, 13.4f)
            curveTo(4.4f, 13.4f, 3.7f, 12.7f, 3.7f, 11.8f)
            curveTo(3.7f, 10.9f, 4.4f, 10.2f, 5.4f, 10.2f)
            close()
            moveTo(10.6f, 10.2f)
            curveTo(11.6f, 10.2f, 12.3f, 10.9f, 12.3f, 11.8f)
            curveTo(12.3f, 12.7f, 11.6f, 13.4f, 10.6f, 13.4f)
            curveTo(9.6f, 13.4f, 8.9f, 12.7f, 8.9f, 11.8f)
            curveTo(8.9f, 10.9f, 9.6f, 10.2f, 10.6f, 10.2f)
            close()
            moveTo(7.1f, 11.6f)
            horizontalLineTo(8.9f)
        }
    }

    val PhoneOff: ImageVector by lazy {
        stroke16("PhoneOff", strokeWidth = 1.45f) {
            // Down-facing handset (classic hang-up silhouette) strictly inside 1.8..14.2
            moveTo(2.0f, 9.8f)
            curveTo(2.0f, 8.6f, 4.7f, 6.4f, 8.0f, 6.4f)
            curveTo(11.3f, 6.4f, 14.0f, 8.6f, 14.0f, 9.8f)
            lineTo(14.0f, 10.9f)
            curveTo(14.0f, 11.4f, 13.5f, 11.8f, 13.0f, 11.7f)
            lineTo(10.8f, 11.2f)
            curveTo(10.4f, 11.1f, 10.1f, 10.7f, 10.1f, 10.3f)
            lineTo(10.1f, 9.4f)
            curveTo(8.7f, 8.8f, 7.3f, 8.8f, 5.9f, 9.4f)
            lineTo(5.9f, 10.3f)
            curveTo(5.9f, 10.7f, 5.6f, 11.1f, 5.2f, 11.2f)
            lineTo(3.0f, 11.7f)
            curveTo(2.5f, 11.8f, 2.0f, 11.4f, 2.0f, 10.9f)
            close()
        }
    }

    val Captions: ImageVector by lazy {
        stroke16("Captions", strokeWidth = 1.35f) {
            moveTo(3.4f, 3.4f)
            horizontalLineTo(12.6f)
            curveTo(13.4f, 3.4f, 14.0f, 4.0f, 14.0f, 4.8f)
            verticalLineTo(11.2f)
            curveTo(14.0f, 12.0f, 13.4f, 12.6f, 12.6f, 12.6f)
            horizontalLineTo(3.4f)
            curveTo(2.6f, 12.6f, 2.0f, 12.0f, 2.0f, 11.2f)
            verticalLineTo(4.8f)
            curveTo(2.0f, 4.0f, 2.6f, 3.4f, 3.4f, 3.4f)
            close()
            moveTo(4.4f, 7.4f)
            horizontalLineTo(8.0f)
            moveTo(9.8f, 7.4f)
            horizontalLineTo(11.6f)
            moveTo(4.4f, 10.0f)
            horizontalLineTo(6.4f)
            moveTo(8.2f, 10.0f)
            horizontalLineTo(11.6f)
        }
    }

    private fun stroke16(
        name: String,
        strokeWidth: Float = 1.5f,
        block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 16.dp,
        defaultHeight = 16.dp,
        viewportWidth = 16f,
        viewportHeight = 16f
    ).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = strokeWidth,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = block
        )
    }.build()

    private fun vector24(
        name: String,
        block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(fill = SolidColor(Color.Black), pathFillType = PathFillType.NonZero, pathBuilder = block)
    }.build()
}
