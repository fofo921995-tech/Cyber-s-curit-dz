package com.example.data

import android.content.Context
import android.util.Base64
import android.util.Patterns
import com.example.model.UserAccount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class UserRepository(
    context: Context,
    private val userDao: UserDao,
    private val ownerConfigDao: OwnerConfigDao
) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val activeUserIdFlow = MutableStateFlow(
        prefs.getLong(KEY_ACTIVE_USER_ID, -1L).takeIf { it > 0L }
    )

    val allUsers: Flow<List<UserAccount>> = userDao.observeAll().map { entities ->
        entities.map { it.toDomain() }
    }

    val activeUser: Flow<UserAccount?> = combine(activeUserIdFlow, allUsers) { activeId, users ->
        if (activeId == null) null else users.firstOrNull { it.id == activeId }
    }

    val ownerConfig: Flow<OwnerConfigEntity?> = ownerConfigDao.observeConfig()

    suspend fun registerUser(
        fullName: String,
        email: String,
        phone: String,
        organization: String,
        city: String,
        websiteUrl: String
    ): Result<UserAccount> {
        val cleanName = fullName.trim()
        val cleanEmail = email.trim().lowercase()
        val cleanPhone = phone.trim()
        val cleanOrg = organization.trim()
        val cleanCity = city.trim()
        val cleanSite = websiteUrl.trim()

        validateUserFields(
            fullName = cleanName,
            email = cleanEmail,
            phone = cleanPhone,
            city = cleanCity
        )?.let { errorMessage ->
            return Result.failure(IllegalArgumentException(errorMessage))
        }

        val existing = userDao.findByEmail(cleanEmail)
        if (existing != null) {
            return Result.failure(
                IllegalStateException("Un utilisateur existe déjà avec cet e-mail. Connectez-vous avec votre adresse e-mail.")
            )
        }

        val now = System.currentTimeMillis()
        val entity = UserEntity(
            fullName = cleanName,
            email = cleanEmail,
            phone = cleanPhone,
            organization = cleanOrg,
            city = cleanCity,
            websiteUrl = cleanSite,
            registeredAtMs = now
        )
        val newId = userDao.insert(entity)
        setActiveUserId(newId)
        return Result.success(entity.copy(id = newId).toDomain())
    }

    suspend fun loginByEmail(email: String): Result<UserAccount> {
        val cleanEmail = email.trim().lowercase()
        if (!Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
            return Result.failure(IllegalArgumentException("Veuillez saisir une adresse e-mail valide."))
        }
        val existing = userDao.findByEmail(cleanEmail)
            ?: return Result.failure(IllegalStateException("Aucun compte enregistré trouvé avec cet e-mail sur cet appareil."))

        setActiveUserId(existing.id)
        return Result.success(existing.toDomain())
    }

    fun selectUser(userId: Long) {
        setActiveUserId(userId)
    }

    suspend fun updateUserProfile(
        id: Long,
        fullName: String,
        email: String,
        phone: String,
        organization: String,
        city: String,
        websiteUrl: String,
        registeredAtMs: Long
    ): Result<UserAccount> {
        val cleanName = fullName.trim()
        val cleanEmail = email.trim().lowercase()
        val cleanPhone = phone.trim()
        val cleanOrg = organization.trim()
        val cleanCity = city.trim()
        val cleanSite = websiteUrl.trim()

        validateUserFields(
            fullName = cleanName,
            email = cleanEmail,
            phone = cleanPhone,
            city = cleanCity
        )?.let { errorMessage ->
            return Result.failure(IllegalArgumentException(errorMessage))
        }

        val duplicate = userDao.findByEmail(cleanEmail)
        if (duplicate != null && duplicate.id != id) {
            return Result.failure(IllegalStateException("Cette adresse e-mail est déjà utilisée par un autre profil."))
        }

        val updated = UserEntity(
            id = id,
            fullName = cleanName,
            email = cleanEmail,
            phone = cleanPhone,
            organization = cleanOrg,
            city = cleanCity,
            websiteUrl = cleanSite,
            registeredAtMs = registeredAtMs
        )
        userDao.update(updated)
        return Result.success(updated.toDomain())
    }

    fun logoutUser() {
        setActiveUserId(null)
    }

    suspend fun deleteUser(userId: Long) {
        userDao.deleteById(userId)
        if (activeUserIdFlow.value == userId) {
            setActiveUserId(null)
        }
    }

    suspend fun setupOwnerCredentials(
        username: String,
        password: String,
        confirmPassword: String
    ): Result<String> {
        val cleanUser = username.trim()
        if (cleanUser.length < 3) {
            return Result.failure(IllegalArgumentException("Le nom d'utilisateur doit contenir au moins 3 caractères."))
        }
        if (password.length < 6) {
            return Result.failure(IllegalArgumentException("Le mot de passe propriétaire doit contenir au moins 6 caractères."))
        }
        if (password != confirmPassword) {
            return Result.failure(IllegalArgumentException("La confirmation du mot de passe ne correspond pas."))
        }

        val (saltB64, hashB64) = hashPassword(password)
        ownerConfigDao.upsert(
            OwnerConfigEntity(
                id = 1,
                username = cleanUser,
                passwordSaltBase64 = saltB64,
                passwordHashBase64 = hashB64,
                updatedAtMs = System.currentTimeMillis()
            )
        )
        return Result.success(cleanUser)
    }

    suspend fun verifyOwnerCredentials(
        username: String,
        password: String
    ): Result<String> {
        val config = ownerConfigDao.getConfig()
            ?: return Result.failure(IllegalStateException("Le compte propriétaire doit d'abord être configuré."))

        val cleanUser = username.trim()
        if (cleanUser.isEmpty() || password.isEmpty()) {
            return Result.failure(IllegalArgumentException("Saisissez votre nom d'utilisateur et votre mot de passe."))
        }

        val matches = withContext(Dispatchers.Default) {
            val expectedSalt = Base64.decode(config.passwordSaltBase64, Base64.NO_WRAP)
            val expectedHash = Base64.decode(config.passwordHashBase64, Base64.NO_WRAP)
            val candidateHash = deriveKey(password, expectedSalt)
            val passwordValid = MessageDigest.isEqual(candidateHash, expectedHash)
            val usernameValid = config.username.equals(cleanUser, ignoreCase = true)
            passwordValid && usernameValid
        }

        return if (matches) {
            Result.success(config.username)
        } else {
            Result.failure(IllegalArgumentException("Identifiant ou mot de passe propriétaire incorrect."))
        }
    }

    suspend fun updateOwnerPassword(
        currentPassword: String,
        newPassword: String,
        confirmNewPassword: String
    ): Result<Unit> {
        val config = ownerConfigDao.getConfig()
            ?: return Result.failure(IllegalStateException("Configuration propriétaire introuvable."))

        val currentValid = verifyOwnerCredentials(config.username, currentPassword).isSuccess
        if (!currentValid) {
            return Result.failure(IllegalArgumentException("Le mot de passe actuel est incorrect."))
        }
        if (newPassword.length < 6) {
            return Result.failure(IllegalArgumentException("Le nouveau mot de passe doit contenir au moins 6 caractères."))
        }
        if (newPassword != confirmNewPassword) {
            return Result.failure(IllegalArgumentException("Les nouveaux mots de passe ne correspondent pas."))
        }

        val (saltB64, hashB64) = hashPassword(newPassword)
        ownerConfigDao.upsert(
            config.copy(
                passwordSaltBase64 = saltB64,
                passwordHashBase64 = hashB64,
                updatedAtMs = System.currentTimeMillis()
            )
        )
        return Result.success(Unit)
    }

    private fun validateUserFields(
        fullName: String,
        email: String,
        phone: String,
        city: String
    ): String? {
        if (fullName.length < 2) {
            return "Veuillez saisir votre nom complet."
        }
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            return "Veuillez saisir une adresse e-mail valide."
        }
        val digitsCount = phone.count { it.isDigit() }
        if (digitsCount < 8) {
            return "Veuillez saisir un numéro de téléphone valide (au moins 8 chiffres)."
        }
        if (city.length < 2) {
            return "Veuillez saisir votre ville ou wilaya."
        }
        return null
    }

    private fun setActiveUserId(userId: Long?) {
        activeUserIdFlow.value = userId
        prefs.edit().apply {
            if (userId == null) remove(KEY_ACTIVE_USER_ID) else putLong(KEY_ACTIVE_USER_ID, userId)
        }.apply()
    }

    private suspend fun hashPassword(password: String): Pair<String, String> = withContext(Dispatchers.Default) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = deriveKey(password, salt)
        Base64.encodeToString(salt, Base64.NO_WRAP) to Base64.encodeToString(hash, Base64.NO_WRAP)
    }

    private fun deriveKey(password: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, PBKDF2_KEY_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec)
                .encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun UserEntity.toDomain(): UserAccount {
        return UserAccount(
            id = id,
            fullName = fullName,
            email = email,
            phone = phone,
            organization = organization,
            city = city,
            websiteUrl = websiteUrl,
            registeredAtMs = registeredAtMs
        )
    }

    companion object {
        private const val PREFS_NAME = "webguard_session_prefs"
        private const val KEY_ACTIVE_USER_ID = "active_user_id"
        private const val PBKDF2_ITERATIONS = 120_000
        private const val PBKDF2_KEY_BITS = 256
    }
}
