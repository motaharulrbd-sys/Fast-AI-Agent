package ai.antigem.fastai.ui.components

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.R
import ai.antigem.fastai.data.model.ChatMessage
import ai.antigem.fastai.data.model.MessageSender
import ai.antigem.fastai.ui.theme.CardBorder
import ai.antigem.fastai.ui.theme.CyanPurpleGradient
import ai.antigem.fastai.ui.theme.NeonCyan
import ai.antigem.fastai.ui.theme.SurfaceDark
import ai.antigem.fastai.ui.theme.TextPrimary
import ai.antigem.fastai.ui.theme.TextSecondary
import ai.antigem.fastai.ui.theme.TextTertiary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MessageBubble(
    message: ChatMessage,
    onCopyClick: (String) -> Unit = {}
) {
    val isUser = message.sender == MessageSender.USER
    val timeString = rememberFormattedTime(message.timestamp)

    // Assistant replies are cleaned for display: raw URLs (especially
    // DuckDuckGo search links) and trailing raw source blocks are stripped
    // from the body, and the sources are shown separately as domain names.
    // This also cleans history stored by older versions. Copy uses the
    // cleaned text too, so pasted replies stay tidy.
    // App-generated notices (⚠️ API-key setup, ❌ errors) are shown verbatim —
    // the setup notice's provider-portal link is information the user needs.
    val isAppNotice = message.content.startsWith("⚠️") || message.content.startsWith("❌")
    val displayContent = if (isUser || isAppNotice) {
        message.content
    } else {
        ai.antigem.fastai.data.chat.ReplyCleaner.clean(message.content)
    }
    val sourceDomains = if (isUser || isAppNotice) {
        emptyList()
    } else {
        (message.sourceDomains + ai.antigem.fastai.data.chat.ReplyCleaner.sourceDomains(message.content)).distinct()
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp, horizontal = 12.dp)
            .testTag(if (isUser) "user_message_row" else "ai_message_row"),
        horizontalArrangement = if (isUser) androidx.compose.foundation.layout.Arrangement.End else androidx.compose.foundation.layout.Arrangement.Start
    ) {
        if (!isUser) {
            // AI Avatar — high-resolution brand logo.
            ai.antigem.fastai.data.brand.BrandLogo(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .border(1.dp, NeonCyan.copy(alpha = 0.5f), CircleShape)
                    .padding(2.dp),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop
            )
            Spacer(modifier = Modifier.width(8.dp))
        }

        Column(
            // AI replies take (nearly) the full row width like the big chat
            // apps; user messages stay a narrower bubble on the right.
            modifier = if (!isUser) Modifier.weight(1f) else Modifier,
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
        ) {
            // Model Badge & Sender Name for AI
            if (!isUser) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(bottom = 3.dp)
                ) {
                    Text(
                        text = "Fast AI",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = NeonCyan
                    )
                    if (!message.providerName.isNullOrBlank()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "${message.providerName}${if (!message.modelName.isNullOrBlank()) " (${message.modelName})" else ""}",
                            fontSize = 10.sp,
                            color = TextTertiary
                        )
                    }
                }
            }

            // Message Bubble Box
            Box(
                modifier = Modifier
                    .then(
                        if (isUser) Modifier.widthIn(max = 280.dp)
                        else Modifier.fillMaxWidth()
                    )
                    .clip(
                        RoundedCornerShape(
                            topStart = 18.dp,
                            topEnd = 18.dp,
                            bottomStart = if (isUser) 18.dp else 4.dp,
                            bottomEnd = if (isUser) 4.dp else 18.dp
                        )
                    )
                    .background(
                        if (isUser) CyanPurpleGradient else androidx.compose.ui.graphics.SolidColor(SurfaceDark)
                    )
                    .then(
                        if (!isUser) Modifier.border(1.dp, CardBorder, RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 4.dp, bottomEnd = 18.dp))
                        else Modifier
                    )
                    .padding(horizontal = 14.dp, vertical = if (isUser) 10.dp else 12.dp)
            ) {
                if (isUser) {
                    // Plain text stays most readable on the gradient.
                    Text(
                        text = displayContent,
                        color = androidx.compose.ui.graphics.Color.White,
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                } else {
                    MarkdownText(
                        text = displayContent,
                        color = TextPrimary,
                        fontSize = 15.sp,
                        lineHeight = 22.sp
                    )
                }
            }

            // Neat sources row: domain names only, never raw URLs.
            if (sourceDomains.isNotEmpty()) {
                val strings = ai.antigem.fastai.ui.i18n.appStrings()
                Text(
                    text = "${strings.sources}: ${sourceDomains.take(4).joinToString(", ")}",
                    fontSize = 10.sp,
                    color = TextTertiary,
                    modifier = Modifier.padding(top = 3.dp)
                )
            }

            // Timestamp & Copy Option
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 2.dp)
            ) {
                Text(
                    text = timeString,
                    fontSize = 10.sp,
                    color = TextTertiary
                )
                if (!isUser) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Copy",
                        fontSize = 10.sp,
                        color = NeonCyan,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clickable { onCopyClick(displayContent) }
                            .padding(2.dp)
                    )
                }
            }
        }

        if (isUser) {
            Spacer(modifier = Modifier.width(8.dp))
            // User avatar — profile photo when set, else the initial placeholder.
            val photoPath by ai.antigem.fastai.data.local.AppSettings.profilePhotoPath
                .collectAsState()
            val photoBitmap = ai.antigem.fastai.data.brand.rememberProfilePhotoBitmap(photoPath)
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(SurfaceDark)
                    .border(1.dp, NeonCyan.copy(alpha = 0.4f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (photoBitmap != null) {
                    Image(
                        bitmap = photoBitmap.asImageBitmap(),
                        contentDescription = "Profile photo",
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.size(32.dp).clip(CircleShape)
                    )
                } else {
                    Text(
                        text = "U",
                        color = TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberFormattedTime(timestamp: Long): String {
    val formatter = SimpleDateFormat("h:mm a", Locale.getDefault())
    return formatter.format(Date(timestamp))
}
