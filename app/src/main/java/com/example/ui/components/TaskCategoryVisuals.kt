package com.example.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.DiamondCyan
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.IndigoAccent

data class TaskCategoryVisual(
    val icon: ImageVector,
    val tint: Color
)

object TaskCategoryVisuals {
    fun forCategory(categoryOrKey: String): TaskCategoryVisual {
        val key = categoryOrKey.trim().lowercase()
        return when {
            key == "telegram_channel_join" || key == "telegram channel join" ->
                TaskCategoryVisual(Icons.AutoMirrored.Filled.Send, DiamondCyan)
            key == "telegram_post_reaction" || key == "telegram post reaction" ->
                TaskCategoryVisual(Icons.Filled.ThumbUp, IndigoAccent)
            key == "youtube_subscribe" || key == "youtube subscribe" ->
                TaskCategoryVisual(Icons.Filled.Subscriptions, CoralDanger)
            key == "youtube_like" || key == "youtube like" ->
                TaskCategoryVisual(Icons.Filled.Favorite, CoralDanger)
            key == "youtube_views" || key == "youtube views" || key.contains("youtube") ->
                TaskCategoryVisual(Icons.Filled.PlayCircle, CoralDanger)
            key == "instagram_followers" || key == "instagram followers" ->
                TaskCategoryVisual(Icons.Filled.PersonAdd, GoldAccent)
            key == "instagram_likes" || key == "instagram likes" ->
                TaskCategoryVisual(Icons.Filled.Favorite, GoldAccent)
            key == "instagram_comment" || key == "instagram comment" ->
                TaskCategoryVisual(Icons.AutoMirrored.Filled.Chat, EmeraldPrimary)
            else ->
                TaskCategoryVisual(Icons.Filled.TaskAlt, EmeraldPrimary)
        }
    }
}
