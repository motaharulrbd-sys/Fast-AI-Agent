package ai.antigem.fastai.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.fastai.data.repository.TelegramBannerState
import ai.antigem.fastai.ui.theme.AccentGreen
import ai.antigem.fastai.ui.theme.CardBorder
import ai.antigem.fastai.ui.theme.SurfaceDark
import ai.antigem.fastai.ui.theme.TextPrimary
import ai.antigem.fastai.ui.theme.TextSecondary

/**
 * Telegram-join banner dialog, shown on app open. Text, link and the
 * on/off switch come from the admin panel (Firestore
 * `config/telegramBanner`); built-in defaults point at the owner's
 * channel. "পরে" dismisses it for this session only.
 */
@Composable
fun TelegramJoinPrompt(banner: TelegramBannerState) {
    val context = LocalContext.current
    var dismissed by remember { mutableStateOf(false) }

    if (dismissed || !banner.active || banner.link.isBlank()) return

    Box(
        modifier = Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(SurfaceDark)
                .border(1.dp, CardBorder, RoundedCornerShape(20.dp))
                .padding(20.dp)
        ) {
            Text(
                banner.title,
                fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextPrimary
            )
            if (banner.message.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(banner.message, fontSize = 14.sp, color = TextSecondary)
            }
            Spacer(modifier = Modifier.height(16.dp))
            Row {
                Box(
                    modifier = Modifier.weight(1f)
                        .clip(RoundedCornerShape(99.dp))
                        .background(AccentGreen)
                        .clickable {
                            try {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(banner.link))
                                )
                            } catch (_: Exception) { }
                            dismissed = true
                        }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        banner.buttonText, color = Color.White,
                        fontSize = 15.sp, fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Box(
                    modifier = Modifier.weight(1f)
                        .clip(RoundedCornerShape(99.dp))
                        .border(1.dp, CardBorder, RoundedCornerShape(99.dp))
                        .clickable { dismissed = true }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "পরে", fontSize = 15.sp,
                        fontWeight = FontWeight.Bold, color = TextPrimary
                    )
                }
            }
        }
    }
}
