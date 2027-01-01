package id.pilah.feature.classification

import id.pilah.core.model.FileCategory
import id.pilah.core.model.FileItem
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs

/** Implementasi rule engine berbobot sesuai tabel sinyal PRD §3.2. */
class DefaultRuleEngine @Inject constructor() : RuleEngine {

    override fun classify(file: FileItem, context: RuleContext, weights: RuleWeights): ClassificationResult {
        // File sistem tidak pernah direkomendasikan untuk dihapus
        if (isSystemPath(file.path)) {
            return ClassificationResult(score = 80, category = FileCategory.PENTING, reason = "File sistem, tidak boleh dihapus")
        }

        val negativeSignals = listOfNotNull(
            duplicateSignal(file, context, weights),
            duplicateNamePatternSignal(file, weights),
            trashFolderSignal(file, weights),
            thumbnailSignal(file, weights),
            androidCacheSignal(file, weights),
            tempFileSignal(file, weights),
            whatsappSentStatusSignal(file, weights),
            whatsappOldReceivedSignal(file, context, weights),
            socialMediaOldVideoSignal(file, context, weights),
            oldScreenshotSignal(file, context, weights),
            installedApkSignal(file, context, weights),
            oldUninstalledApkSignal(file, context, weights),
            unopenedDownloadSignal(file, context, weights),
            noExtensionSmallSignal(file, weights),
            blurryPhotoSignal(file, context, weights),
        )

        val positiveSignals = listOfNotNull(
            importantNameSignal(file, weights),
            importantFolderSignal(file, weights),
            recentCameraPhotoSignal(file, context, weights)?.takeIf { negativeSignals.isEmpty() },
            memoryPhotoSignal(file, weights)?.takeIf { negativeSignals.isEmpty() },
            officialDocumentSignal(file, weights)?.takeIf { negativeSignals.isEmpty() },
            voiceRecordingSignal(file, weights)?.takeIf { negativeSignals.isEmpty() },
        )

        val signals = negativeSignals + positiveSignals
        val score = (weights.baseScore + signals.sumOf { it.delta }).coerceIn(0, 100)
        val category = when {
            score >= PENTING_THRESHOLD -> FileCategory.PENTING
            score <= LAYAK_DIHAPUS_THRESHOLD -> FileCategory.LAYAK_DIHAPUS
            else -> FileCategory.AMBIGU
        }
        val reason = when {
            signals.isEmpty() -> DEFAULT_REASON
            signals.size == 1 -> signals[0].reason
            else -> {
                // Tampilkan semua alasan, diurutkan dari yang paling berpengaruh
                signals.sortedByDescending { abs(it.delta) }.joinToString(" • ") { it.reason }
            }
        }

        return ClassificationResult(score = score, category = category, reason = reason)
    }

    // ─── Sinyal negatif ──────────────────────────────────────────────────────

    private fun duplicateSignal(file: FileItem, context: RuleContext, weights: RuleWeights): RuleSignal? {
        val originalName = context.duplicateOfOriginalName[file.path] ?: return null
        return RuleSignal(weights.duplicateDelta, "File ini duplikat dari \"$originalName\" — file aslinya masih ada, salinan ini aman dihapus")
    }

    private fun duplicateNamePatternSignal(file: FileItem, weights: RuleWeights): RuleSignal? {
        if (!DUPLICATE_NAME_REGEX.containsMatchIn(file.name)) return null
        return RuleSignal(weights.duplicateNamePatternDelta, "Nama file mengandung tanda salinan seperti (1), (2), atau 'copy' — kemungkinan duplikat yang tidak diperlukan")
    }

    private fun trashFolderSignal(file: FileItem, weights: RuleWeights): RuleSignal? {
        val lower = file.path.lowercase()
        if (TRASH_FOLDERS.none { lower.contains(it) }) return null
        return RuleSignal(weights.trashFolderDelta, "File berada di folder sampah/trash — sudah ditandai untuk dihapus, aman untuk dihapus permanen")
    }

    private fun thumbnailSignal(file: FileItem, weights: RuleWeights): RuleSignal? {
        val lower = file.path.lowercase()
        if (!lower.contains("/.thumbnail") && !lower.contains("thumbdata") &&
            !lower.contains("/.cache") && !lower.contains("/cache/")
        ) return null
        return RuleSignal(weights.thumbnailDelta, "File thumbnail atau cache yang dibuat otomatis oleh sistem — akan dibuat ulang sendiri, aman dihapus")
    }

