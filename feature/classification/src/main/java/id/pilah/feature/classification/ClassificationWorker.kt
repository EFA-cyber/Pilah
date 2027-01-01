package id.pilah.feature.classification

import android.app.Notification
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/** Worker background untuk satu sesi klasifikasi rule-based (PRD §3.2). */
@HiltWorker
class ClassificationWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted params: WorkerParameters,
    private val classificationRepository: ClassificationRepository,
) : CoroutineWorker(appContext, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo =
        ForegroundInfo(NOTIF_ID, buildNotification())

    override suspend fun doWork(): Result {
        setForeground(getForegroundInfo())
        var lastProgress = ClassificationProgress()
        classificationRepository.classifyAll().collect { progress ->
            lastProgress = progress
            setProgress(progress.toWorkData())
        }
        return Result.success(lastProgress.toWorkData())
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_sort_by_size)
            .setContentTitle("PILAH mengklasifikasi file…")
            .setContentText("AI sedang menganalisis file Anda di latar belakang.")
            .setOngoing(true)
            .setSilent(true)
            .build()

    private fun ClassificationProgress.toWorkData() = workDataOf(
        KEY_FILES_CLASSIFIED to filesClassified,
        KEY_TOTAL_FILES to totalFiles,
    )

    companion object {
        const val TAG = "classification"
        const val KEY_FILES_CLASSIFIED = "files_classified"
        const val KEY_TOTAL_FILES = "total_files"
        private const val CHANNEL_ID = "pilah_scan"
        private const val NOTIF_ID = 1002
    }
}
