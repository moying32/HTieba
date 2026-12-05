package dev.hydrogen.tieba.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Shared geometry and typescale. Presets choose ink/material, not random sizes. */
internal object HydrogenTokens {
    val space2 = 2.dp
    val space4 = 4.dp
    val space8 = 8.dp
    val space12 = 12.dp
    val space16 = 16.dp
    val space24 = 24.dp
    val pageInset = space16
    val readingWidth = 720.dp
    val divider = 1.dp
    const val MinimumTargetDp = 48f
    val minimumTarget = MinimumTargetDp.dp
    val actionIcon = 20.dp

    const val ControlRadius = 12
    const val FieldRadius = 12
    const val CardRadius = 16
    const val PanelRadius = 24
    val badge = RoundedCornerShape(space4)
    val media = RoundedCornerShape(space12)
    val pill = CircleShape
    val control = RoundedCornerShape(ControlRadius.dp)
    val field = RoundedCornerShape(FieldRadius.dp)
    val card = RoundedCornerShape(CardRadius.dp)
    val panel = RoundedCornerShape(PanelRadius.dp)
    val shapes = Shapes(badge, field, card, panel, panel)

    val pageTitle = Type(28, 36, FontWeight.Bold)
    val sectionTitle = Type(22, 30, FontWeight.SemiBold)
    val barTitle = Type(16, 24, FontWeight.SemiBold)
    val smallTitle = Type(14, 20, FontWeight.Medium)
    val longBody = Type(16, 27)
    val standardBody = Type(14, 22)
    val supporting = Type(12, 18)
    val controlLabel = Type(14, 20, FontWeight.Medium)
    val smallLabel = Type(12, 18, FontWeight.Medium)
    val badgeLabel = Type(11, 16, FontWeight.Medium)

    data class Type(val size: Int, val leading: Int, val weight: FontWeight = FontWeight.Normal) {
        fun apply(base: TextStyle, readingLarge: Boolean = false) = base.copy(
            fontSize = (size + if (readingLarge) 3 else 0).sp,
            lineHeight = (leading + if (readingLarge) 4 else 0).sp,
            fontWeight = weight,
        )
    }
}

internal object ThreadTokens {
    val title = HydrogenTokens.Type(22, 30, FontWeight.Bold)
    val author = HydrogenTokens.Type(14, 20, FontWeight.SemiBold)
    val originalBody = HydrogenTokens.Type(17, 25)
    val replyBody = HydrogenTokens.Type(15, 22)
    val nestedBody = HydrogenTokens.Type(14, 21)
    val metadata = HydrogenTokens.supporting
    val badge = HydrogenTokens.badgeLabel
    val badgeInset = 6.dp
    val originalAvatar = 44.dp
    val replyAvatar = 36.dp
    val nestedAvatar = 28.dp
    const val PortraitLimit = .75f
    const val LandscapeLimit = 2f
    const val MaxBadges = 2
    const val MaxPreviews = 2
}
