package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalAuraPalette
import com.example.util.AudioArtworkLoader

/**
 * Reusable asynchronous album artwork renderer shared across Songs list, Albums grid,
 * MiniPlayer, FloatingMusicBubble, and FullMusicPlayerDialog.
 *
 * - Immediately renders in-memory cached artwork on frame 1 (zero scroll flicker).
 * - Loads disk-cached or embedded artwork off the main thread.
 * - Shows a clean themed fallback icon only when no actual artwork is available.
 */
@Composable
fun SongArtworkImage(
    uri: String,
    contentDescription: String?,
    accentColor: Color,
    modifier: Modifier = Modifier,
    targetSizePx: Int = 144,
    isPlayingIndicator: Boolean = false,
    fallbackIcon: ImageVector = Icons.Default.MusicNote,
    fallbackIconSize: Dp = 22.dp
) {
    val context = LocalContext.current
    val palette = LocalAuraPalette.current

    var bitmap by remember(uri, targetSizePx) {
        mutableStateOf<Bitmap?>(AudioArtworkLoader.peekCachedAlbumArt(uri, targetSizePx))
    }

    LaunchedEffect(uri, targetSizePx) {
        if (bitmap == null && uri.isNotBlank() && !AudioArtworkLoader.isKnownMissing(uri)) {
            bitmap = AudioArtworkLoader.loadAlbumArt(context, uri, targetSizePx)
        }
    }

    Box(
        modifier = modifier.background(
            Brush.linearGradient(
                listOf(
                    accentColor.copy(alpha = if (palette.isLight) 0.16f else 0.28f),
                    palette.bgBottom
                )
            )
        ),
        contentAlignment = Alignment.Center
    ) {
        val loaded = bitmap
        if (loaded != null && !loaded.isRecycled) {
            Image(
                bitmap = loaded.asImageBitmap(),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (isPlayingIndicator) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.42f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Equalizer,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(fallbackIconSize)
                    )
                }
            }
        } else {
            Icon(
                imageVector = if (isPlayingIndicator) Icons.Default.Equalizer else fallbackIcon,
                contentDescription = contentDescription,
                tint = if (isPlayingIndicator) palette.primaryAccent else accentColor,
                modifier = Modifier.size(fallbackIconSize)
            )
        }
    }
}
