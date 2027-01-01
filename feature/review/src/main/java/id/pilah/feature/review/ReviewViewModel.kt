package id.pilah.feature.review

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.pilah.core.datastore.ApiKeyRepository
import id.pilah.core.datastore.UserPreferencesRepository
import id.pilah.core.model.Classification
import id.pilah.core.model.FileCategory
import id.pilah.core.model.PrivacyMode
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class ReviewViewModel @Inject constructor(
    private val reviewRepository: ReviewRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val apiKeyRepository: ApiKeyRepository,
) : ViewModel() {

    /** true = AI aktif dan API key sudah diset; false = perlu konfigurasi di Pengaturan */
    val isAiConfigured: StateFlow<Boolean> = combine(
        userPreferencesRepository.observePrivacyMode(),
        apiKeyRepository.observeHasApiKey(),
    ) { mode, hasKey -> mode == PrivacyMode.DEEP_ANALYSIS && hasKey }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val penting: StateFlow<List<ReviewItem>> = reviewRepository.observePenting()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val layakDihapus: StateFlow<List<ReviewItem>> = reviewRepository.observeLayakDihapus()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Riwayat klasifikasi untuk satu file, dipakai bottom sheet detail. */
    fun history(fileId: Long): Flow<List<Classification>> = reviewRepository.observeHistory(fileId)

    private val _deleteResult = MutableStateFlow<DeleteResult?>(null)
    val deleteResult: StateFlow<DeleteResult?> = _deleteResult.asStateFlow()

    /** Geser kategori [item] hasil koreksi swipe pengguna (PRD §4). */
    fun correctCategory(item: ReviewItem, newCategory: FileCategory) {
        viewModelScope.launch {
            reviewRepository.correctCategory(item, newCategory)
        }
    }

    /** Hapus file dari disk dan database, tampilkan konfirmasi. */
    fun deleteFile(item: ReviewItem) {
        viewModelScope.launch {
            val success = reviewRepository.deleteFile(item)
            _deleteResult.value = if (success) DeleteResult.Success(item.file.name) else DeleteResult.Failed(item.file.name)
        }
    }

    fun clearDeleteResult() { _deleteResult.value = null }

    sealed interface DeleteResult {
        data class Success(val name: String) : DeleteResult
        data class Failed(val name: String) : DeleteResult
    }
}