    private fun androidCacheSignal(file: FileItem, weights: RuleWeights): RuleSignal? {
        val lower = file.path.lowercase()
        if (!lower.contains("/android/data/") && !lower.contains("/android/obb/")) return null
        return RuleSignal(weights.androidCacheDelta, "File data/cache aplikasi di folder Android/data — bisa dibersihkan dari Pengaturan › Aplikasi tanpa efek permanen")
    }

    private fun tempFileSignal(file: FileItem, weights: RuleWeights): RuleSignal? {
        if (file.type.lowercase() !in TEMP_EXTENSIONS) return null
        return RuleSignal(weights.tempFileDelta, "File sementara (.tmp/.log/.bak) yang dibuat aplikasi — tidak dibutuhkan dan aman dihapus")
    }

    private fun whatsappSentStatusSignal(file: FileItem, weights: RuleWeights): RuleSignal? {
        val lower = file.path.lowercase()
        if (WHATSAPP_JUNK_FOLDERS.none { lower.contains(it) } &&
            TELEGRAM_JUNK_FOLDERS.none { lower.contains(it) }
        ) return null
        return RuleSignal(weights.whatsappSentStatusDelta, "Media yang sudah Anda kirim lewat WA/Telegram, atau status WA — salinan di HP tidak diperlukan lagi")
    }

    private fun whatsappOldReceivedSignal(file: FileItem, context: RuleContext, weights: RuleWeights): RuleSignal? {
        val lower = file.path.lowercase()
        if (WHATSAPP_RECEIVED_FOLDERS.none { lower.contains(it) }) return null
        if (!isOlderThan(file.createdAt, context.now, weights.whatsappOldDays)) return null
        if (file.lastOpened != null) return null
        val date = file.createdAt.atZone(ZoneId.systemDefault()).format(DATE_FORMATTER)
        return RuleSignal(weights.whatsappOldReceivedDelta, "Media WA/Telegram diterima sejak $date dan tidak pernah dibuka — kemungkinan sudah tidak diperlukan")
    }

    private fun socialMediaOldVideoSignal(file: FileItem, context: RuleContext, weights: RuleWeights): RuleSignal? {
        if (file.type.lowercase() !in VIDEO_EXTENSIONS) return null
        val lower = file.path.lowercase()
        if (SOCIAL_MEDIA_FOLDERS.none { lower.contains(it) }) return null
        if (!isOlderThan(file.createdAt, context.now, weights.whatsappOldDays)) return null
        val date = file.createdAt.atZone(ZoneId.systemDefault()).format(DATE_FORMATTER)
        return RuleSignal(weights.socialMediaVideoOldDelta, "Video dari media sosial yang diterima sejak $date — sudah lama, pertimbangkan untuk dihapus jika tidak penting")
    }

    private fun oldScreenshotSignal(file: FileItem, context: RuleContext, weights: RuleWeights): RuleSignal? {
        if (file.lastOpened != null) return null
        if (!isInFolder(file.path, "screenshot")) return null
        if (!isOlderThan(file.createdAt, context.now, weights.oldFileThresholdDays)) return null
        val date = file.createdAt.atZone(ZoneId.systemDefault()).format(DATE_FORMATTER)
        return RuleSignal(weights.oldScreenshotDelta, "Screenshot yang diambil pada $date dan tidak pernah dibuka sejak saat itu — kemungkinan sudah tidak diperlukan")
    }

    private fun installedApkSignal(file: FileItem, context: RuleContext, weights: RuleWeights): RuleSignal? {
        if (file.type != "apk" || file.path !in context.installedApkPaths) return null
        return RuleSignal(weights.installedApkDelta, "File installer APK ini sudah terinstal di HP — file installer-nya tidak diperlukan lagi (hapus manual lewat manajer file)")
    }

    private fun oldUninstalledApkSignal(file: FileItem, context: RuleContext, weights: RuleWeights): RuleSignal? {
        if (file.type != "apk") return null
        if (file.path in context.installedApkPaths) return null
        if (!isOlderThan(file.createdAt, context.now, weights.apkOldDays)) return null
        val date = file.createdAt.atZone(ZoneId.systemDefault()).format(DATE_FORMATTER)
        return RuleSignal(weights.oldUninstalledApkDelta, "File APK yang diunduh pada $date dan aplikasinya tidak terinstal di HP — kemungkinan sudah tidak diperlukan")
    }

