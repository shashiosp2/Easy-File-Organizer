package com.example.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.WorkOutline
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.model.InboxCategory
import com.example.ui.theme.AudioAmber
import com.example.ui.theme.AudioAmberBgDark
import com.example.ui.theme.AudioAmberBgLight
import com.example.ui.theme.PhotoCoral
import com.example.ui.theme.PhotoCoralBgDark
import com.example.ui.theme.PhotoCoralBgLight
import com.example.ui.theme.TextSage
import com.example.ui.theme.TextSageBgDark
import com.example.ui.theme.TextSageBgLight
import com.example.ui.theme.VideoCobalt
import com.example.ui.theme.VideoCobaltBgDark
import com.example.ui.theme.VideoCobaltBgLight
import java.util.Locale

data class CategoryVisualStyle(
    val icon: ImageVector,
    val accent: Color,
    val container: Color
)

@Composable
fun InboxCategory.visualStyle(): CategoryVisualStyle {
    val dark = isSystemInDarkTheme()
    return when (this) {
        InboxCategory.AUDIO -> CategoryVisualStyle(
            icon = Icons.Rounded.AudioFile,
            accent = AudioAmber,
            container = if (dark) AudioAmberBgDark else AudioAmberBgLight
        )
        InboxCategory.TEXT -> CategoryVisualStyle(
            icon = Icons.Rounded.Description,
            accent = TextSage,
            container = if (dark) TextSageBgDark else TextSageBgLight
        )
        InboxCategory.PHOTOS -> CategoryVisualStyle(
            icon = Icons.Rounded.PhotoLibrary,
            accent = PhotoCoral,
            container = if (dark) PhotoCoralBgDark else PhotoCoralBgLight
        )
        InboxCategory.VIDEOS -> CategoryVisualStyle(
            icon = Icons.Rounded.VideoLibrary,
            accent = VideoCobalt,
            container = if (dark) VideoCobaltBgDark else VideoCobaltBgLight
        )
    }
}

fun outboxFolderIcon(folderName: String): ImageVector {
    return when (folderName.lowercase(Locale.US)) {
        "archive" -> Icons.Rounded.Inventory2
        "work" -> Icons.Rounded.WorkOutline
        "social media" -> Icons.Rounded.Share
        "projects" -> Icons.Rounded.RocketLaunch
        "new" -> Icons.Rounded.CreateNewFolder
        else -> Icons.Rounded.Folder
    }
}
