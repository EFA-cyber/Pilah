package id.pilah.feature.review

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import id.pilah.core.common.DispatcherProvider
import id.pilah.core.common.FolderSuggester
import java.io.File as JavaFile
import id.pilah.core.database.dao.ClassificationDao
import id.pilah.core.database.dao.FileDao
import id.pilah.core.database.dao.QuarantineDao
import id.pilah.core.database.dao.UserCorrectionDao
import id.pilah.core.database.model.toDomain
import id.pilah.core.database.model.toEntity
import id.pilah.core.model.Classification
import id.pilah.core.model.FileCategory
import id.pilah.core.model.QuarantineStatus
import id.pilah.core.model.UserCorrection
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

class DefaultReviewRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val fileDao: FileDao,
    private val classificationDao: ClassificationDao,
    private val userCorrectionDao: UserCorrectionDao,
    private val quarantineDao: QuarantineDao,
    private val ruleWeightsAdjuster: RuleWeightsAdjuster,
    private val dispatchers: DispatcherProvider,
) : ReviewRepository {

    override fun observePenting(): Flow<List<ReviewItem>> = observeReviewItems(FileCategory.PENTING)

    override fun observeLayakDihapus(): Flow<List<ReviewItem>> = observeReviewItems(FileCategory.LAYAK_DIHAPUS)

    override fun observeHistory(fileId: Long): Flow<List<Classification>> =
        classificationDao.observeHistoryForFile(fileId).map { history -> history.map { it.toDomain() } }

    override suspend fun correctCategory(item: ReviewItem, newCategory: FileCategory) {
        userCorrectionDao.insert(
            UserCorrection(
                fileId = item.file.id,
                aiCategory = item.effectiveCategory,
                userCategory = newCategory,
                correctedAt = Instant.now(),
            ).toEntity(),
        )
        ruleWeightsAdjuster.adjust(item.classification.reason, item.effectiveCategory, newCategory)
    }

    override suspend fun deleteFile(item: ReviewItem): Boolean = withContext(dispatchers.io) {
        val deleted = deleteFromDisk(item.file.path)
        if (deleted) fileDao.deleteById(item.file.id)
        deleted
    }

    private fun deleteFromDisk(path: String): Boolean {
        // Coba hapus langsung dulu
        if (JavaFile(path).delete()) return true
        // Fallback: hapus via MediaStore (Android 10+)
        return runCatching {
            val uri = findMediaUri(context.contentResolver, path) ?: return@runCatching false
            context.contentResolver.delete(uri, null, null) > 0
        }.getOrDefault(false)
    }

    private fun findMediaUri(resolver: ContentResolver, path: String): Uri? {
        val collections = buildList {
            add(MediaStore.Files.getContentUri("external"))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL))
                add(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL))
                add(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL))
            }
        }
        val projection = arrayOf(MediaStore.MediaColumns._ID)
        val selection = "${MediaStore.MediaColumns.DATA} = ?"
        val selectionArgs = arrayOf(path)
        for (uri in collections) {
            resolver.query(uri, projection, selection, selectionArgs, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID))
                    return ContentUris.withAppendedId(uri, id)
                }
            }
        }
        return null
    }

    private fun observeReviewItems(category: FileCategory): Flow<List<ReviewItem>> = combine(
        fileDao.observeAll(),
        classificationDao.observeLatestPerFile(),
        userCorrectionDao.observeAll(),
        quarantineDao.observeByStatus(QuarantineStatus.ACTIVE),
    ) { files, classifications, corrections, quarantined ->
        val classificationByFileId = classifications.associateBy { it.fileId }
        val latestCorrectionByFileId = corrections
            .groupBy { it.fileId }
            .mapValues { (_, list) -> list.maxByOrNull { it.correctedAt } }
        val quarantinedFileIds = quarantined.map { it.fileId }.toSet()

        val items = files.mapNotNull { file ->
            if (file.id in quarantinedFileIds) return@mapNotNull null
            val classEntity = classificationByFileId[file.id] ?: return@mapNotNull null
            val classification = runCatching { classEntity.toDomain() }.getOrNull() ?: return@mapNotNull null
            val correction = latestCorrectionByFileId[file.id]
            val effectiveCategory = correction?.userCategory ?: classification.category
            if (effectiveCategory != category) return@mapNotNull null

            val fileItem = file.toDomain()
            ReviewItem(
                file = fileItem,
                classification = classification,
                effectiveCategory = effectiveCategory,
                suggestedFolder = FolderSuggester.suggest(fileItem, effectiveCategory),
            )
        }

        val sorted = when (category) {
            FileCategory.PENTING -> items.sortedByDescending { it.classification.importanceScore }
            else -> items.sortedBy { it.classification.importanceScore }
        }
        // Batasi 500 item per tab agar tidak OOM saat ada ribuan file
        sorted.take(MAX_ITEMS_PER_TAB)
    }
        .catch { emit(emptyList()) }
        .flowOn(dispatchers.default)

    private companion object {
        const val MAX_ITEMS_PER_TAB = 500
    }
}
