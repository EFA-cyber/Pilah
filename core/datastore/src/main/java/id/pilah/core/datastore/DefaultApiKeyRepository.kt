package id.pilah.core.datastore

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import dagger.hilt.android.qualifiers.ApplicationContext
import id.pilah.core.common.DispatcherProvider
import javax.inject.Inject
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

class DefaultApiKeyRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
) : ApiKeyRepository {

    private val prefs: SharedPreferences? by lazy {
        runCatching {
            val masterKeyAlias = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC)
            EncryptedSharedPreferences.create(
                PREFS_FILE_NAME,
                masterKeyAlias,
                context,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }.getOrNull()
    }

    override fun observeHasApiKey(): Flow<Boolean> {
        val p = prefs ?: return flowOf(false)
        return callbackFlow {
            trySend(!p.getString(KEY_API_KEY, null).isNullOrBlank())
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == KEY_API_KEY) trySend(!p.getString(KEY_API_KEY, null).isNullOrBlank())
            }
            p.registerOnSharedPreferenceChangeListener(listener)
            awaitClose { p.unregisterOnSharedPreferenceChangeListener(listener) }
        }.flowOn(dispatchers.io)
    }

    override suspend fun getApiKey(): String? = withContext(dispatchers.io) {
        val raw = prefs?.getString(KEY_API_KEY, null)
        val result = raw?.takeIf { it.isNotBlank() }
        Log.d(TAG, "getApiKey: prefsNull=${prefs == null} rawLen=${raw?.length} result=${if (result != null) "SET" else "NULL"}")
        result
    }

    override suspend fun setApiKey(apiKey: String) {
        if (apiKey.isBlank()) {
            Log.w(TAG, "setApiKey: ignoring blank key")
            return
        }
        withContext(dispatchers.io) {
            prefs?.edit()?.putString(KEY_API_KEY, apiKey)?.apply()
            Log.d(TAG, "setApiKey: saved key (${apiKey.length} chars)")
        }
    }

    override suspend fun clearApiKey() {
        withContext(dispatchers.io) { prefs?.edit()?.remove(KEY_API_KEY)?.apply() }
    }

    private companion object {
        const val TAG = "ApiKeyRepo"
        const val PREFS_FILE_NAME = "secure_api_key_prefs"
        const val KEY_API_KEY = "claude_api_key"
    }
}
