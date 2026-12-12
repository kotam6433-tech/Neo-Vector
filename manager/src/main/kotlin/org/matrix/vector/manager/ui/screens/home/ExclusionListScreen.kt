package org.matrix.vector.manager.ui.screens.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.matrix.vector.manager.R
import org.matrix.vector.manager.data.model.AppInfo
import org.matrix.vector.manager.data.repository.ExclusionRepository
import org.matrix.vector.manager.di.ServiceLocator
import org.matrix.vector.ui.SharedSnackbarHost
import org.matrix.vector.ui.SnackbarTone
import org.matrix.vector.ui.show
import org.matrix.vector.ui.theme.Mono

/**
 * Apps Vector must not touch at all.
 *
 * Scope decides where modules load; this list decides whether Vector itself enters a process.
 * Some apps detect the traces of the daemon rendezvous and terminate, and no hiding module can
 * undo a contact that already happened — so excluded packages are turned away at the very top of
 * preAppSpecialize, before any of it. The list is `exclude.txt` in the module directory, read
 * through root (see [ExclusionRepository]); changes therefore need a reboot to take effect, and
 * an excluded app still wants Magisk's DenyList as well, because module mounts remain visible
 * to it even when Vector never enters.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExclusionListScreen(onNavigateBack: () -> Unit) {
    var packages by remember { mutableStateOf<List<String>?>(null) }
    var loadFailed by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }
    val context = LocalContext.current
    // Shown on arrival until the reader says not to: exclusion alone does not hide anything, and
    // someone who stops at this screen has done half the job while believing it finished.
    var showNotice by remember {
        mutableStateOf(
            !context
                .getSharedPreferences(NOTICE_PREFS, Context.MODE_PRIVATE)
                .getBoolean(NOTICE_DISMISSED, false)
        )
    }
    val snackbars = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val savedMessage = stringResource(R.string.exclusion_saved)
    val failedMessage = stringResource(R.string.exclusion_root_failed)

    suspend fun reload() {
        ExclusionRepository.read()
            .onSuccess {
                packages = it
                loadFailed = false
            }
            .onFailure { loadFailed = true }
    }

    fun persist(updated: List<String>) {
        scope.launch {
            ExclusionRepository.write(updated)
                .onSuccess {
                    packages = updated
                    snackbars.show(savedMessage, SnackbarTone.Success)
                }
                .onFailure { snackbars.show(failedMessage, SnackbarTone.Failure) }
        }
    }

    LaunchedEffect(Unit) { reload() }

    Scaffold(
        snackbarHost = { SharedSnackbarHost(snackbars) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.exclusion_title)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showPicker = true }, enabled = packages != null) {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.exclusion_add),
                        )
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item {
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            stringResource(R.string.exclusion_summary),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.exclusion_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            when {
                loadFailed -> item {
                    Text(
                        stringResource(R.string.exclusion_root_failed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    TextButton(onClick = { scope.launch { reload() } }) {
                        Text(stringResource(R.string.exclusion_retry))
                    }
                }
                packages == null -> item {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
                else -> {
                    // Always-on entries first, locked: they are excluded in native code, and a
                    // delete button that changed nothing would be a lie.
                    items(ExclusionRepository.ALWAYS_EXCLUDED, key = { "always:$it" }) { pkg ->
                        ExclusionRow(packageName = pkg, alwaysOn = true, onRemove = null)
                    }
                    val removable =
                        packages.orEmpty().filterNot { it in ExclusionRepository.ALWAYS_EXCLUDED }
                    if (removable.isEmpty()) {
                        item {
                            Text(
                                stringResource(R.string.exclusion_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 12.dp),
                            )
                        }
                    }
                    items(removable, key = { it }) { pkg ->
                        ExclusionRow(
                            packageName = pkg,
                            alwaysOn = false,
                            onRemove = { persist(packages.orEmpty() - pkg) },
                        )
                    }
                }
            }
        }
    }

    if (showNotice) {
        ExclusionNoticeDialog(
            onDismiss = { dontShowAgain ->
                if (dontShowAgain) {
                    context
                        .getSharedPreferences(NOTICE_PREFS, Context.MODE_PRIVATE)
                        .edit()
                        .putBoolean(NOTICE_DISMISSED, true)
                        .apply()
                }
                showNotice = false
            }
        )
    }

    if (showPicker) {
        ExclusionPickerDialog(
            alreadyExcluded = packages.orEmpty().toSet() + ExclusionRepository.ALWAYS_EXCLUDED,
            onDismiss = { showPicker = false },
            onPick = { pkg ->
                showPicker = false
                persist(packages.orEmpty() + pkg)
            },
        )
    }
}

@Composable
private fun ExclusionRow(packageName: String, alwaysOn: Boolean, onRemove: (() -> Unit)?) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (alwaysOn) Icons.Rounded.Lock else Icons.Rounded.Block,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                packageName,
                style = Mono.copy(fontSize = MaterialTheme.typography.bodyMedium.fontSize),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (alwaysOn) {
                Text(
                    stringResource(R.string.exclusion_always),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (onRemove != null) {
            IconButton(onClick = onRemove) {
                Icon(
                    Icons.Rounded.Delete,
                    contentDescription = stringResource(R.string.exclusion_remove),
                )
            }
        }
    }
}

/**
 * Pick an installed app, or type a package name the list does not know.
 *
 * The installed list comes from the same repository the scope editor uses; if the daemon cannot
 * answer, the text field still works on its own, because a package name is all the file needs.
 */
