package ai.antigem.fastai.data.repository

import ai.antigem.fastai.data.model.ApiConfig
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * Syncs API-key *metadata only* to Firestore so the web admin panel can show
 * which providers a user has configured — see SECURITY.md S9.
 *
 * What is written (and nothing else), at `users/{uid}/keyStatus/{providerId}`:
 * provider name, hasKey flag, masked suffix (last 4 chars at most) and
 * timestamps. A full key NEVER leaves the device; there is deliberately no
 * code path here that can transmit one.
 *
 * Fire-and-forget: every failure (guest session, offline, rules not yet
 * deployed) is swallowed — key management must work fully offline.
 */
object KeyStatusSync {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun providerId(providerName: String): String =
        providerName.trim().lowercase().replace(Regex("[^a-z0-9_\\-]"), "_").ifBlank { "unknown" }

    private fun currentUid(): String? = try {
        FirebaseAuth.getInstance().currentUser?.uid
    } catch (_: Exception) {
        null
    }

    private fun firestore(): FirebaseFirestore? = try {
        FirebaseFirestore.getInstance()
    } catch (_: Exception) {
        null
    }

    /** Call after a config is saved locally. */
    fun onConfigSaved(config: ApiConfig) {
        val uid = currentUid() ?: return
        val db = firestore() ?: return
        val hasKey = config.apiKey.isNotBlank()
        val suffix = if (hasKey) config.apiKey.trim().takeLast(4) else ""
        val pid = providerId(config.providerName)
        scope.launch {
            try {
                val ref = db.collection("users").document(uid)
                    .collection("keyStatus").document(pid)
                val existing = ref.get().await()
                val data = mutableMapOf<String, Any>(
                    "provider" to config.providerName,
                    "hasKey" to hasKey,
                    "maskedSuffix" to suffix,
                    "keyUpdatedAt" to FieldValue.serverTimestamp()
                )
                val wasConfigured = existing.getBoolean("hasKey") ?: false
                if (!existing.exists() || !wasConfigured) {
                    data["keyAddedAt"] = FieldValue.serverTimestamp()
                }
                ref.set(data, SetOptions.merge()).await()
            } catch (_: Exception) {
                // Metadata sync is best-effort only.
            }
        }
    }

    /** Call after a config is deleted locally. */
    fun onConfigDeleted(providerName: String) {
        val uid = currentUid() ?: return
        val db = firestore() ?: return
        val pid = providerId(providerName)
        scope.launch {
            try {
                db.collection("users").document(uid)
                    .collection("keyStatus").document(pid)
                    .set(
                        mapOf(
                            "provider" to providerName,
                            "hasKey" to false,
                            "maskedSuffix" to "",
                            "keyUpdatedAt" to FieldValue.serverTimestamp()
                        ),
                        SetOptions.merge()
                    ).await()
            } catch (_: Exception) {
                // Metadata sync is best-effort only.
            }
        }
    }
}
