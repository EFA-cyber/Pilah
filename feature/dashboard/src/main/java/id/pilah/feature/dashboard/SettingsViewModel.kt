package id.pilah.feature.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.pilah.core.datastore.ApiKeyRepository
import id.pilah.core.datastore.UserPreferencesRepository
import id.pilah.core.model.FileAction
import id.pilah.core.model.PrivacyMode
import id.pilah.core.network.ClaudeClient
import id.pilah.core.network.ClaudeModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val userPreferencesRepository: UserPreferencesRepository,
    private val apiKeyRepository: ApiKeyRepository,
    private val claudeClient: ClaudeClient,
    dashboardRepository: DashboardRepository,
) : ViewModel() {

    val privacyMode: StateFlow<PrivacyMode> = userPreferencesRepository.observePrivacyMode()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PrivacyMode.ON_DEVICE)

    val hasApiKey: StateFlow<Boolean> = apiKeyRepository.observeHasApiKey()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val actionLog: StateFlow<List<FileAction>> = dashboardRepository.observeActionLog()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _testResult = MutableStateFlow<TestConnectionResult?>(null)
    val testResult: StateFlow<TestConnectionResult?> = _testResult.asStateFlow()

    fun setPrivacyMode(mode: PrivacyMode) {
        viewModelScope.launch { userPreferencesRepository.setPrivacyMode(mode) }
    }

    fun setApiKey(apiKey: String) {
        viewModelScope.launch { apiKeyRepository.setApiKey(apiKey) }
    }

    fun clearApiKey() {
        viewModelScope.launch { apiKeyRepository.clearApiKey() }
    }

    fun testConnection() {
        viewModelScope.launch {
            _testResult.value = TestConnectionResult.Loading
            val apiKey = apiKeyRepository.getApiKey()
            if (apiKey == null) {
                _testResult.value = TestConnectionResult.Failed("Kunci API belum diatur")
                return@launch
            }
            _testResult.value = try {
                val response = claudeClient.sendPrompt(apiKey, ClaudeModel.HAIKU, "Reply with exactly: OK")
                if (response.isNotBlank()) TestConnectionResult.Success
                else TestConnectionResult.Failed("Respons kosong dari API")
            } catch (e: Exception) {
                TestConnectionResult.Failed(e.message ?: "Error tidak diketahui")
            }
        }
    }

    fun clearTestResult() { _testResult.value = null }

    sealed interface TestConnectionResult {
        data object Loading : TestConnectionResult
        data object Success : TestConnectionResult
        data class Failed(val message: String) : TestConnectionResult
    }
}
