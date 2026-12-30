package com.droidspaces.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.dp

/**
 * The app's own mark, the three bars of the launcher icon, as a 24dp glyph that
 * tints like a Material icon. Every place the UI showed a disk for a container
 * or its storage draws this instead, so Icons.Default.Storage has no caller.
 */
object DsIcons {
    val Logo: ImageVector by lazy {
        ImageVector.Builder(name = "Droidspaces", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 48f, viewportHeight = 48f).apply {
            // The paths are ic_launcher_foreground's. The bars span 28.7 of the 48
            // viewport; 1.4 brings them to the 40 units that match the 20/24 glyph box
            // Material icons use, centred on the mark's own centre.
            group(scaleX = 1.4f, scaleY = 1.4f, pivotX = 24f, pivotY = 24.2f) {
                addPath(pathData = addPathNodes("M36.85 30.16H11.15c-0.82 0 -1.48 0.68 -1.48 1.52v3.05c0 0.84 0.66 1.52 1.48 1.52h25.69c0.82 0 1.48 -0.68 1.48 -1.52v-3.05c0 -0.84 -0.66 -1.52 -1.48 -1.52ZM12.58 34.97c-0.95 0 -1.73 -0.79 -1.73 -1.77s0.77 -1.77 1.73 -1.77 1.73 0.79 1.73 1.77 -0.77 1.77 -1.73 1.77Z"), fill = SolidColor(Color.Black))
                addPath(pathData = addPathNodes("M36.85 21.00H11.15c-0.82 0 -1.48 0.68 -1.48 1.52v3.05c0 0.84 0.66 1.52 1.48 1.52h25.69c0.82 0 1.48 -0.68 1.48 -1.52v-3.05c0 -0.84 -0.66 -1.52 -1.48 -1.52ZM12.58 25.82c-0.95 0 -1.73 -0.79 -1.73 -1.77s0.77 -1.77 1.73 -1.77 1.73 0.79 1.73 1.77 -0.77 1.77 -1.73 1.77Z"), fill = SolidColor(Color.Black))
                addPath(pathData = addPathNodes("M36.84 11.74H11.15c-0.82 0 -1.48 0.68 -1.48 1.52v3.05c0 0.84 0.66 1.52 1.48 1.52h25.69c0.82 0 1.48 -0.68 1.48 -1.52v-3.05c0 -0.84 -0.66 -1.52 -1.48 -1.52ZM12.58 16.57c-0.95 0 -1.73 -0.79 -1.73 -1.77s0.77 -1.77 1.73 -1.77 1.73 0.79 1.73 1.77 -0.77 1.77 -1.73 1.77Z"), fill = SolidColor(Color.Black))
            }
        }.build()
    }

    /** Material Symbols' memory_alt, a memory module: the icon library only has the chip, which reads as a CPU. */
    val MemoryAlt: ImageVector by lazy {
        ImageVector.Builder(name = "MemoryAlt", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 960f, viewportHeight = 960f).apply {
            group(translationY = 960f) {
                addPath(pathData = addPathNodes("M240-360h80v-240h-80v240Zm200 0h80v-240h-80v240Zm200 0h80v-240h-80v240Zm-480 80h640v-400H160v400Zm0 0v-400 400Zm40 160v-80h-40q-33 0-56.5-23.5T80-280v-400q0-33 23.5-56.5T160-760h40v-80h80v80h160v-80h80v80h160v-80h80v80h40q33 0 56.5 23.5T880-680v400q0 33-23.5 56.5T800-200h-40v80h-80v-80H520v80h-80v-80H280v80h-80Z"), fill = SolidColor(Color.Black))
            }
        }.build()
    }

