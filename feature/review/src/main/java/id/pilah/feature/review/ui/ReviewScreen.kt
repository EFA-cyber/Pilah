package id.pilah.feature.review.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import id.pilah.core.designsystem.theme.PilahGreen
import id.pilah.core.model.FileCategory
import id.pilah.feature.review.ReviewItem
import id.pilah.feature.review.ReviewViewModel
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(
    onLanjut: () -> Unit,
    viewModel: ReviewViewModel = hiltViewModel(),
) {
    val penting by viewModel.penting.collectAsState()
    val layakDihapus by viewModel.layakDihapus.collectAsState()
    val deleteResult by viewModel.deleteResult.collectAsState()
    val context = LocalContext.current

    var selectedTab by rememberSaveable { mutableStateOf(0) }
    var detailItem by remember { mutableStateOf<ReviewItem?>(null) }
    var confirmDeleteItem by remember { mutableStateOf<ReviewItem?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(deleteResult) {
        deleteResult?.let { result ->
            when (result) {
                is ReviewViewModel.DeleteResult.Success ->
                    snackbarHostState.showSnackbar("\"${result.name}\" dihapus permanen")
                is ReviewViewModel.DeleteResult.Failed ->
                    snackbarHostState.showSnackbar("Gagal hapus \"${result.name}\"")
            }
            viewModel.clearDeleteResult()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                if (selectedTab == 1 && layakDihapus.isNotEmpty()) {
                    Button(
                        onClick = { confirmDeleteItem = layakDihapus.firstOrNull() },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F)),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("Hapus Semua (${layakDihapus.size} file)", fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
                Button(
                    onClick = onLanjut,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = PilahGreen),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Selesai", fontWeight = FontWeight.SemiBold)
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Penting (${penting.size})") },
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Layak Dihapus (${layakDihapus.size})") },
                )
            }

            val items = if (selectedTab == 0) penting else layakDihapus
            val targetCategory = if (selectedTab == 0) FileCategory.LAYAK_DIHAPUS else FileCategory.PENTING

            if (items.isEmpty()) {
                EmptyState(isPentingTab = selectedTab == 0)
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(items, key = { it.file.id }) { item ->
                        SwipeableReviewCard(
                            item = item,
                            targetCategory = targetCategory,
                            onSwiped = { newCategory -> viewModel.correctCategory(item, newCategory) },
                            onClick = { openFile(context, item.file.path) },
                            onInfo = { detailItem = item },
                            onDelete = { confirmDeleteItem = item },
                        )
                    }
                }
            }
        }
    }

    // Konfirmasi hapus satu file
    confirmDeleteItem?.let { item ->
        val isDeleteAll = item == layakDihapus.firstOrNull() &&
            layakDihapus.size > 1 &&
            confirmDeleteItem == layakDihapus.firstOrNull()
        AlertDialog(
            onDismissRequest = { confirmDeleteItem = null },
            title = { Text("Hapus File?") },
            text = {
                Text(
                    if (layakDihapus.size > 1 && confirmDeleteItem == layakDihapus.firstOrNull() && isDeleteAll) {
                        "Hapus semua ${layakDihapus.size} file yang layak dihapus secara permanen? Tindakan ini tidak bisa dibatalkan."
                    } else {
                        "Hapus \"${item.file.name}\" secara permanen? Tindakan ini tidak bisa dibatalkan."
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (isDeleteAll && layakDihapus.size > 1) {
                            layakDihapus.forEach { viewModel.deleteFile(it) }
                        } else {
                            viewModel.deleteFile(item)
                        }
                        confirmDeleteItem = null
                    },
                ) {
                    Text("Hapus", color = Color(0xFFD32F2F), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteItem = null }) {
                    Text("Batal")
                }
            },
        )
    }

    detailItem?.let { item ->
        val history by viewModel.history(item.file.id).collectAsState(initial = emptyList())
        FileDetailSheet(
            item = item,
            history = history,
            onDismiss = { detailItem = null },
        )
    }
}

private fun openFile(context: Context, path: String) {
    val file = File(path)
    if (!file.exists()) {
        Toast.makeText(context, "File tidak ditemukan", Toast.LENGTH_SHORT).show()
        return
    }
    val ext = file.extension.lowercase()
    val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
    val uri = try {
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    } catch (e: Exception) {
        Toast.makeText(context, "Tidak dapat membuka: ${e.message}", Toast.LENGTH_SHORT).show()
        return
    }
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mime)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "Tidak ada aplikasi untuk membuka file .$ext", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun EmptyState(isPentingTab: Boolean) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (isPentingTab) "Belum ada file Penting" else "Belum ada file Layak Dihapus",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}
