package id.pilah.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import id.pilah.app.R
import id.pilah.core.designsystem.theme.PilahGreen
import id.pilah.core.designsystem.theme.PilahGreenDark
import id.pilah.core.designsystem.theme.PilahGreenLight
import id.pilah.core.model.PrivacyMode
import id.pilah.core.permissions.StoragePermissions
import id.pilah.feature.dashboard.SettingsViewModel

private enum class OnboardingStep { PERMISSION, PRIVACY_MODE, API_KEY }

@Composable
fun OnboardingScreen(
    onMulai: () -> Unit,
    settingsViewModel: SettingsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    var hasAccess by remember { mutableStateOf(StoragePermissions.hasAccess(context)) }
    var step by remember { mutableStateOf(OnboardingStep.PERMISSION) }
    val privacyMode by settingsViewModel.privacyMode.collectAsState()
    val hasApiKey by settingsViewModel.hasApiKey.collectAsState()

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasAccess = StoragePermissions.hasAccess(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val settingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        hasAccess = StoragePermissions.hasAccess(context)
    }
    val legacyPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        hasAccess = StoragePermissions.hasAccess(context)
    }

    AnimatedContent(
        targetState = step,
        transitionSpec = {
            slideInHorizontally { fullWidth -> fullWidth } togetherWith
                slideOutHorizontally { fullWidth -> -fullWidth }
        },
        label = "onboarding_transition",
    ) { currentStep ->
        when (currentStep) {
            OnboardingStep.PERMISSION -> PermissionStep(
                hasAccess = hasAccess,
                onAction = {
                    when {
                        hasAccess -> step = OnboardingStep.PRIVACY_MODE
                        StoragePermissions.requiresSettingsRedirect() ->
                            settingsLauncher.launch(StoragePermissions.manageAllFilesIntent(context))
                        else -> legacyPermissionLauncher.launch(StoragePermissions.legacyPermissions())
                    }
                },
            )
            OnboardingStep.PRIVACY_MODE -> PrivacyModeStep(
                privacyMode = privacyMode,
                onPrivacyModeChange = settingsViewModel::setPrivacyMode,
                onLanjut = {
                    if (privacyMode == PrivacyMode.DEEP_ANALYSIS) {
                        step = OnboardingStep.API_KEY
                    } else {
                        onMulai()
                    }
                },
            )
            OnboardingStep.API_KEY -> ApiKeyStep(
                hasApiKey = hasApiKey,
                onSimpan = { key ->
                    settingsViewModel.setApiKey(key)
                    onMulai()
                },
                onLewati = onMulai,
            )
        }
    }
}

// ─── Step 1: Permission ───────────────────────────────────────────────────────

