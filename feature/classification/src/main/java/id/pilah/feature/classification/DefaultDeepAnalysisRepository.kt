package id.pilah.feature.classification

import android.util.Log
import id.pilah.core.common.DispatcherProvider
import id.pilah.core.database.dao.ClassificationDao
import id.pilah.core.database.dao.FileDao
import id.pilah.core.database.model.toDomain
import id.pilah.core.database.model.toEntity
import id.pilah.core.datastore.ApiKeyRepository
import id.pilah.core.datastore.UserPreferencesRepository
import id.pilah.core.model.Classification
import id.pilah.core.model.FileCategory
import id.pilah.core.model.FileItem
import id.pilah.core.model.PrivacyMode
import java.io.File
import java.time.Instant
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

class DefaultDeepAnalysisRepository @Inject constructor(
    private val fileDao: FileDao,
    private val classificationDao: ClassificationDao,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val apiKeyRepository: ApiKeyRepository,
    private val textExtractor: TextExtractor,
    private val cloudClassifier: CloudClassifier,
    private val dispatchers: DispatcherProvider,
) : DeepAnalysisRepository {

    override suspend fun analyzeAmbiguousFiles(): DeepAnalysisResult = withContext(dispatchers.io) {
        // Analisis Mendalam adalah fitur tambahan (PRD Fase 6, opsional): kegagalan apa pun di
        // sini (API key korup di Keystore, error jaringan/API, dll.) tidak boleh menggagalkan
        // worker atau memblokir alur Smart Scan -> Tinjau Hasil.
        runCatching {
            if (userPreferencesRepository.observePrivacyMode().first() != PrivacyMode.DEEP_ANALYSIS) {
                Log.d(TAG, "Analisis Mendalam dilewati: mode privasi bukan DEEP_ANALYSIS")
                return@runCatching DeepAnalysisResult(skipped = true)
            }

            val apiKey = apiKeyRepository.getApiKey()
            if (apiKey.isNullOrBlank()) {
                Log.w(TAG, "Analisis Mendalam dilewati: kunci API belum diatur")
                return@runCatching DeepAnalysisResult(skipped = true)
            }

            val files = fileDao.observeAll().first().map { it.toDomain() }
            val latestCategoryByFileId = classificationDao.observeLatestPerFile().first()
                .associate { it.fileId to it.category }

            // AI menganalisis file Ambigu, dibatasi MAX_CANDIDATES untuk efisiensi biaya
            val candidates = files.filter { file ->
                latestCategoryByFileId[file.id] == FileCategory.AMBIGU
            }.take(MAX_CANDIDATES)
            if (candidates.isEmpty()) return@runCatching DeepAnalysisResult()

            Log.d(TAG, "Kandidat Ambigu: ${candidates.size} file akan dianalisis AI")

            val inputs = candidates.map { file ->
                val snippet = if (textExtractor.supports(file.type)) {
                    textExtractor.extract(file.path, file.type, MAX_SNIPPET_CHARS)
                        ?: buildMetadataContext(file)
                } else {
                    buildMetadataContext(file)
                }
                CloudClassificationInput(fileId = file.id, fileName = file.name, textSnippet = snippet)
            }
            if (inputs.isEmpty()) return@runCatching DeepAnalysisResult()

            Log.i(TAG, "Mengirim ${inputs.size} file ke Claude API untuk Analisis Mendalam…")
            val results = runCatching { cloudClassifier.classify(inputs, apiKey) }
                .onFailure { Log.e(TAG, "Gagal memanggil Claude API: ${it.message}", it) }
                .getOrDefault(emptyList())
            val now = Instant.now()
            results.forEach { result ->
                classificationDao.insert(
                    Classification(
                        fileId = result.fileId,
                        importanceScore = result.importanceScore,
                        category = result.category,
                        reason = result.reason,
                        source = result.source,
                        classifiedAt = now,
                    ).toEntity(),
                )
            }

            Log.i(TAG, "Analisis Mendalam selesai: ${results.size} file diklasifikasikan")
            DeepAnalysisResult(filesAnalyzed = results.size)
        }.getOrElse { error ->
            if (error is CancellationException) throw error
            Log.e(TAG, "Analisis Mendalam gagal: ${error.message}", error)
            DeepAnalysisResult(skipped = true)
        }
    }

    /** Bangun konteks metadata sebagai pengganti cuplikan teks untuk file non-teks. */
    private fun buildMetadataContext(file: FileItem): String {
        val ageInDays = ChronoUnit.DAYS.between(file.createdAt, Instant.now())
        val sizeMb = "%.1f MB".format(file.sizeBytes / 1_048_576.0)
        val folderName = File(file.path).parentFile?.name ?: "-"
        return "Ukuran: $sizeMb | Umur: $ageInDays hari | Folder: $folderName"
    }

    private companion object {
        const val TAG = "DeepAnalysis"
        const val MAX_SNIPPET_CHARS = 2_000
        const val MAX_CANDIDATES = 150 // batasi biaya & hindari timeout
    }
}
