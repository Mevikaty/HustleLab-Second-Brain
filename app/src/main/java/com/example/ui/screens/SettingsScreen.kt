package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.AiCapabilityStatus
import com.example.data.model.AiMode
import com.example.data.model.LanguageMode
import com.example.data.model.ThemeMode
import com.example.data.model.VaultSettingsState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: VaultSettingsState,
    capabilities: AiCapabilityStatus,
    biometricAvailable: Boolean,
    onBack: () -> Unit,
    onToggleCloudConsent: (Boolean) -> Unit,
    onSetPinLock: (String, Boolean) -> Unit,
    onDisableLock: () -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onLockNow: () -> Unit,
    onExportMarkdownZip: () -> Unit,
    onRequestEncryptedBackup: (String) -> Unit,
    onRequestRestoreBackup: (String) -> Unit,
    onSetTheme: (ThemeMode) -> Unit,
    onSetLanguage: (LanguageMode) -> Unit,
    onWipeAllData: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    var showPinDialog by remember { mutableStateOf(false) }
    var showBackupPassDialog by remember { mutableStateOf(false) }
    var showRestorePassDialog by remember { mutableStateOf(false) }
    var showWipeConfirm by remember { mutableStateOf(false) }
    var pinInput by remember { mutableStateOf("") }
    var enableBioInDialog by remember { mutableStateOf(biometricAvailable) }
    var passphraseInput by remember { mutableStateOf("") }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("settings_back_button")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back)
                    )
                }
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Privacy & AI Control
                SectionCard(
                    title = stringResource(R.string.settings_section_privacy),
                    icon = Icons.Filled.Shield
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.settings_cloud_consent_label), style = MaterialTheme.typography.titleSmall)
                            Text(
                                stringResource(R.string.settings_cloud_consent_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = settings.cloudAiConsentGranted,
                            onCheckedChange = onToggleCloudConsent,
                            modifier = Modifier.testTag("settings_cloud_consent_switch")
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(R.string.settings_aicore_label), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(
                                if (capabilities.aiCorePackagePresent) R.string.settings_aicore_present
                                else R.string.settings_aicore_absent
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }

                // Vault Security
                SectionCard(
                    title = stringResource(R.string.settings_section_security),
                    icon = Icons.Filled.Lock
                ) {
                    Text(
                        stringResource(R.string.settings_lock_label),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!settings.lockEnabled) {
                        Button(
                            onClick = { showPinDialog = true },
                            modifier = Modifier.fillMaxWidth().testTag("enable_pin_lock_button")
                        ) {
                            Text(stringResource(R.string.settings_lock_enable))
                        }
                    } else {
                        if (biometricAvailable) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(stringResource(R.string.settings_biometric_label), style = MaterialTheme.typography.bodyMedium)
                                Switch(
                                    checked = settings.biometricEnabled,
                                    onCheckedChange = onToggleBiometric
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = onLockNow, modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.settings_lock_now))
                            }
                            OutlinedButton(onClick = onDisableLock, modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.settings_lock_disable))
                            }
                        }
                    }
                }

                // Backup & Portability
                SectionCard(
                    title = stringResource(R.string.settings_section_backup),
                    icon = Icons.Filled.EnhancedEncryption
                ) {
                    OutlinedButton(
                        onClick = onExportMarkdownZip,
                        modifier = Modifier.fillMaxWidth().testTag("export_md_zip_button")
                    ) {
                        Icon(Icons.Filled.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.settings_export_md))
                    }
                    Button(
                        onClick = {
                            passphraseInput = ""
                            showBackupPassDialog = true
                        },
                        modifier = Modifier.fillMaxWidth().testTag("export_encrypted_backup_button")
                    ) {
                        Icon(Icons.Filled.EnhancedEncryption, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.settings_export_enc))
                    }
                    OutlinedButton(
                        onClick = {
                            passphraseInput = ""
                            showRestorePassDialog = true
                        },
                        modifier = Modifier.fillMaxWidth().testTag("restore_encrypted_backup_button")
                    ) {
                        Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.settings_restore_enc))
                    }
                }

                // Appearance & Language (responsive FlowRow avoids clipping on 320-360dp phones)
                SectionCard(title = stringResource(R.string.settings_section_appearance), icon = null) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = settings.themeMode == ThemeMode.DARK,
                            onClick = { onSetTheme(ThemeMode.DARK) },
                            label = { Text(stringResource(R.string.settings_theme_dark)) }
                        )
                        FilterChip(
                            selected = settings.themeMode == ThemeMode.LIGHT,
                            onClick = { onSetTheme(ThemeMode.LIGHT) },
                            label = { Text(stringResource(R.string.settings_theme_light)) }
                        )
                        FilterChip(
                            selected = settings.themeMode == ThemeMode.SYSTEM,
                            onClick = { onSetTheme(ThemeMode.SYSTEM) },
                            label = { Text(stringResource(R.string.settings_theme_system)) }
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = settings.languageMode == LanguageMode.SYSTEM,
                            onClick = { onSetLanguage(LanguageMode.SYSTEM) },
                            label = { Text(stringResource(R.string.settings_lang_system)) }
                        )
                        FilterChip(
                            selected = settings.languageMode == LanguageMode.NL,
                            onClick = { onSetLanguage(LanguageMode.NL) },
                            label = { Text(stringResource(R.string.settings_lang_nl)) }
                        )
                        FilterChip(
                            selected = settings.languageMode == LanguageMode.EN,
                            onClick = { onSetLanguage(LanguageMode.EN) },
                            label = { Text(stringResource(R.string.settings_lang_en)) }
                        )
                    }
                }

                // Pro preview (honest: inactive until Play Billing SKU configured)
                SectionCard(
                    title = stringResource(R.string.settings_section_pro),
                    icon = Icons.Filled.WorkspacePremium
                ) {
                    Text(
                        stringResource(R.string.settings_pro_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Complete Data Deletion
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Text(
                                stringResource(R.string.settings_section_danger),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        Button(
                            onClick = { showWipeConfirm = true },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.fillMaxWidth().testTag("wipe_vault_button")
                        ) {
                            Text(stringResource(R.string.settings_wipe_button))
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showPinDialog) {
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            title = { Text(stringResource(R.string.settings_lock_enable)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { if (it.length <= 8) pinInput = it.filter(Char::isDigit) },
                        label = { Text(stringResource(R.string.pin_label)) },
                        supportingText = {
                            if (pinInput.length < 4) Text(stringResource(R.string.pin_helper))
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (biometricAvailable) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.settings_biometric_label), style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = enableBioInDialog, onCheckedChange = { enableBioInDialog = it })
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = pinInput.length >= 4,
                    onClick = {
                        onSetPinLock(pinInput, enableBioInDialog)
                        pinInput = ""
                        showPinDialog = false
                    }
                ) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = { showPinDialog = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    if (showBackupPassDialog) {
        PassphraseDialog(
            title = stringResource(R.string.settings_export_enc),
            passphrase = passphraseInput,
            onPassphraseChange = { passphraseInput = it },
            onConfirm = {
                showBackupPassDialog = false
                onRequestEncryptedBackup(passphraseInput)
            },
            onDismiss = { showBackupPassDialog = false }
        )
    }

    if (showRestorePassDialog) {
        PassphraseDialog(
            title = stringResource(R.string.settings_restore_enc),
            passphrase = passphraseInput,
            onPassphraseChange = { passphraseInput = it },
            onConfirm = {
                showRestorePassDialog = false
                onRequestRestoreBackup(passphraseInput)
            },
            onDismiss = { showRestorePassDialog = false }
        )
    }

    if (showWipeConfirm) {
        AlertDialog(
            onDismissRequest = { showWipeConfirm = false },
            title = { Text(stringResource(R.string.settings_wipe_title)) },
            text = { Text(stringResource(R.string.settings_wipe_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        showWipeConfirm = false
                        onWipeAllData()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showWipeConfirm = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

@Composable
private fun SectionCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                icon?.let {
                    Icon(it, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                }
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            }
            content()
        }
    }
}

@Composable
private fun PassphraseDialog(
    title: String,
    passphrase: String,
    onPassphraseChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = passphrase,
                onValueChange = onPassphraseChange,
                label = { Text(stringResource(R.string.passphrase_label)) },
                supportingText = {
                    if (passphrase.length < 6) Text(stringResource(R.string.passphrase_helper))
                },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(enabled = passphrase.length >= 6, onClick = onConfirm) {
                Text(stringResource(R.string.confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}
