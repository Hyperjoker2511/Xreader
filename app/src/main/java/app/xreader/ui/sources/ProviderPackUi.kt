package app.xreader.ui.sources

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.xreader.core.error.AppResult
import app.xreader.data.extension.PackCheckOutcome
import app.xreader.data.extension.PackInfo
import app.xreader.di.AppContainer
import app.xreader.ui.common.GhostPill
import app.xreader.ui.common.GlassCard
import app.xreader.ui.common.PrimaryPill
import app.xreader.ui.theme.primaryTextColor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * v1.3.5 (Cycle 1, provider packs): the pack channel's small
 * UI life — a card on the Repositories screen carrying the
 * pack's plain-words state ("Updated by pack · <date>"), the
 * manual "Check for pack updates" action and one-tap
 * rollback to the previous pack. The automatic check runs
 * throttled from the shell's startup; failures there are
 * silent, exactly as they are here (the message line only
 * ever reports what the user asked for).
 */
data class PackUiState(
    val info: PackInfo? = null,
    /** 1.9.6: every installed pack (repo + storage). */
    val infos: List<PackInfo> = emptyList(),
    val busy: Boolean = false,
    val message: String? = null
)

class ProviderPackViewModel(
    private val container: AppContainer
) : ViewModel() {

    private val _state = MutableStateFlow(PackUiState())
    val state: StateFlow<PackUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        _state.value = _state.value.copy(
            info = container.providerPackManager.info(),
            infos = container.providerPackManager.infos()
        )
    }

    private fun plainError(
        error: app.xreader.core.error.AppError
    ): String = when (error) {
        is app.xreader.core.error.AppError.BadFile -> error.reason
        is app.xreader.core.error.AppError.ParseFailed ->
            error.reason
        else -> "That source pack couldn't be installed — " +
            "your sources keep working as they are."
    }

    private fun finish(message: String) {
        _state.value = PackUiState(
            info = container.providerPackManager.info(),
            infos = container.providerPackManager.infos(),
            busy = false,
            message = message
        )
    }

    /** 1.9.6: install a source pack picked from storage.
     * [openStream] is the picker's stream supplier (the
     * Migration screen's pattern — reading happens here,
     * on IO, with caps). Signature verification is
     * StoragePackApk's; validation and apply are the pack
     * manager's. The message says plainly what happened. */
    fun installFromStorage(
        context: android.content.Context,
        openStream: () -> java.io.InputStream?
    ) {
        if (_state.value.busy) return
        _state.value = _state.value.copy(busy = true, message = null)
        viewModelScope.launch {
          try {
            val message = kotlinx.coroutines.withContext(
                kotlinx.coroutines.Dispatchers.IO
            ) {
                val bytes = runCatching {
                    openStream()?.use { input ->
                        val cap =
                            app.xreader.data.extension
                                .StoragePackApk.MAX_PACK_APK_BYTES
                        val buffer = ByteArray(cap + 1)
                        var total = 0
                        while (total <= cap) {
                            val read = input.read(
                                buffer, total, buffer.size - total
                            )
                            if (read < 0) break
                            total += read
                        }
                        if (total > cap) null
                        else buffer.copyOf(total)
                    }
                }.getOrNull()
                if (bytes == null) {
                    return@withContext "That file isn't an " +
                        "Xreader source pack."
                }
                val raw = when (
                    val extracted = app.xreader.data.extension
                        .StoragePackApk.extractPackJson(
                            context.applicationContext, bytes
                        )
                ) {
                    is AppResult.Err ->
                        return@withContext plainError(
                            extracted.error
                        )
                    is AppResult.Ok -> extracted.value
                }
                when (
                    val installed = container.providerPackManager
                        .installStoragePack(raw)
                ) {
                    is AppResult.Err -> plainError(installed.error)
                    is AppResult.Ok -> {
                        val report = installed.value
                        val parts = mutableListOf<String>()
                        if (report.added.isNotEmpty()) {
                            parts += "${report.added.size} new"
                        }
                        if (report.updated.isNotEmpty()) {
                            parts +=
                                "${report.updated.size} updated"
                        }
                        if (report.removed.isNotEmpty()) {
                            parts +=
                                "${report.removed.size} removed"
                        }
                        if (report.skipped.isNotEmpty()) {
                            parts += "${report.skipped.size} " +
                                "kept as you set them"
                        }
                        if (report.outdatedOverrides
                                .isNotEmpty()
                        ) {
                            parts +=
                                "${report.outdatedOverrides.size} " +
                                "outdated, inbuilt in use"
                        }
                        "Source pack installed" +
                            if (parts.isEmpty()) {
                                " — already up to date."
                            } else {
                                " — " + parts.joinToString(", ") +
                                    "."
                            }
                    }
                }
            }
            finish(message)
          } catch (e: Exception) {
            finish(
                "That source pack couldn't be installed — " +
                    "your sources keep working as they are."
            )
          }
        }
    }

    /** 1.9.6: uninstall one pack whole (inbuilt sources it
     * updated return to their inbuilt version; library
     * books stay). */
    fun uninstallPack(packId: String) {
        if (_state.value.busy) return
        _state.value = _state.value.copy(busy = true, message = null)
        viewModelScope.launch {
          try {
            val message = when (
                val result = container.providerPackManager
                    .uninstallPack(packId)
            ) {
                is AppResult.Ok ->
                    "Source pack removed — inbuilt sources " +
                        "are back to their inbuilt version. " +
                        "Your library books are safe."
                is AppResult.Err -> plainError(result.error)
            }
            finish(message)
          } catch (e: Exception) {
            finish(
                "That source pack couldn't be removed — " +
                    "your sources keep working as they are."
            )
          }
        }
    }

    /**
     * The HTTP status an [app.xreader.core.error.AppError]
     * carries, when it carries one: [AppError.ProviderDown]'s
     * code directly; [AppError.AuthFailed]'s detail in the
     * transport's "HTTP <code>" shape. Null otherwise — the
     * plain line without a status is still honest.
     */
    private fun httpStatusOf(
        error: app.xreader.core.error.AppError
    ): Int? = when (error) {
        is app.xreader.core.error.AppError.ProviderDown ->
            error.httpCode
        is app.xreader.core.error.AppError.AuthFailed ->
            error.detail
                ?.removePrefix("HTTP ")
                ?.trim()
                ?.toIntOrNull()
        else -> null
    }

    fun checkNow() {
        if (_state.value.busy) return
        _state.value = _state.value.copy(busy = true, message = null)
        viewModelScope.launch {
            val message = when (
                val outcome = container.providerPackManager
                    .checkForUpdates(manual = true)
            ) {
                is PackCheckOutcome.Updated ->
                    "Pack updated — ${outcome.report.added.size} new, " +
                        "${outcome.report.updated.size} refreshed."
                is PackCheckOutcome.UpToDate ->
                    "Your pack is already up to date."
                is PackCheckOutcome.SkippedThrottled ->
                    "Just checked — you're up to date."
                is PackCheckOutcome.Failed -> {
                    // v1.4.3: name the cause — the HTTP status
                    // rides the error itself (ProviderDown's
                    // code, or AuthFailed's "HTTP <code>"
                    // detail from the transport). A failure
                    // line that says nothing teaches nothing.
                    val code = httpStatusOf(outcome.error)
                    if (code != null) {
                        "Couldn't check just now (HTTP $code) — " +
                            "your sources keep working as they are."
                    } else {
                        "Couldn't check just now — your sources " +
                            "keep working as they are."
                    }
                }
            }
            finish(message)
        }
    }

    fun rollback(
        packId: String =
            app.xreader.data.extension.ProviderPackManager.PACK_ID
    ) {
        if (_state.value.busy) return
        _state.value = _state.value.copy(busy = true, message = null)
        viewModelScope.launch {
            val message = when (
                val result = container.providerPackManager.rollback(packId)
            ) {
                is AppResult.Ok ->
                    "Back on pack v${result.value.version}."
                is AppResult.Err ->
                    "There's no earlier pack to go back to."
            }
            finish(message)
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    ProviderPackViewModel(container) as T
            }
    }
}

