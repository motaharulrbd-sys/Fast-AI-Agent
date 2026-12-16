package ai.antigem.fastai.data.model

data class UserProfile(
    val uid: String = "",
    val email: String = "",
    val displayName: String = "",
    val photoUrl: String = "",
    val plan: String = "Free Plan",
    val responseStyle: String = "Balanced",
    val contextMemoryEnabled: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val twoFactorEnabled: Boolean = false,
    val appLanguage: String = "English",
    val appearance: String = "Dark"
)
