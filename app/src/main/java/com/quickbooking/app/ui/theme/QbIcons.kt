package com.quickbooking.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Hand-built 24dp vector icons for concepts missing from material-icons-core.
 * Keeping them here avoids pulling in the heavy material-icons-extended artifact.
 */
object QbIcons {

    /**
     * Front view of a train: domed roof, wide split windshield, headlights
     * pushed to the lower corners with a centre grille (not mid-face eyes),
     * and bogie trapezoids attached under the corners. The previous glyph's
     * rectangular head, centred eye-circles and twin stub legs read as a
     * skull/robot at small sizes; this silhouette avoids all three.
     */
    val Train: ImageVector by lazy {
        ImageVector.Builder(
            name = "Qb.Train",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.EvenOdd
            ) {
                // Body: rounded roof shoulders, sides tapering slightly
                // down to a flat floor.
                moveTo(7.8f, 2.6f)
                lineTo(16.2f, 2.6f)
                curveTo(18.6f, 2.6f, 20f, 4.4f, 20f, 7f)
                lineTo(19.4f, 15.8f)
                curveTo(19.3f, 17.4f, 18.2f, 18.4f, 16.6f, 18.4f)
                lineTo(7.4f, 18.4f)
                curveTo(5.8f, 18.4f, 4.7f, 17.4f, 4.6f, 15.8f)
                lineTo(4f, 7f)
                curveTo(4f, 4.4f, 5.4f, 2.6f, 7.8f, 2.6f)
                close()
                // Windshield: two wide trapezoids split by a centre pillar.
                moveTo(8.6f, 5.2f)
                lineTo(11f, 5.2f)
                curveTo(11.4f, 5.2f, 11.55f, 5.5f, 11.55f, 6f)
                lineTo(11.55f, 9.6f)
                curveTo(11.55f, 10.1f, 11.25f, 10.4f, 10.8f, 10.4f)
                lineTo(7.9f, 10.4f)
                curveTo(7.45f, 10.4f, 7.15f, 10.05f, 7.3f, 9.55f)
                lineTo(8.15f, 6f)
                curveTo(8.2f, 5.5f, 8.35f, 5.2f, 8.6f, 5.2f)
                close()
                moveTo(13f, 5.2f)
                lineTo(15.4f, 5.2f)
                curveTo(15.65f, 5.2f, 15.8f, 5.5f, 15.85f, 6f)
                lineTo(16.7f, 9.55f)
                curveTo(16.85f, 10.05f, 16.55f, 10.4f, 16.1f, 10.4f)
                lineTo(13.2f, 10.4f)
                curveTo(12.75f, 10.4f, 12.45f, 10.1f, 12.45f, 9.6f)
                lineTo(12.45f, 6f)
                curveTo(12.45f, 5.5f, 12.6f, 5.2f, 13f, 5.2f)
                close()
                // Headlights in the lower corners.
                moveTo(7.4f, 13.45f)
                curveTo(8.2f, 13.45f, 8.85f, 14.1f, 8.85f, 14.9f)
                curveTo(8.85f, 15.7f, 8.2f, 16.35f, 7.4f, 16.35f)
                curveTo(6.6f, 16.35f, 5.95f, 15.7f, 5.95f, 14.9f)
                curveTo(5.95f, 14.1f, 6.6f, 13.45f, 7.4f, 13.45f)
                close()
                moveTo(16.6f, 13.45f)
                curveTo(17.4f, 13.45f, 18.05f, 14.1f, 18.05f, 14.9f)
                curveTo(18.05f, 15.7f, 17.4f, 16.35f, 16.6f, 16.35f)
                curveTo(15.8f, 16.35f, 15.15f, 15.7f, 15.15f, 14.9f)
                curveTo(15.15f, 14.1f, 15.8f, 13.45f, 16.6f, 13.45f)
                close()
                // Centre grille pill between the headlights.
                moveTo(11f, 14.25f)
                lineTo(13f, 14.25f)
                curveTo(13.65f, 14.25f, 13.65f, 15.55f, 13f, 15.55f)
                lineTo(11f, 15.55f)
                curveTo(10.35f, 15.55f, 10.35f, 14.25f, 11f, 14.25f)
                close()
            }
            // Bogies: trapezoids attached under the body corners (separate
            // path so their overlap with the body unions instead of the
            // EvenOdd body path punching holes where they coincide).
            path(fill = SolidColor(Color.Black)) {
                moveTo(5.6f, 17.4f)
                lineTo(10f, 17.4f)
                lineTo(9.35f, 20.7f)
                curveTo(9.3f, 21.2f, 8.95f, 21.5f, 8.45f, 21.5f)
                lineTo(7.15f, 21.5f)
                curveTo(6.65f, 21.5f, 6.3f, 21.2f, 6.25f, 20.7f)
                close()
                moveTo(14f, 17.4f)
                lineTo(18.4f, 17.4f)
                lineTo(17.75f, 20.7f)
                curveTo(17.7f, 21.2f, 17.35f, 21.5f, 16.85f, 21.5f)
                lineTo(15.55f, 21.5f)
                curveTo(15.05f, 21.5f, 14.7f, 21.2f, 14.65f, 20.7f)
                close()
            }
        }.build()
    }

    /** Two stacked sheets, used for "duplicate". */
    val Copy: ImageVector by lazy {
        ImageVector.Builder(
            name = "Qb.Copy",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            // Back sheet.
            path(fill = SolidColor(Color.Black)) {
                moveTo(6.5f, 8f)
                lineTo(12.5f, 8f)
                curveTo(13.88f, 8f, 15f, 9.12f, 15f, 10.5f)
                lineTo(15f, 18.5f)
                curveTo(15f, 19.88f, 13.88f, 21f, 12.5f, 21f)
                lineTo(6.5f, 21f)
                curveTo(5.12f, 21f, 4f, 19.88f, 4f, 18.5f)
                lineTo(4f, 10.5f)
                curveTo(4f, 9.12f, 5.12f, 8f, 6.5f, 8f)
                close()
            }
            // Front sheet as a ring so the back sheet shows through its window.
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.EvenOdd
            ) {
                moveTo(10.5f, 3f)
                lineTo(16.5f, 3f)
                curveTo(17.88f, 3f, 19f, 4.12f, 19f, 5.5f)
                lineTo(19f, 13.5f)
                curveTo(19f, 14.88f, 17.88f, 16f, 16.5f, 16f)
                lineTo(10.5f, 16f)
                curveTo(9.12f, 16f, 8f, 14.88f, 8f, 13.5f)
                lineTo(8f, 5.5f)
                curveTo(8f, 4.12f, 9.12f, 3f, 10.5f, 3f)
                close()
                moveTo(11.4f, 5.2f)
                lineTo(15.6f, 5.2f)
                curveTo(16.26f, 5.2f, 16.8f, 5.74f, 16.8f, 6.4f)
                lineTo(16.8f, 12.6f)
                curveTo(16.8f, 13.26f, 16.26f, 13.8f, 15.6f, 13.8f)
                lineTo(11.4f, 13.8f)
                curveTo(10.74f, 13.8f, 10.2f, 13.26f, 10.2f, 12.6f)
                lineTo(10.2f, 6.4f)
                curveTo(10.2f, 5.74f, 10.74f, 5.2f, 11.4f, 5.2f)
                close()
            }
        }.build()
    }

    /** Lightning bolt, used for the one-tap booking action. */
    val Bolt: ImageVector by lazy {
        ImageVector.Builder(
            name = "Qb.Bolt",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(13f, 2f)
                lineTo(4f, 14f)
                lineTo(10f, 14f)
                lineTo(8.5f, 22f)
                lineTo(20f, 10f)
                lineTo(13f, 10f)
                close()
            }
        }.build()
    }

    /** Golden lightning bolt, used for Tatkal / fast-booking accents. */
    val Lightning: ImageVector by lazy {
        ImageVector.Builder(
            name = "Qb.Lightning",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(13f, 2f)
                lineTo(4.5f, 13.5f)
                lineTo(10f, 13.5f)
                lineTo(8.5f, 22f)
                lineTo(19.5f, 10f)
                lineTo(13f, 10f)
                close()
            }
        }.build()
    }

    /** Two opposing vertical arrows, used for the From/To swap action. */
    val Swap: ImageVector by lazy {
        ImageVector.Builder(
            name = "Qb.Swap",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(16f, 17.01f)
                verticalLineTo(10f)
                horizontalLineTo(14f)
                verticalLineTo(17.01f)
                horizontalLineTo(11f)
                lineTo(15f, 21f)
                lineTo(19f, 17.01f)
                horizontalLineTo(16f)
                close()
                moveTo(9f, 3f)
                lineTo(5f, 6.99f)
                horizontalLineTo(8f)
                verticalLineTo(14f)
                horizontalLineTo(10f)
                verticalLineTo(6.99f)
                horizontalLineTo(13f)
                lineTo(9f, 3f)
                close()
            }
        }.build()
    }
}