@Composable
private fun ExclusionPickerDialog(
    alreadyExcluded: Set<String>,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var apps by remember { mutableStateOf<List<AppInfo>?>(null) }

    LaunchedEffect(Unit) {
        apps =
            runCatching { ServiceLocator.apps.getInstalledApps() }
                .getOrDefault(emptyList())
                .distinctBy { it.packageName }
                .sortedBy { it.appName.lowercase() }
    }

    val trimmed = query.trim()
    val matches =
        apps.orEmpty().filter {
            it.packageName !in alreadyExcluded &&
                (trimmed.isEmpty() ||
                    it.appName.contains(trimmed, ignoreCase = true) ||
                    it.packageName.contains(trimmed, ignoreCase = true))
        }
    val manualCandidate =
        trimmed.takeIf {
            ExclusionRepository.isValidPackageName(it) && it !in alreadyExcluded &&
                matches.none { app -> app.packageName == it }
        }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.exclusion_add)) },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.exclusion_search_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                if (apps == null) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    }
                } else {
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        manualCandidate?.let { pkg ->
                            item(key = "manual:$pkg") {
                                PickerRow(
                                    title = pkg,
                                    subtitle = stringResource(R.string.exclusion_add_manual),
                                    onClick = { onPick(pkg) },
                                )
                            }
                        }
                        items(matches, key = { it.packageName }) { app ->
                            PickerRow(
                                title = app.appName,
                                subtitle = app.packageName,
                                onClick = { onPick(app.packageName) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.exclusion_cancel)) }
        },
    )
}

@Composable
private fun PickerRow(title: String, subtitle: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp)
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
        Text(
            subtitle,
            style = Mono,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Why this list alone is not enough, said once up front.
 *
 * Verified on device: an excluded app still sees module mounts, so Brawl Stars kept terminating
 * until it was also on Magisk's DenyList with Shamiko hiding it (Enforce DenyList off — Shamiko
 * does the hiding, the list only names who to hide from). The dialog carries the official Shamiko
 * releases link so the missing half is one tap away, and a "don't show again" for readers who
 * have already done it.
 */
@Composable
private fun ExclusionNoticeDialog(onDismiss: (dontShowAgain: Boolean) -> Unit) {
    val context = LocalContext.current
    var dontShowAgain by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { onDismiss(dontShowAgain) },
        title = { Text(stringResource(R.string.exclusion_notice_title)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.exclusion_notice_body),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                TextButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(SHAMIKO_RELEASES_URL))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }
                ) {
                    Text(stringResource(R.string.exclusion_notice_shamiko_link))
                }
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .clickable { dontShowAgain = !dontShowAgain }
                            .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = dontShowAgain, onCheckedChange = { dontShowAgain = it })
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.exclusion_notice_dont_show_again),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onDismiss(dontShowAgain) }) {
                Text(stringResource(R.string.exclusion_notice_ok))
            }
        },
    )
}

private const val NOTICE_PREFS = "exclusion_notice"
private const val NOTICE_DISMISSED = "dismissed"

/** Shamiko is distributed from the LSPosed team's site repository releases. */
private const val SHAMIKO_RELEASES_URL = "https://github.com/LSPosed/LSPosed.github.io/releases"
