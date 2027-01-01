package id.pilah.feature.classification

/**
 * Bobot sinyal rule engine (PRD §3.2), disimpan di DataStore agar dapat
 * disesuaikan dari akumulasi koreksi pengguna (Fase 3).
 */
data class RuleWeights(
    val baseScore: Int = 50,

    // ── Sinyal negatif kuat ──────────────────────────────────────────────
    val duplicateDelta: Int = -50,           // file duplikat (hash sama)
    val duplicateNamePatternDelta: Int = -35, // nama punya pola salinan: (1), copy, _copy
    val installedApkDelta: Int = -10,        // APK sudah terpasang (rekomendasi saja, tidak dihapus)
    val thumbnailDelta: Int = -40,           // file thumbnail/cache sistem
    val trashFolderDelta: Int = -45,         // file di folder sampah/recycle

    // ── Sinyal negatif sedang ────────────────────────────────────────────
    val androidCacheDelta: Int = -30,        // file di Android/data atau obb
    val tempFileDelta: Int = -30,            // ekstensi sementara (tmp, log, bak…)
    val whatsappSentStatusDelta: Int = -35,  // media terkirim / status WA
    val whatsappOldReceivedDelta: Int = -20, // media WA/Telegram lama belum dibuka
    val socialMediaVideoOldDelta: Int = -25, // video media sosial lama
    val oldScreenshotDelta: Int = -25,       // screenshot lama belum dibuka
    val unopenedDownloadDelta: Int = -25,    // unduhan lama belum dibuka
    val oldUninstalledApkDelta: Int = -20,   // APK lama tidak terpasang
    val noExtensionSmallDelta: Int = -20,    // file tanpa ekstensi & kecil
    val blurryPhotoDelta: Int = -20,         // foto buram

    // ── Sinyal positif ───────────────────────────────────────────────────
    val importantNameDelta: Int = 35,        // nama mengandung kata dokumen penting
    val importantFolderDelta: Int = 25,      // disimpan di folder penting
    val memoryPhotoDelta: Int = 25,          // foto/video di DCIM
    val recentCameraPhotoDelta: Int = 20,    // foto/video kamera baru (<30 hari)
    val officialDocumentDelta: Int = 15,     // PDF/DOCX/XLSX/PPTX tanpa sinyal negatif
    val voiceRecordingDelta: Int = 10,       // rekaman suara di folder khusus

    // ── Ambang batas waktu ───────────────────────────────────────────────
    val oldFileThresholdDays: Long = 30,     // batas "file lama" umum
    val whatsappOldDays: Long = 60,          // batas "WA lama"
    val apkOldDays: Long = 90,               // batas "APK lama"

    // ── Ambang batas kualitas ────────────────────────────────────────────
    val blurVarianceThreshold: Double = 100.0,
    val smallFileSizeBytes: Long = 1_024,    // file < 1 KB dianggap kecil
)