@Composable
private fun PermissionStep(
    hasAccess: Boolean,
    onAction: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(PilahGreenDark, PilahGreen),
                    startY = 0f,
                    endY = 900f,
                ),
            ),
    ) {
        // Hero
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 80.dp, start = 32.dp, end = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .background(Color.White.copy(alpha = 0.18f), RoundedCornerShape(28.dp))
                    .border(1.5.dp, Color.White.copy(alpha = 0.30f), RoundedCornerShape(28.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_pilah_foreground),
                    contentDescription = null,
                    modifier = Modifier.size(60.dp),
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "PILAH",
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                letterSpacing = 4.sp,
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Biar AI yang beres-beres.",
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.70f),
                textAlign = TextAlign.Center,
            )
        }

        // Bottom sheet
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter),
            shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.background),
            elevation = CardDefaults.cardElevation(0.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                StepIndicator(current = 1, total = if (true) 3 else 2)

                Spacer(modifier = Modifier.height(24.dp))

                Text(
                    text = "Izin Akses Penyimpanan",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = stringResource(R.string.screen_onboarding_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                Spacer(modifier = Modifier.height(32.dp))

                Button(
                    onClick = onAction,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = PilahGreen),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(
                        text = if (hasAccess) {
                            stringResource(R.string.screen_onboarding_cta)
                        } else {
                            stringResource(R.string.screen_onboarding_grant_permission)
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

// ─── Step 2: Privacy Mode ─────────────────────────────────────────────────────

@Composable
private fun PrivacyModeStep(
    privacyMode: PrivacyMode,
    onPrivacyModeChange: (PrivacyMode) -> Unit,
    onLanjut: () -> Unit,
) {
    Scaffold(
        bottomBar = {
            Column(
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.background)
                    .padding(horizontal = 24.dp, vertical = 16.dp),
            ) {
                Button(
                    onClick = onLanjut,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = PilahGreen),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(
                        text = stringResource(R.string.screen_onboarding_cta),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
        ) {
            OnboardingHeaderCard(
                stepIndicatorCurrent = 2,
                stepIndicatorTotal = 3,
                title = stringResource(R.string.screen_onboarding_privacy_title),
                subtitle = stringResource(R.string.screen_onboarding_privacy_body),
            )

            Spacer(modifier = Modifier.height(8.dp))

            PrivacyModeOption(
                selected = privacyMode == PrivacyMode.ON_DEVICE,
                title = stringResource(R.string.privacy_mode_on_device_title),
                description = stringResource(R.string.privacy_mode_on_device_description),
                emoji = "🔒",
                badge = "Disarankan",
                onClick = { onPrivacyModeChange(PrivacyMode.ON_DEVICE) },
            )

            Spacer(modifier = Modifier.height(10.dp))

            PrivacyModeOption(
                selected = privacyMode == PrivacyMode.DEEP_ANALYSIS,
                title = stringResource(R.string.privacy_mode_deep_analysis_title),
                description = stringResource(R.string.privacy_mode_deep_analysis_description),
                emoji = "✨",
                badge = null,
                onClick = { onPrivacyModeChange(PrivacyMode.DEEP_ANALYSIS) },
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

// ─── Step 3: API Key ──────────────────────────────────────────────────────────

@Composable
private fun ApiKeyStep(
    hasApiKey: Boolean,
    onSimpan: (String) -> Unit,
    onLewati: () -> Unit,
) {
    var apiKeyInput by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }

    Scaffold(
        bottomBar = {
            Column(
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.background)
                    .padding(horizontal = 24.dp, vertical = 16.dp),
            ) {
                Button(
                    onClick = {
                        if (hasApiKey || apiKeyInput.isNotBlank()) {
                            onSimpan(apiKeyInput.trim())
                        }
                    },
                    enabled = hasApiKey || apiKeyInput.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = PilahGreen),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(
                        text = if (hasApiKey) {
                            stringResource(R.string.screen_api_key_saved)
                        } else {
                            stringResource(R.string.screen_api_key_cta)
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                TextButton(
                    onClick = onLewati,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.screen_api_key_skip),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
        ) {
            OnboardingHeaderCard(
                stepIndicatorCurrent = 3,
                stepIndicatorTotal = 3,
                title = stringResource(R.string.screen_api_key_title),
                subtitle = stringResource(R.string.screen_api_key_subtitle),
            )

            Spacer(modifier = Modifier.height(8.dp))

            if (hasApiKey) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = PilahGreen.copy(alpha = 0.08f),
                    tonalElevation = 0.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("✅", style = MaterialTheme.typography.titleLarge)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Kunci API tersimpan dan terenkripsi",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = PilahGreenDark,
                        )
                    }
                }
            } else {
                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it },
                    label = { Text(stringResource(R.string.screen_api_key_label)) },
                    placeholder = { Text(stringResource(R.string.screen_api_key_hint)) },
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    singleLine = true,
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Text(if (showKey) "🙈" else "👁", style = MaterialTheme.typography.bodyMedium)
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PilahGreen,
                        focusedLabelColor = PilahGreen,
                        cursorColor = PilahGreen,
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                tonalElevation = 0.dp,
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "🔐  Kunci tersimpan terenkripsi hanya di perangkat ini",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "📋  " + stringResource(R.string.screen_api_key_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

// ─── Shared components ────────────────────────────────────────────────────────

@Composable
private fun OnboardingHeaderCard(
    stepIndicatorCurrent: Int,
    stepIndicatorTotal: Int,
    title: String,
    subtitle: String,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 28.dp, bottom = 20.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(PilahGreen, PilahGreenDark),
                ),
            )
            .padding(horizontal = 20.dp, vertical = 22.dp),
    ) {
        Column {
            StepIndicator(current = stepIndicatorCurrent, total = stepIndicatorTotal, onGreen = true)
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.80f),
            )
        }
    }
}

@Composable
private fun StepIndicator(
    current: Int,
    total: Int,
    onGreen: Boolean = false,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(total) { i ->
            val isActive = i + 1 == current
            Box(
                modifier = Modifier
                    .height(4.dp)
                    .width(if (isActive) 24.dp else 12.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(
                        when {
                            isActive && onGreen -> Color.White
                            isActive -> PilahGreen
                            onGreen -> Color.White.copy(alpha = 0.35f)
                            else -> MaterialTheme.colorScheme.outlineVariant
                        },
                    ),
            )
        }
    }
}

@Composable
private fun PrivacyModeOption(
    selected: Boolean,
    title: String,
    description: String,
    emoji: String,
    badge: String?,
    onClick: () -> Unit,
) {
    val borderColor = if (selected) PilahGreen else MaterialTheme.colorScheme.outlineVariant
    val borderWidth = if (selected) 2.dp else 1.dp
    val bgColor = if (selected) PilahGreen.copy(alpha = 0.06f) else MaterialTheme.colorScheme.surface

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(borderWidth, borderColor, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
        colors = CardDefaults.cardColors(containerColor = bgColor),
        elevation = CardDefaults.cardElevation(0.dp),
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .background(
                        if (selected) PilahGreenLight.copy(alpha = 0.4f)
                        else MaterialTheme.colorScheme.surfaceVariant,
                        RoundedCornerShape(13.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(emoji, style = MaterialTheme.typography.titleLarge)
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) PilahGreenDark else MaterialTheme.colorScheme.onSurface,
                    )
                    if (badge != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .background(PilahGreen.copy(alpha = 0.12f), RoundedCornerShape(4.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = PilahGreenDark,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            RadioButton(
                selected = selected,
                onClick = null,
                colors = RadioButtonDefaults.colors(selectedColor = PilahGreen),
            )
        }
    }
}