    /**
     * Zygone's own mark, a penguin out of its egg, for the Zygone Display rows. The path is
     * the one-colour drawing of its app, app/res/drawable/tile.xml in ravindu644/zygone at
     * 4bd2bb5, which already sits in a 24 unit box.
     */
    val Zygone: ImageVector by lazy {
        ImageVector.Builder(name = "Zygone", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            addPath(
                pathData = addPathNodes("M3.68 14.79L3.70 14.85L3.76 14.91L3.80 14.94L3.88 14.98L5.35 15.19L5.44 15.16L5.50 15.13L6.15 14.70L6.15 9.60L6.16 9.41L6.19 9.12L6.25 8.84L6.34 8.56L6.45 8.30L6.59 8.04L6.76 7.80L6.95 7.58L7.15 7.38L7.38 7.20L7.71 7L7.97 6.87L8.34 6.75L8.71 6.68L9.10 6.65L9.49 6.68L9.86 6.75L10.23 6.87L10.57 7.05L10.90 7.26L11.12 7.45L11.38 7.73L11.61 8.04L11.79 8.38L11.92 8.74L12 9.06L12.05 8.84L12.14 8.56L12.25 8.30L12.35 8.12L12.50 7.88L12.68 7.65L12.88 7.45L13.03 7.32L13.26 7.15L13.43 7.05L13.60 6.95L13.86 6.84L14.14 6.75L14.42 6.69L14.61 6.66L14.90 6.65L15.09 6.66L15.38 6.69L15.76 6.78L15.94 6.84L16.20 6.95L16.54 7.15L16.85 7.38L17.05 7.58L17.18 7.73L17.30 7.88L17.45 8.12L17.55 8.30L17.66 8.56L17.72 8.74L17.79 9.02L17.84 9.31L17.85 9.50L17.85 14.70L18.50 15.13L18.56 15.16L18.65 15.19L20.08 14.98L20.20 14.94L20.26 14.89L20.30 14.85L20.33 14.77L20.34 14.70L20.39 13.99L20.39 13.19L20.37 12.75L20.29 11.91L20.23 11.47L20.07 10.62L19.87 9.79L19.75 9.36L19.48 8.54L19.32 8.13L18.98 7.35L18.79 6.95L18.40 6.22L18.18 5.84L17.73 5.15L17.24 4.51L16.72 3.91L16.17 3.37L15.88 3.13L15.59 2.90L15.29 2.68L14.98 2.48L14.67 2.30L14.35 2.14L14.05 2.01L13.72 1.89L13.39 1.79L13.05 1.71L12.68 1.65L12.34 1.61L12.02 1.60L11.66 1.61L11.32 1.65L10.95 1.71L10.61 1.79L10.28 1.89L9.95 2.01L9.63 2.16L9.31 2.32L9 2.50L8.70 2.69L8.41 2.90L8.12 3.13L7.83 3.37L7.28 3.91L6.75 4.52L6.26 5.17L5.81 5.86L5.39 6.59L5.20 6.96L4.85 7.73L4.52 8.54L4.25 9.36L4.13 9.77L3.93 10.62L3.77 11.47L3.66 12.34L3.61 13.19L3.61 14L3.63 14.39L3.66 14.70zM10.64 9.88L10.60 9.64L10.50 9.41L10.37 9.21L10.19 9.03L9.99 8.90L9.76 8.80L9.52 8.76L9.28 8.76L9.04 8.80L8.81 8.90L8.61 9.03L8.43 9.21L8.30 9.41L8.20 9.64L8.16 9.88L8.16 10.12L8.20 10.36L8.30 10.59L8.43 10.79L8.61 10.97L8.81 11.10L9.04 11.20L9.28 11.24L9.52 11.24L9.76 11.20L9.99 11.10L10.19 10.97L10.37 10.79L10.50 10.59L10.60 10.36L10.64 10.12zM15.84 9.88L15.80 9.64L15.70 9.41L15.57 9.21L15.39 9.03L15.19 8.90L14.96 8.80L14.72 8.76L14.48 8.76L14.24 8.80L14.01 8.90L13.81 9.03L13.63 9.21L13.50 9.41L13.40 9.64L13.36 9.88L13.36 10.12L13.40 10.36L13.50 10.59L13.63 10.79L13.81 10.97L14.01 11.10L14.24 11.20L14.48 11.24L14.72 11.24L14.96 11.20L15.19 11.10L15.39 10.97L15.57 10.79L15.70 10.59L15.80 10.36L15.84 10.12zM11.73 14.36L11.85 14.42L11.93 14.45L12.02 14.45L12.11 14.44L12.19 14.41L12.30 14.33L14.13 12.30L14.19 12.23L14.23 12.15L14.25 12.06L14.25 11.97L14.23 11.88L14.20 11.80L14.15 11.72L14.09 11.66L14.02 11.61L13.93 11.57L13.80 11.55L10.20 11.55L10.11 11.56L10.02 11.59L9.91 11.66L9.85 11.72L9.78 11.84L9.76 11.92L9.75 12.01L9.77 12.15L9.84 12.27L11.67 14.30zM4.63 17L4.50 17.05L4.40 17.15L4.35 17.28L4.34 17.42L4.38 17.52L4.53 17.85L4.84 18.42L5.20 18.98L5.61 19.51L5.82 19.76L6.26 20.21L6.77 20.64L7.29 21.02L7.84 21.35L8.42 21.65L9.02 21.89L9.65 22.09L10.30 22.24L10.97 22.34L11.66 22.39L12.34 22.39L13.03 22.34L13.39 22.29L14.05 22.17L14.69 21.99L15.30 21.77L15.90 21.50L16.46 21.18L17 20.82L17.50 20.42L17.97 19.98L18.39 19.51L18.80 18.98L19.16 18.42L19.48 17.83L19.63 17.49L19.66 17.35L19.65 17.24L19.60 17.15L19.53 17.07L19.40 17.01L19.25 17L18.70 17.08L18.62 17.08L18.52 17.04L15.53 15.05L15.43 15L15.32 14.99L15.19 15.02L15.09 15.08L12.23 17.51L12.14 17.56L12.07 17.58L12 17.59L11.90 17.58L11.77 17.51L8.91 15.08L8.81 15.02L8.71 14.99L8.57 15L8.47 15.05L5.48 17.04L5.38 17.08L5.30 17.08L4.75 17z"),
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.EvenOdd
            )
        }.build()
    }
}
