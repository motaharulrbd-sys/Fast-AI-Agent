package ai.antigem.fastai.data.repository

import ai.antigem.fastai.data.local.SecureStorage
import ai.antigem.fastai.data.model.UserProfile
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

class AuthRepository {

    companion object {
        @Volatile
        private var instance: AuthRepository? = null

        /** The single shared AuthRepository for the whole app. */
        fun getInstance(): AuthRepository {
            return instance ?: synchronized(this) {
                instance ?: AuthRepository().also { instance = it }
            }
        }
    }

    private val auth: FirebaseAuth?
        get() = try {
            FirebaseAuth.getInstance()
        } catch (_: Exception) {
            null
        }

    private val firestore: FirebaseFirestore?
        get() = try {
            FirebaseFirestore.getInstance()
        } catch (_: Exception) {
            null
        }

    @Volatile
    private var guestUserProfile: UserProfile? = null

    fun isFirebaseConfigured(): Boolean {
        return try {
            auth != null
        } catch (_: Exception) {
            false
        }
    }

    fun isUserSignedIn(): Boolean {
        return auth?.currentUser != null || guestUserProfile != null
    }

    fun getCurrentUserEmail(): String? {
        return auth?.currentUser?.email ?: guestUserProfile?.email
    }

    fun getCurrentUserId(): String? {
        return auth?.currentUser?.uid ?: guestUserProfile?.uid
    }

    fun getCurrentUserDisplayName(): String? {
        return auth?.currentUser?.displayName ?: guestUserProfile?.displayName
    }

    fun isGuestSession(): Boolean {
        return auth?.currentUser == null && guestUserProfile != null
    }

    fun isEmailVerified(): Boolean {
        return auth?.currentUser?.isEmailVerified ?: false
    }

