package ai.antigem.fastai.data.repository

import android.util.Base64
import ai.antigem.fastai.data.local.SecureStorage
import ai.antigem.fastai.data.model.ApiConfig
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.gson.Gson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * v2.2.1: account-saved API keys (user requirement 2026-12-12).
 *
 * On key save/delete the config is synced to
 * `users/{uid}/keyVault/{providerId}`; on login/app start missing or older
 * local keys are restored from there, so logout, uninstall+reinstall, or a
 * new phone + same Gmail login brings the keys back automatically.
 *
 * Privacy:
 * - The payload (apiKey + customBaseUrl + model/endpoint) is AES-256-GCM
 *   encrypted client-side with a key derived from the account uid before
 *   upload; Firestore/console only ever see ciphertext, never a plain key.
 *   (Honest limit: the derivation is deterministic per uid so a reinstall
 *   can decrypt — this stops casual console/admin viewing, it is not a
 *   substitute for a user-password vault.)
 * - Firestore rules: keyVault is owner-only (admin role cannot read it);
 *   the admin panel still sees only keyStatus metadata (provider + last 4).
 * - Local EncryptedSharedPreferences remains the runtime source.
 * - Conflict rule: newest updatedAtMillis wins. Failures surface a Bengali
 *   status in the API Hub (no silent failure); local save always succeeds
 *   first, sync retries on next save/login.
 */
object KeyVaultSync {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gson = Gson()

    /** Bengali user-facing sync status for the API Hub; null = nothing to show. */
    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status

    @Volatile
    private var suppress = false

    private data class Payload(
        val apiKey: String = "",
        val customBaseUrl: String = "",
        val modelName: String = "",
        val endpoint: String = ""
    )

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

    private fun vaultKey(uid: String): SecretKeySpec {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("fast-ai-key-vault-v1:$uid".toByteArray(Charsets.UTF_8))
        return SecretKeySpec(digest, "AES")
    }

    private fun encrypt(uid: String, plain: String): String {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, vaultKey(uid), GCMParameterSpec(128, iv))
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(ct, Base64.NO_WRAP)
    }

    private fun decrypt(uid: String, stored: String): String? = try {
        val parts = stored.split(":", limit = 2)
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val ct = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, vaultKey(uid), GCMParameterSpec(128, iv))
        String(cipher.doFinal(ct), Charsets.UTF_8)
    } catch (_: Exception) {
        null
    }

    /** Call after a config is saved locally. */
    fun onConfigSaved(config: ApiConfig) {
        if (suppress) return
        val uid = currentUid() ?: return
        val db = firestore() ?: return
        val pid = providerId(config.providerName)
        val now = System.currentTimeMillis()
        scope.launch {
            try {
                val payload = Payload(
                    apiKey = config.apiKey,
                    customBaseUrl = config.customBaseUrl,
                    modelName = config.modelName,
                    endpoint = config.endpoint
                )
                db.collection("users").document(uid)
                    .collection("keyVault").document(pid)
                    .set(
                        mapOf(
                            "provider" to config.providerName,
                            "payload" to encrypt(uid, gson.toJson(payload)),
                            "deleted" to false,
                            "updatedAtMillis" to now
                        ),
                        SetOptions.merge()
                    ).await()
                _status.value = "☁ Key তোমার অ্যাকাউন্টে সেভ হয়েছে — আবার লগইন করলেই ফিরে আসবে।"
            } catch (_: Exception) {
                _status.value =
                    "⚠ Key ফোনে সেভ হয়েছে, কিন্তু অ্যাকাউন্টে sync হয়নি (ইন্টারনেট/rules চেক করো)। পরের সেভে আবার চেষ্টা হবে।"
            }
        }
    }

    /** Call after a config is deleted locally. */
    fun onConfigDeleted(providerName: String) {
        if (suppress) return
        val uid = currentUid() ?: return
        val db = firestore() ?: return
        scope.launch {
            try {
                db.collection("users").document(uid)
                    .collection("keyVault").document(providerId(providerName))
                    .set(
                        mapOf(
                            "provider" to providerName,
                            "payload" to "",
                            "deleted" to true,
                            "updatedAtMillis" to System.currentTimeMillis()
                        ),
                        SetOptions.merge()
                    ).await()
            } catch (_: Exception) {
                _status.value =
                    "⚠ Key ফোন থেকে মুছেছে, কিন্তু অ্যাকাউন্ট থেকে মোছা sync হয়নি (ইন্টারনেট/rules চেক করো)।"
            }
        }
    }

    /**
     * Login/app-start restore: pull the account vault and apply anything
     * missing locally or newer than the local copy (newest wins). Also
     * pushes up local keys that the account does not have yet (first sync
     * for existing users). Returns how many keys were restored.
     */
    fun restoreOnLogin(storage: SecureStorage) {
        val uid = currentUid() ?: return
        val db = firestore() ?: return
        scope.launch {
            try {
                val snap = db.collection("users").document(uid)
                    .collection("keyVault").get().await()
                var restored = 0
                suppress = true
                try {
                    for (doc in snap.documents) {
                        val provider = doc.getString("provider") ?: continue
                        val remoteAt = doc.getLong("updatedAtMillis") ?: 0L
                        val local = storage.getProviderConfig(provider)
                        val localAt = storage.getKeyUpdatedAt(provider)
                        if (doc.getBoolean("deleted") == true) {
                            if (local != null && local.apiKey.isNotBlank() && remoteAt > localAt) {
                                storage.applyRestoredConfig(
                                    local.copy(apiKey = "", customBaseUrl = ""), remoteAt
                                )
                            }
                            continue
                        }
                        val plain = doc.getString("payload")?.let { decrypt(uid, it) } ?: continue
                        val payload = try {
                            gson.fromJson(plain, Payload::class.java)
                        } catch (_: Exception) {
                            null
                        } ?: continue
                        val missingLocally = local == null || local.apiKey.isBlank()
                        if (missingLocally || remoteAt > localAt) {
                            val base = local ?: SecureStorage.providerTemplates()
                                .firstOrNull { it.providerName.equals(provider, ignoreCase = true) }
                                ?: ApiConfig(
                                    id = providerId(provider) + "_default",
                                    providerName = provider,
                                    modelName = payload.modelName,
                                    endpoint = payload.endpoint,
                                    apiKey = ""
                                )
                            storage.applyRestoredConfig(
                                base.copy(
                                    apiKey = payload.apiKey,
                                    customBaseUrl = payload.customBaseUrl,
                                    modelName = payload.modelName.ifBlank { base.modelName },
                                    endpoint = payload.endpoint.ifBlank { base.endpoint }
                                ),
                                remoteAt
                            )
                            restored++
                        }
                    }
                } finally {
                    suppress = false
                }
                // First-sync upload: local keys the account has never seen.
                val remoteProviders = snap.documents
                    .mapNotNull { it.getString("provider")?.lowercase() }.toSet()
                storage.getApiConfigs()
                    .filter { it.apiKey.isNotBlank() && it.providerName.lowercase() !in remoteProviders }
                    .forEach { onConfigSaved(it) }
                if (restored > 0) {
                    _status.value = "☁ অ্যাকাউন্ট থেকে ${restored}টা key ফিরে এসেছে।"
                }
            } catch (_: Exception) {
                _status.value =
                    "⚠ অ্যাকাউন্ট থেকে key আনা যায়নি (ইন্টারনেট/rules চেক করো)। ফোনে সেভ থাকা key ঠিক আছে।"
            }
        }
    }
}
