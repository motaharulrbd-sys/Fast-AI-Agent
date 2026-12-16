package ai.antigem.fastai.ui.components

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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.fastai.data.repository.UpdateState
import ai.antigem.fastai.data.update.AppUpdater
import ai.antigem.fastai.ui.theme.AccentGreen
import ai.antigem.fastai.ui.theme.CardBorder
import ai.antigem.fastai.ui.theme.SurfaceDark
import ai.antigem.fastai.ui.theme.TextPrimary
import ai.antigem.fastai.ui.theme.TextSecondary
import kotlinx.coroutines.launch

/**
 * Auto-update prompt: shown only when the admin panel publishes a
 * newer version (config/update). Download + Android install prompt;
 * "Later" dismisses for this session.
 */
@Composable
fun UpdatePrompt(update: UpdateState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var dismissed by remember(update.latestVersionCode) { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0) }
    var failed by remember { mutableStateOf(false) }

    val current = remember { AppUpdater.currentVersionCode(context) }
    if (dismissed || update.downloadUrl.isBlank() ||
        update.latestVersionCode <= current
    ) return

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
                "Update available" +
                    if (update.latestVersion.isNotBlank())
                        " — v${update.latestVersion}" else "",
                fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextPrimary
            )
            if (update.message.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(update.message, fontSize = 14.sp, color = TextSecondary)
            }
            if (downloading) {
                Spacer(modifier = Modifier.height(14.dp))
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth(),
                    color = AccentGreen
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text("$progress%", fontSize = 13.sp, color = TextSecondary)
            }
            if (failed) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "Download failed. Try again.",
                    fontSize = 13.sp, color = TextSecondary
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Row {
                Box(
                    modifier = Modifier.weight(1f)
                        .clip(RoundedCornerShape(99.dp))
                        .background(AccentGreen)
                        .clickable(enabled = !downloading) {
                            if (!AppUpdater.canInstall(context)) {
                                AppUpdater.openInstallPermission(context)
                            }
                            downloading = true
                            failed = false
                            progress = 0
                            scope.launch {
                                val file = AppUpdater.download(
                                    context, update.downloadUrl
                                ) { progress = it }
                                downloading = false
                                if (file != null) {
                                    AppUpdater.install(context, file)
                                } else {
                                    failed = true
                                }
                            }
                        }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Update now", color = Color.White,
                        fontSize = 15.sp, fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Box(
                    modifier = Modifier.weight(1f)
                        .clip(RoundedCornerShape(99.dp))
                        .border(1.dp, CardBorder, RoundedCornerShape(99.dp))
                        .clickable(enabled = !downloading) { dismissed = true }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Later", fontSize = 15.sp,
                        fontWeight = FontWeight.Bold, color = TextPrimary
                    )
                }
            }
        }
    }
}
