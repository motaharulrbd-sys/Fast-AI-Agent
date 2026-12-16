package ai.antigem.fastai.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.R
import ai.antigem.fastai.ui.theme.BackgroundDark
import ai.antigem.fastai.ui.theme.CardBorder
import ai.antigem.fastai.ui.theme.FastAiGradient
import ai.antigem.fastai.ui.theme.NeonCyan
import ai.antigem.fastai.ui.theme.SurfaceDark
import ai.antigem.fastai.ui.theme.TextSecondary

@Composable
fun BottomNavigationBar(
    currentRoute: String,
    onNavigate: (String) -> Unit,
    onMicClick: () -> Unit = {}
) {
    val strings = ai.antigem.fastai.ui.i18n.appStrings()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.Transparent)
            // Edge-to-edge: lift the whole bar (incl. the mic FAB) above the
            // system navigation bar; without this the bar's buttons sit
            // underneath the phone's Home/Back/Recents buttons.
            .navigationBarsPadding()
    ) {
        // Main Navigation Bar Container
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .align(Alignment.BottomCenter)
                .background(SurfaceDark.copy(alpha = 0.95f))
                .border(1.dp, CardBorder, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            // Home Tab
            BottomNavItem(
                iconRes = R.drawable.ic_home,
                label = strings.navHome,
                isSelected = currentRoute == "home",
                onClick = { onNavigate("home") },
                testTag = "nav_home"
            )

            // Chat Tab
            BottomNavItem(
                iconRes = R.drawable.ic_chat,
                label = strings.navChat,
                isSelected = currentRoute == "chat",
                onClick = { onNavigate("chat") },
                testTag = "nav_chat"
            )

            // Center Spacer for the protruding Mic FAB
            Spacer(modifier = Modifier.size(56.dp))

            // Tools Tab
            BottomNavItem(
                iconRes = R.drawable.ic_tools,
                label = strings.navTools,
                isSelected = currentRoute == "tools",
                onClick = { onNavigate("tools") },
                testTag = "nav_tools"
            )

            // Settings Tab
            BottomNavItem(
                iconRes = R.drawable.ic_settings,
                label = strings.navSettings,
                isSelected = currentRoute == "settings",
                onClick = { onNavigate("settings") },
                testTag = "nav_settings"
            )
        }

        // Center Large Glowing Mic FAB
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = (-14).dp)
                .size(64.dp)
                .shadow(
                    elevation = 18.dp,
                    shape = CircleShape,
                    ambientColor = NeonCyan,
                    spotColor = NeonCyan
                )
                .clip(CircleShape)
                .background(FastAiGradient)
                .clickable { onMicClick() }
                .testTag("center_mic_fab"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(BackgroundDark),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_mic),
                    contentDescription = "Voice Assistant",
                    tint = NeonCyan,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

@Composable
private fun BottomNavItem(
    iconRes: Int,
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val activeColor = NeonCyan
    val inactiveColor = TextSecondary

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag(testTag)
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = label,
            tint = if (isSelected) activeColor else inactiveColor,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = label,
            color = if (isSelected) activeColor else inactiveColor,
            fontSize = 11.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}
