package com.example.ui.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

data class MeebaNavItemData(
    val key: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

@Composable
fun MeebaChildBottomNavigation(
    items: List<MeebaNavItemData>,
    selectedKey: String,
    stageSpec: MeebaAgeVisualSpec,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeColor = if (stageSpec.isPlayfulChildMode) {
        MeebaDesignTokens.PlayfulPurpleDeep
    } else {
        stageSpec.accentPrimary
    }
    val indicatorColor = if (stageSpec.isPlayfulChildMode) {
        MeebaDesignTokens.Lavender
    } else {
        stageSpec.accentPrimarySoft
    }

    Surface(
        color = MeebaDesignTokens.SoftWhite,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        border = BorderStroke(1.dp, stageSpec.cardBorder),
        shadowElevation = if (stageSpec.isPlayfulChildMode) 6.dp else 2.dp,
        modifier = modifier
    ) {
        NavigationBar(
            containerColor = Color.Transparent,
            tonalElevation = 0.dp,
            windowInsets = WindowInsets.navigationBars
        ) {
            items.forEach { item ->
                val selected = item.key == selectedKey
                NavigationBarItem(
                    selected = selected,
                    onClick = { onSelect(item.key) },
                    icon = {
                        Icon(
                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                            contentDescription = item.label,
                            modifier = Modifier.size(if (stageSpec.isLittleSpeaker) 26.dp else 23.dp)
                        )
                    },
                    label = {
                        Text(
                            text = item.label,
                            style = MeebaTypography.navLabel(stageSpec.stage, item.label).copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold
                            ),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = activeColor,
                        selectedTextColor = activeColor,
                        indicatorColor = indicatorColor,
                        unselectedIconColor = MeebaDesignTokens.MutedText,
                        unselectedTextColor = MeebaDesignTokens.MutedText
                    ),
                    modifier = Modifier.testTag(item.testTag)
                )
            }
        }
    }
}

@Composable
fun MeebaChildNavigationRail(
    items: List<MeebaNavItemData>,
    selectedKey: String,
    stageSpec: MeebaAgeVisualSpec,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeColor = if (stageSpec.isPlayfulChildMode) {
        MeebaDesignTokens.PlayfulPurpleDeep
    } else {
        stageSpec.accentPrimary
    }
    val indicatorColor = if (stageSpec.isPlayfulChildMode) {
        MeebaDesignTokens.Lavender
    } else {
        stageSpec.accentPrimarySoft
    }

    NavigationRail(
        containerColor = MeebaDesignTokens.SoftWhite,
        modifier = modifier
    ) {
        items.forEach { item ->
            val selected = item.key == selectedKey
            NavigationRailItem(
                selected = selected,
                onClick = { onSelect(item.key) },
                icon = {
                    Icon(
                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                        contentDescription = item.label,
                        modifier = Modifier.size(24.dp)
                    )
                },
                label = {
                    Text(
                        text = item.label,
                        style = MeebaTypography.navLabel(stageSpec.stage, item.label).copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        ),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = activeColor,
                    selectedTextColor = activeColor,
                    indicatorColor = indicatorColor,
                    unselectedIconColor = MeebaDesignTokens.MutedText,
                    unselectedTextColor = MeebaDesignTokens.MutedText
                ),
                modifier = Modifier.testTag(item.testTag)
            )
        }
    }
}