    suspend fun reloadUser(): Boolean {
        val user = auth?.currentUser ?: return false
        return try {
            user.reload().await()
            user.isEmailVerified
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Reads the `banned` flag the web admin panel writes on users/{uid}.
     * Fails safe: any problem (Firestore unavailable, doc/field missing,
     * network error) returns false so a read failure never locks a user out.
     */
    suspend fun isUserBanned(uid: String): Boolean {
        if (uid.isBlank() || uid.startsWith("guest_")) return false
        val db = firestore ?: return false
        return try {
            val snapshot = db.collection("users").document(uid).get().await()
            snapshot.getBoolean("banned") == true
        } catch (_: Exception) {
            false
        }
    }

    /** Signs the just-authenticated user straight back out if they are banned. */
    private suspend fun enforceBan(uid: String): AccountSuspendedException? {
        return if (isUserBanned(uid)) {
            signOut()
            AccountSuspendedException()
        } else {
            null
        }
    }

    suspend fun signInWithEmail(email: String, password: String): Result<UserProfile> {
        val cleanEmail = email.trim()
        val authInstance = auth
            ?: return Result.failure(
                FirebaseNotConfiguredException(
                    "Firebase is not configured yet. Download 'google-services.json' from your Firebase Console and place it into the 'app/' folder, then enable Email/Password Authentication in the Firebase Console. Alternatively, tap 'Explore in Guest Mode' below."
                )
            )

        return try {
            val result = authInstance.signInWithEmailAndPassword(cleanEmail, password).await()
            val user = result.user ?: throw Exception("Failed to retrieve user session")
            guestUserProfile = null
            SecureStorage.setAccountOverride(null)
            val profile = syncUserProfile(user.uid, user.email ?: cleanEmail, user.displayName ?: cleanEmail.substringBefore("@"))
            enforceBan(user.uid)?.let { return Result.failure(it) }
            Result.success(profile)
        } catch (e: FirebaseAuthInvalidUserException) {
            Result.failure(Exception("No account found with this email. Please sign up."))
        } catch (e: FirebaseAuthInvalidCredentialsException) {
            Result.failure(Exception("Invalid password or email address. Please try again."))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun signUpWithEmail(email: String, password: String, displayName: String = ""): Result<UserProfile> {
        val cleanEmail = email.trim()
        val authInstance = auth
            ?: return Result.failure(
                FirebaseNotConfiguredException(
                    "Firebase is not configured yet. Download 'google-services.json' from your Firebase Console and place it into the 'app/' folder, then enable Email/Password Authentication in the Firebase Console. Alternatively, tap 'Explore in Guest Mode' below."
                )
            )

        return try {
            val result = authInstance.createUserWithEmailAndPassword(cleanEmail, password).await()
            val user = result.user ?: throw Exception("Failed to create user session")

            val name = if (displayName.isNotBlank()) displayName.trim() else cleanEmail.substringBefore("@")
            try {
                user.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(name).build()).await()
            } catch (_: Exception) {}

            // Send verification email
            try {
                user.sendEmailVerification().await()
            } catch (_: Exception) {}

            guestUserProfile = null
            SecureStorage.setAccountOverride(null)
            val profile = syncUserProfile(user.uid, user.email ?: cleanEmail, name)
            enforceBan(user.uid)?.let { return Result.failure(it) }
            Result.success(profile)
        } catch (e: FirebaseAuthWeakPasswordException) {
            Result.failure(Exception("Password is too weak. Please use at least 6 characters."))
        } catch (e: FirebaseAuthUserCollisionException) {
            Result.failure(Exception("An account with this email already exists. Please sign in instead."))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendEmailVerification(): Result<Unit> {
        val user = auth?.currentUser ?: return Result.failure(Exception("No authenticated user found"))
        return try {
            user.sendEmailVerification().await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun signInWithGoogle(idToken: String): Result<UserProfile> {
        val authInstance = auth
            ?: return Result.failure(
                FirebaseNotConfiguredException("Firebase is not configured yet. Please configure your Firebase project.")
            )

        return try {
            val credential = GoogleAuthProvider.getCredential(idToken, null)
            val result = authInstance.signInWithCredential(credential).await()
            val user = result.user ?: throw Exception("Failed to authenticate with Google credential")
            guestUserProfile = null
            SecureStorage.setAccountOverride(null)
            val profile = syncUserProfile(user.uid, user.email ?: "", user.displayName ?: "Google User")
            enforceBan(user.uid)?.let { return Result.failure(it) }
            Result.success(profile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun signInAsGuest(): UserProfile {
        val guest = UserProfile(
            // Must be unique per guest session: the uid is also the
            // SecureStorage account scope and the Room userId. The old
            // `currentTimeMillis() % 100000` value repeats every 100 seconds,
            // so a later guest session could land on an earlier guest's
            // scope and see (and use) their saved API keys and history.
            uid = "guest_" + java.util.UUID.randomUUID().toString(),
            email = "guest@fastai.local",
            displayName = "Guest User",
            plan = "Guest Mode",
            responseStyle = "Balanced"
        )
        guestUserProfile = guest
        SecureStorage.setAccountOverride(guest.uid)
        return guest
    }

    /** Human-readable sign-in provider for the signed-in account. */
    fun getAuthProviderDescription(): String {
        if (isGuestSession()) return "Guest Mode"
        val user = auth?.currentUser ?: return "Not signed in"
        val providerIds = user.providerData.map { it.providerId }
        return when {
            providerIds.any { it.contains("google", ignoreCase = true) } -> "Google"
            providerIds.any { it.contains("password", ignoreCase = true) } -> "Email & Password"
            providerIds.isNotEmpty() -> providerIds.first()
            else -> "Email & Password"
        }
    }

    /**
     * Updates the display name on the Firebase Auth profile (the Firestore
     * copy is written by [updateUserProfile], mirroring the sign-up flow).
     * For guest sessions the local guest profile is updated instead.
     */
    suspend fun updateAuthDisplayName(newName: String): Result<Unit> {
        val name = newName.trim()
        if (name.isBlank()) return Result.failure(Exception("Name can't be empty"))
        if (isGuestSession()) {
            guestUserProfile = guestUserProfile?.copy(displayName = name)
            return Result.success(Unit)
        }
        val user = auth?.currentUser ?: return Result.failure(Exception("No authenticated user found"))
        return try {
            user.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(name).build()).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendPasswordReset(email: String): Result<Unit> {
        val cleanEmail = email.trim()
        val authInstance = auth
            ?: return Result.failure(
                FirebaseNotConfiguredException("Firebase is not configured yet. Download 'google-services.json' into 'app/'.")
            )
        return try {
            authInstance.sendPasswordResetEmail(cleanEmail).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun signOut() {
        try {
            auth?.signOut()
        } catch (_: Exception) {}
        guestUserProfile = null
        SecureStorage.setAccountOverride(null)
    }

    suspend fun syncUserProfile(uid: String, email: String, displayName: String): UserProfile {
        val db = firestore
        val baseProfile = UserProfile(
            uid = uid,
            email = email,
            displayName = if (displayName.isNotBlank()) displayName else email.substringBefore("@")
        )

        if (db == null) return baseProfile

        return try {
            val docRef = db.collection("users").document(uid)
            val snapshot = docRef.get().await()
            if (snapshot.exists()) {
                val storedName = snapshot.getString("displayName")
                val storedEmail = snapshot.getString("email")
                val plan = snapshot.getString("plan") ?: "Free Plan"
                val style = snapshot.getString("responseStyle") ?: "Balanced"
                val contextMemory = snapshot.getBoolean("contextMemoryEnabled") ?: true
                val notif = snapshot.getBoolean("notificationsEnabled") ?: true
                val twoFa = snapshot.getBoolean("twoFactorEnabled") ?: false
                baseProfile.copy(
                    displayName = if (!storedName.isNullOrBlank()) storedName else baseProfile.displayName,
                    email = if (!storedEmail.isNullOrBlank()) storedEmail else baseProfile.email,
                    plan = plan,
                    responseStyle = style,
                    contextMemoryEnabled = contextMemory,
                    notificationsEnabled = notif,
                    twoFactorEnabled = twoFa
                )
            } else {
                val data = mapOf(
                    "uid" to uid,
                    "email" to email,
                    "displayName" to baseProfile.displayName,
                    "plan" to "Free Plan",
                    "responseStyle" to "Balanced",
                    "contextMemoryEnabled" to true,
                    "notificationsEnabled" to true,
                    "twoFactorEnabled" to false,
                    "createdAt" to System.currentTimeMillis()
                )
                docRef.set(data).await()
                baseProfile
            }
        } catch (e: Exception) {
            baseProfile
        }
    }

    suspend fun updateUserProfile(profile: UserProfile): Result<Unit> {
        val db = firestore ?: return Result.success(Unit)
        if (profile.uid.isBlank() || profile.uid.startsWith("guest_")) return Result.success(Unit)

        return try {
            val docRef = db.collection("users").document(profile.uid)
            val data = mapOf(
                "displayName" to profile.displayName,
                "responseStyle" to profile.responseStyle,
                "contextMemoryEnabled" to profile.contextMemoryEnabled,
                "notificationsEnabled" to profile.notificationsEnabled,
                "twoFactorEnabled" to profile.twoFactorEnabled,
                "appLanguage" to profile.appLanguage,
                "appearance" to profile.appearance
            )
            docRef.set(data, com.google.firebase.firestore.SetOptions.merge()).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

class FirebaseNotConfiguredException(message: String) : Exception(message)

/** Sign-in is refused because the admin panel has banned this account. */
class AccountSuspendedException :
    Exception("Your account has been suspended. Please contact support if you believe this is a mistake.")
