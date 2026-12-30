package com.samhith.aurio.data.auth

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.samhith.aurio.data.net.AurioApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

data class UserAccount(
    val email: String,
    val displayName: String = "",
    val photoUrl: String = "",
    val isGoogleUser: Boolean = false,
    /** The account's id on the Aurio server. Blank until the server has confirmed the sign-in. */
    val userId: String = "",
    val username: String = "",
    val bio: String = DEFAULT_BIO,
    val phone: String = "",
    val memberSince: String = ""
) {
    companion object {
        const val DEFAULT_BIO = "Good Music • Better Moods • Always 🎧"
    }
}

/**
 * Accounts. The Aurio server checks passwords and email codes; the phone keeps only the profile and
 * a session token.
 */
class AuthRepository(private val context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("aurio_auth_prefs", Context.MODE_PRIVATE)

    private val googleAuthManager = GoogleAuthManager(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    companion object {
        private const val TAG = "AuthRepository"
        private const val KEY_TOKEN = "session_token"

        @Volatile
        private var INSTANCE: AuthRepository? = null

        fun getInstance(context: Context): AuthRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AuthRepository(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    /** Asks the server to email a 6-digit code. The code itself never reaches this phone except by email. */
    suspend fun requestCode(email: String, forReset: Boolean = false): Result<Unit> =
        AurioApi.post("/auth/code", JSONObject().apply {
            put("email", email.trim().lowercase())
            put("purpose", if (forReset) "reset" else "signup")
        }).map { }

    suspend fun register(email: String, code: String, password: String): Result<UserAccount> =
        signIn("/auth/register", JSONObject().apply {
            put("email", email.trim().lowercase())
            put("code", code.trim())
            put("password", password)
        })

    suspend fun resetPassword(email: String, code: String, newPassword: String): Result<UserAccount> =
        signIn("/auth/reset", JSONObject().apply {
            put("email", email.trim().lowercase())
            put("code", code.trim())
            put("password", newPassword)
        })

    suspend fun login(email: String, password: String): Result<UserAccount> =
        signIn("/auth/login", JSONObject().apply {
            put("email", email.trim().lowercase())
            put("password", password)
        })

    private suspend fun signIn(path: String, body: JSONObject): Result<UserAccount> =
        AurioApi.post(path, body).mapCatching { answer ->
            val profile = answer.getJSONObject("user")
            val email = profile.getString("email")
            val known = getSavedUserByEmail(email)
            val user = UserAccount(
                email = email,
                displayName = profile.optString("display_name").ifBlank { email.substringBefore("@") },
                photoUrl = known?.photoUrl?.ifBlank { null } ?: profile.optString("photo_url"),
                isGoogleUser = profile.optBoolean("is_google"),
                userId = profile.getString("id"),
                username = profile.optString("username"),
                bio = profile.optString("bio").ifBlank { UserAccount.DEFAULT_BIO },
                phone = profile.optString("phone"),
                memberSince = monthOf(profile.optString("created_at"))
            )
            prefs.edit().putString(KEY_TOKEN, answer.getString("token")).apply()
            AurioApi.token = answer.getString("token")
            saveUser(user)
            setCurrentUser(user)
            user
        }

    private fun monthOf(iso: String): String = runCatching {
        java.time.OffsetDateTime.parse(iso)
            .format(java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy", java.util.Locale.ENGLISH))
    }.getOrDefault("")

    /**
     * Google sign-in. Google itself confirms who the person is, so if the Aurio server cannot be reached
     * they can still use the app; only Listen Together needs the server.
     * @param activityContext MUST be an Activity context (not applicationContext).
     */
    suspend fun loginWithGoogle(activityContext: Context): Result<UserAccount> {
        val google = googleAuthManager.signInWithGoogle(activityContext).getOrElse { return Result.failure(it) }
        signIn("/auth/google", JSONObject().put("id_token", google.idToken)).onSuccess { return Result.success(it) }
            .onFailure { Log.w(TAG, "Server sign-in after Google failed: ${it.message}") }

        val known = getSavedUserByEmail(google.email)
        val name = google.email.substringBefore("@")
        val user = (known ?: UserAccount(email = google.email.lowercase(), username = "@$name")).copy(
            displayName = known?.displayName?.takeIf { it.isNotBlank() && it != "Aurio User" }
                ?: google.displayName ?: name,
            photoUrl = known?.photoUrl?.ifBlank { null } ?: google.profilePictureUri.orEmpty(),
            isGoogleUser = true
        )
        saveUser(user)
        setCurrentUser(user)
        return Result.success(user)
    }

    private val _currentUserFlow = kotlinx.coroutines.flow.MutableStateFlow<UserAccount?>(null)
    val currentUserFlow: kotlinx.coroutines.flow.StateFlow<UserAccount?> = _currentUserFlow.asStateFlow()

    init {
        AurioApi.token = prefs.getString(KEY_TOKEN, "").orEmpty()
        _currentUserFlow.value = getCurrentUser()
    }

    fun getSavedUserByEmail(email: String): UserAccount? {
        val cleanEmail = email.trim().lowercase()
        if (!prefs.contains("user_name_$cleanEmail") && !prefs.contains("user_photo_$cleanEmail")) {
            return null
        }
        val displayName = prefs.getString("user_name_$cleanEmail", "Aurio User") ?: "Aurio User"
        val isGoogle = prefs.getBoolean("user_is_google_$cleanEmail", false)
        val photoUrl = prefs.getString("user_photo_$cleanEmail", "") ?: ""
        val username = prefs.getString("user_handle_$cleanEmail", "@${cleanEmail.substringBefore("@")}") ?: "@${cleanEmail.substringBefore("@")}"
        val bio = prefs.getString("user_bio_$cleanEmail", UserAccount.DEFAULT_BIO) ?: UserAccount.DEFAULT_BIO
        val phone = prefs.getString("user_phone_$cleanEmail", "") ?: ""
        val memberSince = prefs.getString("user_member_since_$cleanEmail", "") ?: ""
        val userId = prefs.getString("user_supabase_id_$cleanEmail", "") ?: ""
        return UserAccount(
            email = cleanEmail,
            displayName = displayName,
            photoUrl = photoUrl,
            isGoogleUser = isGoogle,
            userId = userId,
            username = username,
            bio = bio,
            phone = phone,
            memberSince = memberSince
        )
    }

    fun getCurrentUser(): UserAccount? {
        val currentEmail = prefs.getString("current_logged_in_email", null) ?: return null
        return getSavedUserByEmail(currentEmail)
    }

    private fun persistAvatarImage(photoUriOrPath: String, email: String): String {
        if (!photoUriOrPath.startsWith("content://")) {
            return photoUriOrPath
        }
        return try {
            val uri = android.net.Uri.parse(photoUriOrPath)
            val cleanEmail = email.trim().lowercase()
            val avatarsDir = java.io.File(context.filesDir, "avatars").apply { if (!exists()) mkdirs() }
            val avatarFile = java.io.File(avatarsDir, "avatar_${cleanEmail.hashCode()}.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                avatarFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            android.net.Uri.fromFile(avatarFile).toString()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to persist avatar image", e)
            photoUriOrPath
        }
    }

    fun updateUserProfile(
        displayName: String,
        username: String,
        bio: String,
        phone: String = "",
        photoUrl: String? = null
    ): UserAccount {
        val current = getCurrentUser() ?: return UserAccount(
            email = "",
            displayName = displayName,
            username = username,
            bio = bio,
            phone = phone
        )
        val permanentPhoto = photoUrl?.let { persistAvatarImage(it, current.email) } ?: current.photoUrl
        val cleanHandle = if (username.isNotBlank() && !username.startsWith("@")) "@$username" else username
        val updated = current.copy(
            displayName = displayName.trim().ifBlank { current.displayName },
            username = cleanHandle.trim().ifBlank { current.username },
            bio = bio.trim().ifBlank { current.bio },
            phone = phone.trim(),
            photoUrl = permanentPhoto
        )
        saveUser(updated)
        setCurrentUser(updated)
        if (AurioApi.token.isNotBlank()) {
            scope.launch {
                AurioApi.patch("/me", JSONObject().apply {
                    put("display_name", updated.displayName.take(60))
                    put("username", updated.username.take(40))
                    put("bio", updated.bio.take(200))
                    put("phone", updated.phone.take(30))
                }).onFailure { Log.w(TAG, "Profile not saved online: ${it.message}") }
            }
        }
        return updated
    }

    fun updateUserAvatar(photoUriOrPath: String): UserAccount {
        val current = getCurrentUser() ?: return UserAccount(email = "", photoUrl = photoUriOrPath)
        val permanentPhoto = persistAvatarImage(photoUriOrPath, current.email)
        val updated = current.copy(photoUrl = permanentPhoto)
        saveUser(updated)
        setCurrentUser(updated)
        return updated
    }

    fun logout() {
        val oldToken = AurioApi.token
        prefs.edit().remove("current_logged_in_email").remove(KEY_TOKEN).apply()
        if (oldToken.isNotBlank()) scope.launch {
            AurioApi.logout(oldToken)
        }
        AurioApi.token = ""
        _currentUserFlow.value = null
    }

    private fun setCurrentUser(user: UserAccount) {
        prefs.edit()
            .putString("current_logged_in_email", user.email)
            .apply()
        _currentUserFlow.value = user
    }

    private fun saveUser(user: UserAccount) {
        prefs.edit()
            .remove("user_pwd_${user.email}") // older versions kept a password hash here
            .putString("user_name_${user.email}", user.displayName)
            .putString("user_photo_${user.email}", user.photoUrl)
            .putBoolean("user_is_google_${user.email}", user.isGoogleUser)
            .putString("user_supabase_id_${user.email}", user.userId)
            .putString("user_handle_${user.email}", user.username.ifBlank { "@${user.email.substringBefore("@")}" })
            .putString("user_bio_${user.email}", user.bio)
            .putString("user_phone_${user.email}", user.phone)
            .putString("user_member_since_${user.email}", user.memberSince)
            .apply()
        _currentUserFlow.value = user
    }
}
