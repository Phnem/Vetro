package com.example.myapplication.data.ai.byok

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.example.myapplication.data.ai.AiCredentialsStore
import com.example.myapplication.data.ai.AiProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Что надо сделать с облачной синхронизацией после изменения хранилища.
 * Синхронизируются только ключи 7 встроенных провайдеров (как и раньше, шифрованно, E2EE).
 * Подключения новых провайдеров и «своих адресов» остаются только на этом устройстве.
 */
sealed interface BridgeEffect {
    data object None : BridgeEffect
    data class Push(val provider: AiProvider) : BridgeEffect
    data class Delete(val provider: AiProvider) : BridgeEffect
}

/**
 * Хранилище подключений Universal BYOK: несколько профилей на провайдера.
 *
 * Секреты и несекретные профили лежат в [EncryptedSharedPreferences] (AES-256-GCM для значений,
 * AES-256-SIV для имён, ключ шифрования в Android Keystore, неэкспортируемый; свой nonce у каждой записи
 * создаёт Tink). Файл исключён из резервных копий (`backup_rules.xml`, `data_extraction_rules.xml`).
 * Ключ никуда не логируется и в [ConnectionProfile] не попадает.
 *
 * Мост к [AiCredentialsStore]: пока потребители ИИ (дубляж, Visual Search, статистика) и облачная
 * синхронизация читают старое хранилище, для 7 встроенных провайдеров последний созданный профиль
 * дублируется туда как «основной» ключ. [reconcileLegacy] подтягивает ключи, пришедшие с другого
 * устройства, и убирает профили, удалённые там.
 */
class ByokVault(
    context: Context,
    private val legacy: AiCredentialsStore,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val prefs = EncryptedSharedPreferences.create(
        context,
        PREF_FILE,
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()

    private val _profiles = MutableStateFlow(load())

    /** Все подключения, новые последними. */
    val profiles: StateFlow<List<ConnectionProfile>> = _profiles.asStateFlow()

    /** Ключ подключения; пустая строка у локального сервера без ключа; null — профиля нет. */
    fun secret(profileId: String): String? = prefs.getString(secretKey(profileId), null)

    suspend fun save(profile: ConnectionProfile, apiKey: String): BridgeEffect = withContext(Dispatchers.IO) {
        mutex.withLock {
            prefs.edit()
                .putString(profileKey(profile.id), json.encodeToString(ConnectionProfile.serializer(), profile))
                .putString(secretKey(profile.id), apiKey)
                .apply()
            refresh()
            mirrorToLegacy(profile.providerId)
        }
    }

    suspend fun delete(profileId: String): BridgeEffect = withContext(Dispatchers.IO) {
        mutex.withLock {
            val profile = _profiles.value.firstOrNull { it.id == profileId } ?: return@withLock BridgeEffect.None
            prefs.edit().remove(profileKey(profileId)).remove(secretKey(profileId)).apply()
            refresh()
            mirrorToLegacy(profile.providerId)
        }
    }

    suspend fun selectModel(profileId: String, modelId: String, vision: Boolean) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val profile = _profiles.value.firstOrNull { it.id == profileId } ?: return@withLock
            val updated = profile.copy(selectedModel = modelId, selectedModelVision = vision)
            prefs.edit()
                .putString(profileKey(profileId), json.encodeToString(ConnectionProfile.serializer(), updated))
                .apply()
            refresh()
        }
    }

    /**
     * Сводит старое хранилище и профили: ключ, которого нет среди профилей (подтянут синхронизацией
     * или подключён до Universal BYOK), становится профилем; профили провайдера, чей ключ удалён
     * в старом хранилище (например, на другом устройстве), удаляются.
     */
    suspend fun reconcileLegacy() = withContext(Dispatchers.IO) {
        mutex.withLock {
            var changed = false
            for (provider in AiProvider.entries) {
                val legacyKey = legacy.getApiKey(provider)
                val mine = _profiles.value.filter { it.providerId == provider.id }
                if (legacyKey == null) {
                    if (mine.isNotEmpty()) {
                        prefs.edit().apply {
                            mine.forEach { remove(profileKey(it.id)).remove(secretKey(it.id)) }
                        }.apply()
                        changed = true
                    }
                } else if (mine.none { secret(it.id) == legacyKey }) {
                    val id = newId()
                    val profile = ConnectionProfile(
                        id = id,
                        providerId = provider.id,
                        label = provider.displayName,
                        baseUrl = provider.baseUrl,
                        state = ProfileState.VERIFIED,
                        createdAt = clock(),
                        selectedModel = provider.defaultModel,
                        selectedModelVision = provider.supportsVision,
                    )
                    prefs.edit()
                        .putString(profileKey(id), json.encodeToString(ConnectionProfile.serializer(), profile))
                        .putString(secretKey(id), legacyKey)
                        .apply()
                    changed = true
                }
                if (changed) refresh()
            }
        }
    }

    /** Основной ключ встроенного провайдера в старом хранилище = ключ последнего созданного профиля. */
    private suspend fun mirrorToLegacy(providerId: String): BridgeEffect {
        val provider = AiProvider.fromId(providerId) ?: return BridgeEffect.None
        val primary = _profiles.value
            .filter { it.providerId == providerId }
            .maxByOrNull { it.createdAt }
        val key = primary?.let { secret(it.id) }?.takeIf { it.isNotBlank() }
        return if (key != null) {
            legacy.saveApiKey(provider, key)
            BridgeEffect.Push(provider)
        } else {
            legacy.clearApiKey(provider)
            BridgeEffect.Delete(provider)
        }
    }

    private fun refresh() {
        _profiles.value = load()
    }

    private fun load(): List<ConnectionProfile> =
        prefs.all.entries
            .filter { it.key.startsWith(PROFILE_PREFIX) }
            .mapNotNull { (_, value) ->
                runCatching { json.decodeFromString(ConnectionProfile.serializer(), value as String) }.getOrNull()
            }
            .sortedBy { it.createdAt }

    private fun profileKey(id: String) = "$PROFILE_PREFIX$id"
    private fun secretKey(id: String) = "$SECRET_PREFIX$id"

    companion object {
        private const val PREF_FILE = "secure_byok_vault"
        private const val PROFILE_PREFIX = "profile_"
        private const val SECRET_PREFIX = "secret_"

        fun newId(): String = java.util.UUID.randomUUID().toString()
    }
}