/**
 * Code 121 (W4, scratch R17): the provider pack as a full-width
 * FILLED card in the Material 3 source store — the same state
 * and the same two actions as [ProviderPackCard], in the
 * store's M3 dress.
 */
@Composable
fun ProviderPackCardM3(viewModel: ProviderPackViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val info = state.info
    androidx.compose.material3.Card(
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        androidx.compose.foundation.layout.Column(
            Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Text(
                "Provider pack",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                when {
                    info == null ->
                        "New sources arrive between app updates — " +
                            "nothing has been delivered by pack yet."
                    info.sourceIds.isEmpty() ->
                        "Pack v${info.version} · ${info.date} — " +
                            "no pack sources yet."
                    else ->
                        "${info.sourceIds.size} sources · " +
                            "Updated by pack · ${info.date}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            state.message?.let { message ->
                Text(
                    message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                androidx.compose.material3.Button(
                    onClick = { viewModel.checkNow() },
                    enabled = !state.busy,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        if (state.busy) {
                            "Checking…"
                        } else {
                            "Check for pack updates"
                        }
                    )
                }
                if (info?.canRollback == true) {
                    androidx.compose.material3.OutlinedButton(
                        onClick = { viewModel.rollback() },
                        enabled = !state.busy,
                        modifier = Modifier.weight(1f)
                    ) { Text("Roll back") }
                }
            }
            if (info?.canRollback == true) {
                Text(
                    "Roll back returns every pack source to pack " +
                        "v${info.previousVersion}, exactly as it was.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun ProviderPackCard(viewModel: ProviderPackViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val info = state.info
    GlassCard {
        Text(
            "Provider pack",
            style = MaterialTheme.typography.titleMedium,
            color = primaryTextColor()
        )
        Text(
            when {
                info == null ->
                    "New sources arrive between app updates — " +
                        "nothing has been delivered by pack yet."
                info.sourceIds.isEmpty() ->
                    "Pack v${info.version} · ${info.date} — " +
                        "no pack sources yet."
                else ->
                    "${info.sourceIds.size} sources · " +
                        "Updated by pack · ${info.date}"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        state.message?.let { message ->
            Spacer(Modifier.height(4.dp))
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = primaryTextColor()
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            PrimaryPill(
                text = if (state.busy) "Checking…" else "Check for pack updates",
                enabled = !state.busy,
                onClick = { viewModel.checkNow() },
                modifier = Modifier.weight(1f)
            )
            if (info?.canRollback == true) {
                GhostPill(
                    text = "Roll back",
                    enabled = !state.busy,
                    onClick = { viewModel.rollback() },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        if (info?.canRollback == true) {
            Text(
                "Roll back returns every pack source to pack " +
                    "v${info.previousVersion}, exactly as it was.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * 1.9.6: source packs in Install extensions — install a
 * pack from storage, see every installed pack with its
 * sources, roll back, or uninstall (inbuilt sources it
 * updated return to their inbuilt version; library books
 * stay). One M3 card serves both faces, like the store
 * itself.
 */
@Composable
fun SourcePacksCardM3(viewModel: ProviderPackViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    var uninstallTarget by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf<PackInfo?>(null)
    }
    val picker = androidx.activity.compose
        .rememberLauncherForActivityResult(
            androidx.activity.result.contract
                .ActivityResultContracts.OpenDocument()
        ) { uri ->
            if (uri != null) {
                viewModel.installFromStorage(context) {
                    runCatching {
                        context.contentResolver
                            .openInputStream(uri)
                    }.getOrNull()
                }
            }
        }
    androidx.compose.material3.Card(
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        androidx.compose.foundation.layout.Column(
            Modifier.fillMaxWidth().padding(16.dp)
        ) {
            Text(
                "Source packs",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                "New and fixed novel sources arrive as a " +
                    "small pack file — install it from " +
                    "storage, no app update needed.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            androidx.compose.material3.Button(
                onClick = {
                    picker.launch(
                        arrayOf(
                            "application/vnd.android.package-archive",
                            "application/octet-stream",
                            "*/*"
                        )
                    )
                },
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (state.busy) "Working…"
                    else "Install source pack"
                )
            }
            state.message?.let { message ->
                Spacer(Modifier.height(8.dp))
                Text(
                    message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            for (info in state.infos) {
                Spacer(Modifier.height(12.dp))
                Text(
                    if (info.origin == "storage") {
                        "Installed pack · v${info.version} · ${info.date}"
                    } else {
                        "Provider pack · v${info.version} · ${info.date}"
                    },
                    style = MaterialTheme.typography.titleSmall
                )
                if (info.sourceNames.isNotEmpty()) {
                    Text(
                        info.sourceNames.joinToString(", "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme
                            .onSurfaceVariant
                    )
                }
                if (info.outdated) {
                    Text(
                        if (info.outdatedSourceNames
                                .isNotEmpty()
                        ) {
                            "Outdated for this Xreader: " +
                                info.outdatedSourceNames
                                    .joinToString(", ") +
                                " — inbuilt in use for " +
                                "those. Install a newer " +
                                "pack to update them."
                        } else {
                            "Pack outdated — inbuilt " +
                                "sources are in use. " +
                                "Install a newer pack to " +
                                "update them."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Row(
                    horizontalArrangement =
                        Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (info.canRollback) {
                        androidx.compose.material3.OutlinedButton(
                            onClick = {
                                viewModel.rollback(info.packId)
                            },
                            enabled = !state.busy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                "Roll back to v" +
                                    info.previousVersion
                            )
                        }
                    }
                    androidx.compose.material3.OutlinedButton(
                        onClick = { uninstallTarget = info },
                        enabled = !state.busy,
                        modifier = Modifier.weight(1f)
                    ) { Text("Uninstall pack") }
                }
            }
            run {
                Spacer(Modifier.height(10.dp))
                androidx.compose.material3.OutlinedButton(
                    onClick = { viewModel.checkNow() },
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Check for pack updates") }
            }
        }
    }
    uninstallTarget?.let { target ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { uninstallTarget = null },
            title = { Text("Uninstall this source pack?") },
            text = {
                Text(
                    "Sources this pack added will be removed. " +
                        "Inbuilt sources it updated return to " +
                        "their inbuilt version. Your library " +
                        "books, progress and downloaded " +
                        "chapters stay safe."
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        uninstallTarget = null
                        viewModel.uninstallPack(target.packId)
                    }
                ) { Text("Uninstall") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = { uninstallTarget = null }
                ) { Text("Keep") }
            }
        )
    }
}
