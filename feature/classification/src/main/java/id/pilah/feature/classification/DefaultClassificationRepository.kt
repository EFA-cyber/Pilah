package id.pilah.feature.classification

import id.pilah.core.common.DispatcherProvider
import id.pilah.core.database.dao.ClassificationDao
import id.pilah.core.database.dao.FileDao
import id.pilah.core.database.entity.FileEntity
import id.pilah.core.database.model.toDomain
import id.pilah.core.database.model.toEntity
import id.pilah.core.model.Classification
import id.pilah.core.model.ClassificationSource
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

class DefaultClassificationRepository @Inject constructor(
    private val fileDao: FileDao,
    private val classificationDao: ClassificationDao,
    private val ruleEngine: RuleEngine,
    private val ruleWeightsRepository: RuleWeightsRepository,
    private val blurDetector: BlurDetector,
    private val installedPackages: InstalledPackagesProvider,
    private val dispatchers: DispatcherProvider,
) : ClassificationRepository {

    override fun classifyAll(): Flow<ClassificationProgress> = flow {
        val files = fileDao.observeAll().first()
        val weights = ruleWeightsRepository.weights().first()
        val now = Instant.now()

        emit(ClassificationProgress(totalFiles = files.size))

        // Hitung sinyal lintas-file yang cepat dulu (hanya hash + APK, tanpa blur)
        val fastContext = buildFastContext(files, now)

        files.forEachIndexed { index, entity ->
            // Blur detection dijalankan per-file agar tidak memblokir progress di awal
            val blurVariance = if (entity.type in IMAGE_EXTENSIONS) {
                blurDetector.varianceOf(entity.path)?.let { mapOf(entity.path to it) } ?: emptyMap()
            } else emptyMap()

            val context = fastContext.copy(blurVariance = blurVariance)
            val result = ruleEngine.classify(entity.toDomain(), context, weights)
            classificationDao.insert(
                Classification(
                    fileId = entity.id,
                    importanceScore = result.score,
                    category = result.category,
                    reason = result.reason,
                    source = ClassificationSource.LOCAL_RULE,
                    classifiedAt = now,
                ).toEntity(),
            )
            emit(ClassificationProgress(filesClassified = index + 1, totalFiles = files.size))
        }
    }.flowOn(dispatchers.default)

    /** Pra-hitung sinyal lintas-file yang cepat: duplikat hash dan APK terinstal (tanpa blur). */
    private fun buildFastContext(files: List<FileEntity>, now: Instant): RuleContext {
        val duplicateFromHash = files
            .filter { it.hash != null }
            .groupBy { it.hash }
            .values
            .filter { it.size > 1 }
            .flatMap { group ->
                val original = group.minBy { it.createdAt }
                group.filterNot { it.path == original.path }.map { it.path to original.name }
            }

        // Deteksi duplikat gambar berdasarkan ukuran + nama dasar yang sama (tanpa hash)
        val duplicateFromSize = files
            .filter { it.type in IMAGE_EXTENSIONS && it.hash == null }
            .groupBy { it.sizeBytes }
            .values
            .filter { it.size > 1 }
            .flatMap { group ->
                val byBaseName = group.groupBy { stripCopySuffix(it.name) }
                byBaseName.values
                    .filter { it.size > 1 }
                    .flatMap { sameBase ->
                        val original = sameBase.minBy { it.createdAt }
                        sameBase.filterNot { it.path == original.path }
                            .map { it.path to original.name }
                    }
            }

        val duplicateOfOriginalName = (duplicateFromHash + duplicateFromSize).toMap()

        val installedApkPaths = files
            .asSequence()
            .filter { it.type == "apk" }
            .filter { installedPackages.isInstalled(it.path) }
            .map { it.path }
            .toSet()

        return RuleContext(
            now = now,
            duplicateOfOriginalName = duplicateOfOriginalName,
            installedApkPaths = installedApkPaths,
            blurVariance = emptyMap(), // diisi per-file di loop classify
        )
    }

    /** Hilangkan suffix salinan dari nama: "(1)", " copy", "_copy", dsb. */
    private fun stripCopySuffix(name: String): String =
        name.substringBeforeLast('.')
            .replace(Regex("""[\s_-]?\(\d+\)$"""), "")
            .replace(Regex("""[\s_-]copy$""", RegexOption.IGNORE_CASE), "")
            .trim()

    private companion object {
        val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "heic", "webp")
    }
}
