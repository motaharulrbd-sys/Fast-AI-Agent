package ai.antigem.ui.remote

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.BuildConfig
import ai.antigem.data.remote.FastCodeRemote
import ai.antigem.data.remote.FastCodeRemoteConfig

/**
 * Admin-controlled gate drawn over the whole app (added 2026-12-14).
 * Does nothing until the owner configures Firebase (assets/fastcode-remote.json).
 * - version below admin's minVersionCode (or forceUpdate with a newer latest)
 *   -> full-screen Bengali "আপডেট করুন" block, old version cannot be used.
 * - maintenanceMode (fresh fetch only, so an offline phone is never locked
 *   out by a stale cache) -> maintenance screen.
 * - announcement -> dismissible banner at the top.
 * The existing version.json updater keeps working as fallback.
 */
@Composable
fun FastCodeRemoteGate() {
    val context = LocalContext.current
    var config by remember { mutableStateOf(FastCodeRemote.cached(context)) }
    var announcementDismissed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        FastCodeRemote.fetch(context)?.let { config = it }
    }

    val cfg = config ?: return
    val myVersion = BuildConfig.VERSION_CODE
    val updateBlocked = cfg.minVersionCode > myVersion ||
        (cfg.forceUpdate && cfg.minVersionCode > 0 && cfg.minVersionCode > myVersion)
    val maintenance = cfg.fresh && cfg.maintenanceMode

    when {
        updateBlocked -> BlockScreen(
            title = "আপডেট করুন",
            body = cfg.message.ifBlank {
                "FastCode-এর নতুন সংস্করণ এসেছে। পুরনো সংস্করণ আর চলবে না — অনুগ্রহ করে আপডেট করে নিন।"
            },
            primaryLabel = "এখনই আপডেট করুন",
            downloadUrl = cfg.downloadUrl
        )
        maintenance -> BlockScreen(
            title = "রক্ষণাবেক্ষণ চলছে",
            body = cfg.message.ifBlank {
                "কিছুক্ষণের জন্য FastCode বন্ধ রাখা হয়েছে। একটু পরে আবার চেষ্টা করুন।"
            },
            primaryLabel = null,
            downloadUrl = ""
        )
        cfg.announcement.isNotBlank() && !announcementDismissed -> {
            Box(Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(12.dp)
                        .fillMaxWidth()
                        .background(
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.shapes.medium
                        )
                        .padding(12.dp)
                ) {
                    Text(
                        cfg.announcement,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontSize = 14.sp
                    )
                    OutlinedButton(
                        onClick = { announcementDismissed = true },
                        modifier = Modifier.align(Alignment.End)
                    ) { Text("ঠিক আছে") }
                }
            }
        }
    }
}

@Composable
private fun BlockScreen(
    title: String,
    body: String,
    primaryLabel: String?,
    downloadUrl: String
) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("FastCode", fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Text(body, fontSize = 16.sp, textAlign = TextAlign.Center)
            if (primaryLabel != null && downloadUrl.isNotBlank()) {
                Button(onClick = {
                    try {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(downloadUrl))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (_: Exception) {
                        // no browser available; the block screen stays
                    }
                }) { Text(primaryLabel) }
            }
        }
    }
}
