package ai.antigem.fastai.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import ai.antigem.R
import ai.antigem.fastai.data.brand.BrandLogo
import ai.antigem.fastai.data.brand.rememberProfilePhotoBitmap
import ai.antigem.fastai.data.local.AppSettings
import ai.antigem.fastai.ui.i18n.AppStrings
import ai.antigem.fastai.ui.theme.BackgroundDark
import ai.antigem.fastai.ui.theme.CardBorder
import ai.antigem.fastai.ui.theme.NeonCyan
import ai.antigem.fastai.ui.theme.SurfaceDark
import ai.antigem.fastai.ui.theme.SurfaceVariantDark
import ai.antigem.fastai.ui.theme.TextPrimary
import ai.antigem.fastai.ui.theme.TextSecondary

/**
 * Opener for the app-level navigation drawer. FastAiApp registers the real
 * drawer here; the top bars (which live inside individual screens) call
 * [open] from their hamburger button. Before v1.6 the Home top bar's menu
 * button only showed a snackbar — there was no drawer to open at all.
 */
object AppMenu {
    @Volatile
    var opener: (() -> Unit)? = null

    fun open() {
        opener?.invoke()
    }
}

/**
 * Content of the app navigation drawer: profile header (photo, name, email)
 * plus the main destinations. Rendered inside FastAiApp's
 * ModalNavigationDrawer.
 */
@Composable
fun AppDrawerContent(
    strings: AppStrings,
    displayName: String,
    email: String,
    currentRoute: String,
    unreadNotifications: Int,
    onNavigate: (String) -> Unit
) {
    val photoPath by AppSettings.profilePhotoPath.collectAsState()
    val photoBitmap = rememberProfilePhotoBitmap(photoPath)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceDark)
            .padding(horizontal = 16.dp, vertical = 20.dp)
    ) {
        // Brand header
        Row(verticalAlignment = Alignment.CenterVertically) {
            BrandLogo(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .border(1.dp, NeonCyan.copy(alpha = 0.5f), RoundedCornerShape(11.dp)),
                contentScale = ContentScale.Crop
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = "Fast AI",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = TextPrimary
                )
                Text(
                    text = "Your Smart AI Assistant",
                    fontSize = 10.sp,
                    color = TextSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Profile header
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(SurfaceVariantDark)
                    .border(1.dp, NeonCyan.copy(alpha = 0.5f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (photoBitmap != null) {
                    Image(
                        bitmap = photoBitmap.asImageBitmap(),
                        contentDescription = "Profile photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().height(46.dp)
                    )
                } else {
                    Text(
                        text = displayName.trim().firstOrNull()?.uppercase() ?: "U",
                        color = NeonCyan,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = displayName,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    maxLines = 1
                )
                Text(
                    text = email,
                    fontSize = 11.sp,
                    color = TextSecondary,
                    maxLines = 1
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(CardBorder))
        Spacer(modifier = Modifier.height(10.dp))

        DrawerItem(R.drawable.ic_home, strings.navHome, currentRoute == "home") { onNavigate("home") }
        DrawerItem(R.drawable.ic_chat, strings.navChat, currentRoute == "chat") { onNavigate("chat") }
        DrawerItem(R.drawable.ic_voice, strings.drawerCharacters, currentRoute == "characters") { onNavigate("characters") }
        DrawerItem(R.drawable.ic_tools, strings.navTools, currentRoute == "tools") { onNavigate("tools") }
        DrawerItem(R.drawable.ic_settings, strings.drawerApiHub, currentRoute == "api_management") { onNavigate("api_management") }
        DrawerItem(R.drawable.ic_more, strings.drawerMemory, currentRoute == "memory") { onNavigate("memory") }
        DrawerItem(
            R.drawable.ic_bell,
            strings.drawerNotifications,
            currentRoute == "notifications",
            badge = if (unreadNotifications > 0) unreadNotifications.toString() else null
        ) { onNavigate("notifications") }
        DrawerItem(R.drawable.ic_search, strings.drawerHelp, currentRoute == "help_center") { onNavigate("help_center") }
        DrawerItem(R.drawable.ic_settings, strings.navSettings, currentRoute == "settings") { onNavigate("settings") }

        Spacer(modifier = Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(BackgroundDark)
                .border(1.dp, CardBorder, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text(
                text = "Fast AI — Your Smart AI Assistant",
                fontSize = 10.sp,
                color = TextSecondary
            )
        }
    }
}

@Composable
private fun DrawerItem(
    iconRes: Int,
    label: String,
    selected: Boolean,
    badge: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) SurfaceVariantDark else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = label,
            tint = if (selected) NeonCyan else TextSecondary,
            modifier = Modifier.size(19.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) NeonCyan else TextPrimary,
            modifier = Modifier.weight(1f)
        )
        if (badge != null) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(NeonCyan)
                    .padding(horizontal = 7.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = badge,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = BackgroundDark
                )
            }
        }
    }
}
