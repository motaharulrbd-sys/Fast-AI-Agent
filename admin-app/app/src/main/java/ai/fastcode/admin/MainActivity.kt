package ai.fastcode.admin

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

// ====== এখানে আপনার Firebase তথ্য বসান (SETUP-BN.md দেখুন) ======
private const val FIREBASE_PROJECT_ID = "fastcode-67de9"
private const val FIREBASE_API_KEY = "AIzaSyAzjFsj2MdfqmGWZkh6CBKc3Hp08NNg6Wc"
private const val ADMIN_EMAIL = "motaharul.r.bd@gmail.com"
// =================================================================

/**
 * FastCode Admin app: login with the admin email, edit Firestore config/app.
 * Plain REST (Identity Toolkit + Firestore) — no Firebase SDK needed.
 * Firestore rules enforce admin-only writes server-side (SETUP-BN.md).
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { AdminScreen() } }
    }
}

@Composable
private fun AdminScreen() {
    val scope = rememberCoroutineScope()
    var idToken by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    var minVersionCode by remember { mutableStateOf("0") }
    var latestVersion by remember { mutableStateOf("") }
    var downloadUrl by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var announcement by remember { mutableStateOf("") }
    var forceUpdate by remember { mutableStateOf(false) }
    var maintenanceMode by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("FastCode Admin", style = MaterialTheme.typography.headlineMedium)
        if (FIREBASE_API_KEY.startsWith("YOUR_")) {
            Text("আগে MainActivity.kt-তে আপনার Firebase তথ্য বসান (SETUP-BN.md)।")
        }
        if (idToken == null) {
            OutlinedTextField(email, { email = it }, label = { Text("অ্যাডমিন ইমেইল") },
                modifier = Modifier.fillMaxWidth())
            OutlinedTextField(password, { password = it }, label = { Text("পাসওয়ার্ড") },
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth())
            Button(onClick = {
                scope.launch {
                    status = "লগইন হচ্ছে..."
                    val token = signIn(email.trim(), password)
                    if (token == null || email.trim() != ADMIN_EMAIL) {
                        status = "লগইন ব্যর্থ — ইমেইল/পাসওয়ার্ড মেলেনি বা অ্যাডমিন নয়।"
                    } else {
                        idToken = token
                        val cfg = readConfig()
                        if (cfg != null) {
                            minVersionCode = cfg.optJSONObject("minVersionCode")
                                ?.optString("integerValue", "0") ?: "0"
                            latestVersion = cfg.optJSONObject("latestVersion")
                                ?.optString("stringValue", "") ?: ""
                            downloadUrl = cfg.optJSONObject("downloadUrl")
                                ?.optString("stringValue", "") ?: ""
                            message = cfg.optJSONObject("message")
                                ?.optString("stringValue", "") ?: ""
                            announcement = cfg.optJSONObject("announcement")
                                ?.optString("stringValue", "") ?: ""
                            forceUpdate = cfg.optJSONObject("forceUpdate")
                                ?.optBoolean("booleanValue", false) ?: false
                            maintenanceMode = cfg.optJSONObject("maintenanceMode")
                                ?.optBoolean("booleanValue", false) ?: false
                        }
                        status = "লগইন হয়েছে ✅"
                    }
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("লগইন করুন") }
        } else {
            OutlinedTextField(minVersionCode, { minVersionCode = it },
                label = { Text("সর্বনিম্ন সংস্করণ কোড (0 = বন্ধ)") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(latestVersion, { latestVersion = it },
                label = { Text("সর্বশেষ সংস্করণ") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(downloadUrl, { downloadUrl = it },
                label = { Text("ডাউনলোড লিংক") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(message, { message = it },
                label = { Text("বার্তা (আপডেট স্ক্রিনে)") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(announcement, { announcement = it },
                label = { Text("ঘোষণা ব্যানার (খালি = নেই)") }, modifier = Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("ফোর্স আপডেট", Modifier.weight(1f))
                Switch(forceUpdate, { forceUpdate = it })
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("রক্ষণাবেক্ষণ মোড", Modifier.weight(1f))
                Switch(maintenanceMode, { maintenanceMode = it })
            }
            Button(onClick = {
                scope.launch {
                    status = "সেভ হচ্ছে..."
                    val ok = writeConfig(
                        idToken!!, minVersionCode.toIntOrNull() ?: 0, latestVersion,
                        downloadUrl, message, announcement, forceUpdate, maintenanceMode
                    )
                    status = if (ok) "সেভ হয়েছে ✅" else "সেভ ব্যর্থ — আবার চেষ্টা করুন।"
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("সেভ করুন") }
        }
        if (status.isNotBlank()) Text(status)
    }
}

private suspend fun http(
    url: String, method: String, body: String?, bearer: String?
): Pair<Int, String> = withContext(Dispatchers.IO) {
    try {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10000
            readTimeout = 10000
            if (bearer != null) setRequestProperty("Authorization", "Bearer $bearer")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
        }
        try {
            if (body != null) conn.outputStream.use { it.write(body.toByteArray()) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            code to (stream?.bufferedReader()?.use { it.readText() } ?: "")
        } finally {
            conn.disconnect()
        }
    } catch (e: Exception) {
        -1 to (e.message ?: "")
    }
}

private suspend fun signIn(email: String, password: String): String? {
    val body = JSONObject()
        .put("email", email).put("password", password).put("returnSecureToken", true)
    val (code, text) = http(
        "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=$FIREBASE_API_KEY",
        "POST", body.toString(), null
    )
    if (code != 200) return null
    return try { JSONObject(text).optString("idToken").ifBlank { null } } catch (_: Exception) { null }
}

private suspend fun readConfig(): JSONObject? {
    val (code, text) = http(
        "https://firestore.googleapis.com/v1/projects/$FIREBASE_PROJECT_ID" +
            "/databases/(default)/documents/config/app?key=$FIREBASE_API_KEY",
        "GET", null, null
    )
    if (code != 200) return null
    return try { JSONObject(text).optJSONObject("fields") } catch (_: Exception) { null }
}

private suspend fun writeConfig(
    idToken: String, minVersionCode: Int, latestVersion: String, downloadUrl: String,
    message: String, announcement: String, forceUpdate: Boolean, maintenanceMode: Boolean
): Boolean {
    fun s(v: String) = JSONObject().put("stringValue", v)
    fun b(v: Boolean) = JSONObject().put("booleanValue", v)
    val fields = JSONObject()
        .put("minVersionCode", JSONObject().put("integerValue", minVersionCode.toString()))
        .put("latestVersion", s(latestVersion))
        .put("downloadUrl", s(downloadUrl))
        .put("message", s(message))
        .put("announcement", s(announcement))
        .put("forceUpdate", b(forceUpdate))
        .put("maintenanceMode", b(maintenanceMode))
    val mask = listOf(
        "minVersionCode", "latestVersion", "downloadUrl", "message",
        "announcement", "forceUpdate", "maintenanceMode"
    ).joinToString("&") { "updateMask.fieldPaths=$it" }
    val (code, _) = http(
        "https://firestore.googleapis.com/v1/projects/$FIREBASE_PROJECT_ID" +
            "/databases/(default)/documents/config/app?$mask",
        "PATCH", JSONObject().put("fields", fields).toString(), idToken
    )
    return code in 200..299
}
