package id.pilah.feature.scan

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

/** Worker background untuk satu sesi Smart Scan (PRD §3.1). */
@HiltWorker
class ScanWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted params: WorkerParameters,
    private val scanRepository: ScanRepository,
) : CoroutineWorker(appContext, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo =
        ForegroundInfo(NOTIF_ID, buildNotification())

    override suspend fun doWork(): Result {
        setForeground(getForegroundInfo())
        val subDir = inputData.getString(KEY_SUB_DIR)
        scanRepository.scan(subDir).collect { progress -> setProgress(progress.toWorkData()) }
        return Result.success()
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .setContentTitle("PILAH sedang memindai…")
            .setContentText("Layar aman dimatikan. Pemindaian tetap berjalan.")
            .setOngoing(true)
            .setSilent(true)
            .build()

    private fun ScanProgress.toWorkData() = workDataOf(
        KEY_PHASE to phase.name,
        KEY_FILES_SCANNED to filesScanned,
        KEY_FILES_HASHED to filesHashed,
        KEY_FILES_TO_HASH to filesToHash,
    )

    companion object {
        const val WORK_NAME = "smart_scan"
        const val TAG = "scan"
        const val KEY_PHASE = "phase"
        const val KEY_FILES_SCANNED = "files_scanned"
        const val KEY_FILES_HASHED = "files_hashed"
        const val KEY_FILES_TO_HASH = "files_to_hash"
        const val KEY_SUB_DIR = "sub_dir"
        private const val CHANNEL_ID = "pilah_scan"
        private const val NOTIF_ID = 1001
    }
}