    private fun unopenedDownloadSignal(file: FileItem, context: RuleContext, weights: RuleWeights): RuleSignal? {
        if (file.lastOpened != null) return null
        if (!isInFolder(file.path, "download")) return null
        if (!isOlderThan(file.createdAt, context.now, weights.oldFileThresholdDays)) return null
        val date = file.createdAt.atZone(ZoneId.systemDefault()).format(DATE_FORMATTER)
        return RuleSignal(weights.unopenedDownloadDelta, "File diunduh pada $date dan tidak pernah dibuka setelah itu — kemungkinan sudah terlupakan")
    }

    private fun noExtensionSmallSignal(file: FileItem, weights: RuleWeights): RuleSignal? {
        if (file.type.isNotEmpty() && file.type != "unknown") return null
        if (file.sizeBytes > weights.smallFileSizeBytes) return null
        return RuleSignal(weights.noExtensionSmallDelta, "File sangat kecil tanpa ekstensi yang dikenali — kemungkinan sisa/sampah dari aplikasi")
    }

    private fun blurryPhotoSignal(file: FileItem, context: RuleContext, weights: RuleWeights): RuleSignal? {
        val variance = context.blurVariance[file.path] ?: return null
        if (variance >= weights.blurVarianceThreshold) return null
        return RuleSignal(weights.blurryPhotoDelta, "Foto terdeteksi buram atau tidak fokus — pertimbangkan hapus jika ada foto lain yang lebih jelas")
    }

    // ─── Sinyal positif ──────────────────────────────────────────────────────

    private fun importantNameSignal(file: FileItem, weights: RuleWeights): RuleSignal? {
        if (!IMPORTANT_NAME_REGEX.containsMatchIn(file.name)) return null
        return RuleSignal(weights.importantNameDelta, "Nama file mengandung kata dokumen penting (KTP/ijazah/kontrak/dll) — disarankan disimpan")
    }

    private fun importantFolderSignal(file: FileItem, weights: RuleWeights): RuleSignal? {
        if (IMPORTANT_FOLDER_KEYWORDS.none { file.path.lowercase().contains(it) }) return null
        return RuleSignal(weights.importantFolderDelta, "Tersimpan di folder yang ditandai penting oleh pengguna")
    }

    private fun recentCameraPhotoSignal(file: FileItem, context: RuleContext, weights: RuleWeights): RuleSignal? {
        if (!isInFolder(file.path, "dcim") && !isInFolder(file.path, "camera")) return null
        if (file.type.lowercase() !in MEMORY_EXTENSIONS) return null
        if (isOlderThan(file.createdAt, context.now, RECENT_PHOTO_DAYS)) return null
        return RuleSignal(weights.recentCameraPhotoDelta, "Foto/video dari kamera yang baru diambil — masih segar, disarankan disimpan")
    }

    private fun memoryPhotoSignal(file: FileItem, weights: RuleWeights): RuleSignal? {
        if (!isInFolder(file.path, "dcim") || file.type.lowercase() !in MEMORY_EXTENSIONS) return null
        return RuleSignal(weights.memoryPhotoDelta, "Foto/video dari kamera HP — kemungkinan kenangan pribadi yang penting")
    }

    private fun officialDocumentSignal(file: FileItem, weights: RuleWeights): RuleSignal? {
        if (file.type.lowercase() !in DOCUMENT_EXTENSIONS) return null
        return RuleSignal(weights.officialDocumentDelta, "Format file dokumen resmi (PDF/Word/Excel) — disarankan diperiksa sebelum dihapus")
    }

    private fun voiceRecordingSignal(file: FileItem, weights: RuleWeights): RuleSignal? {
        val lower = file.path.lowercase()
        if (VOICE_RECORDING_FOLDERS.none { lower.contains(it) }) return null
        if (file.type.lowercase() !in AUDIO_EXTENSIONS) return null
        return RuleSignal(weights.voiceRecordingDelta, "Rekaman suara dari folder perekam — kemungkinan catatan penting pribadi")
    }

    // ─── Utilitas ────────────────────────────────────────────────────────────

    private fun isSystemPath(path: String): Boolean {
        val lower = path.lowercase()
        return SYSTEM_PATHS.any { lower.startsWith(it) }
    }

    private fun isInFolder(path: String, folder: String): Boolean = path.lowercase().contains("/$folder")

    private fun isOlderThan(createdAt: Instant, now: Instant, days: Long): Boolean =
        Duration.between(createdAt, now).toDays() >= days

    private data class RuleSignal(val delta: Int, val reason: String)

    private companion object {
        const val PENTING_THRESHOLD = 70
        const val LAYAK_DIHAPUS_THRESHOLD = 30
        const val RECENT_PHOTO_DAYS = 30L
        const val DEFAULT_REASON = "Belum ada sinyal khusus, perlu ditinjau manual"

        val TEMP_EXTENSIONS = setOf(
            "tmp", "temp", "log", "bak", "old", "cache",
            "dmp", "crdownload", "part", "partial", "ds_store",
        )

        val VIDEO_EXTENSIONS = setOf("mp4", "mov", "3gp", "mkv", "avi", "flv", "webm")
        val MEMORY_EXTENSIONS = setOf("jpg", "jpeg", "png", "heic", "webp", "mp4", "mov", "3gp", "mkv")
        val DOCUMENT_EXTENSIONS = setOf("pdf", "docx", "doc", "xlsx", "xls", "pptx", "ppt", "odt", "ods")
        val AUDIO_EXTENSIONS = setOf("m4a", "aac", "mp3", "ogg", "wav", "amr", "opus")

        val DUPLICATE_NAME_REGEX = Regex(
            """(\s*\(\d+\)\s*$|\s*[-_]copy\s*$|\s*[-_]\d+copy\s*$|\s*[-\s]salinan\s*$|\s*copy\s+of\s)""",
            RegexOption.IGNORE_CASE,
        )

        val TRASH_FOLDERS = listOf(
            "/trash/", "/.trash/", "/recycle/", "/.recycle/",
            "/sampah/", "/deleted/", "/.deleted/",
        )

        val WHATSAPP_JUNK_FOLDERS = listOf(
            "/whatsapp/media/whatsapp documents/sent/",
            "/whatsapp/media/whatsapp video/sent/",
            "/whatsapp/media/whatsapp images/sent/",
            "/whatsapp/media/whatsapp audio/sent/",
            "/whatsapp/media/statuses/",
            "/whatsapp/media/.statuses/",
        )

        val WHATSAPP_RECEIVED_FOLDERS = listOf(
            "/whatsapp/media/whatsapp documents/",
            "/whatsapp/media/whatsapp video/",
            "/whatsapp/media/whatsapp images/",
            "/whatsapp/media/whatsapp audio/",
            "/whatsapp/media/whatsapp voice notes/",
        )

        val TELEGRAM_JUNK_FOLDERS = listOf(
            "/telegram/telegram documents/",
            "/telegram/telegram video/",
            "/telegram/telegram images/",
            "/telegram/telegram audio/",
        )

        val SOCIAL_MEDIA_FOLDERS = listOf(
            "/whatsapp/", "/telegram/", "/instagram/",
            "/tiktok/", "/facebook/", "/line/",
        )

        val IMPORTANT_FOLDER_KEYWORDS = listOf(
            "dokumen penting", "berkas penting", "file penting",
            "sertifikat", "ijazah", "keuangan", "kerja", "pribadi",
        )

        val VOICE_RECORDING_FOLDERS = listOf(
            "/recordings/", "/record/", "/voice/",
            "/voice recorder/", "/perekam suara/",
        )

        val IMPORTANT_NAME_REGEX = Regex(
            "ijazah|ktp|npwp|invoice|faktur|kontrak|skripsi|tesis|disertasi|sertifikat|akta|" +
                "paspor|kartu[ _-]?keluarga|\\bkk\\b|\\bsim\\b|bpkb|stnk|slip[ _-]?gaji|polis|asuransi|" +
                "raport|rapor|transkrip|rekening|tabungan|perjanjian|surat[ _-]?keputusan|\\bsk\\b|" +
                "wisuda|nilai|piagam|penghargaan|proposal|undangan|pernikahan|akreditasi|bpjs|" +
                "kartu[ _-]?pegawai|\\bnip\\b|pajak|laporan[ _-]?keuangan|portofolio|curriculum|" +
                "resume|cv\\b|skck|kelahiran|kematian|nikah|cerai|notaris|legalisir",
            RegexOption.IGNORE_CASE,
        )

        val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale("id", "ID"))

        val SYSTEM_PATHS = listOf(
            "/system/", "/sys/", "/proc/", "/dev/",
            "/vendor/", "/product/", "/apex/",
        )
    }
}
