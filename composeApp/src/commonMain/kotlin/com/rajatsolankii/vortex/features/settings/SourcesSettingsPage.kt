package com.rajatsolankii.vortex.features.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rajatsolankii.vortex.core.ui.nuvio
import com.rajatsolankii.vortex.features.addons.PenguPlaySource
import com.rajatsolankii.vortex.features.tmdb.DirectTmdbApi
import com.rajatsolankii.vortex.features.tmdb.TmdbSettingsRepository
import com.rajatsolankii.vortex.generated.resources.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** Settings → Sources: Vortex's built-in servers, plus PenguPlay, off until a link is added. */
internal fun LazyListScope.sourcesSettingsContent(isTablet: Boolean) {
    item(key = "sources_content_filter") {
        val hideAdult by remember {
            ContentFilterSettings.ensureLoaded()
            ContentFilterSettings.hideAdultContent
        }.collectAsStateWithLifecycle()
        SettingsSection(title = "Content filter", isTablet = isTablet) {
            SettingsGroup(isTablet = isTablet) {
                SettingsSwitchRow(
                    title = "Hide adult content",
                    description = "Hide 18+ anime and manga from Home, Search, Pick, and Calendar.",
                    checked = hideAdult,
                    isTablet = isTablet,
                    onCheckedChange = ContentFilterSettings::setHideAdultContent,
                )
            }
        }
    }
    item(key = "sources_tmdb_key") {
        val colors = MaterialTheme.nuvio.colors
        val tmdbState by remember {
            TmdbSettingsRepository.ensureLoaded()
            TmdbSettingsRepository.uiState
        }.collectAsStateWithLifecycle()
        val hasKey = tmdbState.apiKey.isNotBlank()
        var keyInput by rememberSaveable { mutableStateOf("") }
        var checking by remember { mutableStateOf(false) }
        var statusMsg by remember { mutableStateOf<String?>(null) }
        var isError by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val uriHandler = LocalUriHandler.current

        SettingsSection(title = "TMDB API (Providers & Genres)", isTablet = isTablet) {
            SettingsGroup(isTablet = isTablet) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = if (hasKey) {
                            "TMDB API key saved. Streaming provider hubs and genre discovery now pull live results directly from TMDB (no Vortex API)."
                        } else {
                            "Add your free TMDB API key (v3 key or v4 Read Access Token) to unlock full live results for Netflix, Apple TV+, Prime Video, Paramount+, Disney+, Max, Hulu, and richer genre-based discovery."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                    )
                    if (!hasKey) {
                        SettingsSecretTextField(
                            value = keyInput,
                            onValueChange = {
                                keyInput = it
                                statusMsg = null
                                isError = false
                            },
                            label = "TMDB API key or Read Access Token",
                            isError = isError,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    statusMsg?.let { msg ->
                        Text(
                            text = msg,
                            color = if (isError) colors.danger else colors.accent,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { uriHandler.openUri(DirectTmdbApi.API_KEY_SITE_URL) }) {
                            Text("Get TMDB API key", color = colors.accent)
                        }
                        if (hasKey) {
                            TextButton(
                                onClick = {
                                    TmdbSettingsRepository.setApiKey("")
                                    keyInput = ""
                                    statusMsg = "Removed. Using Cinemeta v3 fallback."
                                    isError = false
                                },
                            ) {
                                Text("Remove key", color = colors.danger)
                            }
                        } else {
                            TextButton(
                                enabled = !checking && keyInput.trim().isNotEmpty(),
                                onClick = {
                                    val candidate = keyInput.trim()
                                    checking = true
                                    statusMsg = "Checking key with TMDB…"
                                    isError = false
                                    scope.launch {
                                        val ok = DirectTmdbApi.verifyApiKey(candidate)
                                        checking = false
                                        if (ok) {
                                            TmdbSettingsRepository.setApiKey(candidate)
                                            keyInput = ""
                                            statusMsg = "Saved — live TMDB providers & genres enabled."
                                            isError = false
                                        } else {
                                            statusMsg = "Invalid TMDB key or couldn't reach api.themoviedb.org."
                                            isError = true
                                        }
                                    }
                                },
                            ) {
                                Text(if (checking) "Checking…" else "Save key", color = colors.accent)
                            }
                        }
                    }
                }
            }
        }
    }
    item(key = "sources_vortex") {
        SettingsSection(title = stringResource(Res.string.settings_sources_title), isTablet = isTablet) {
            SettingsGroup(isTablet = isTablet) {
                SettingsSwitchRow(
                    title = stringResource(Res.string.sources_vortex_title),
                    description = stringResource(Res.string.sources_vortex_description),
                    checked = true,
                    enabled = false,
                    isTablet = isTablet,
                    onCheckedChange = {},
                )
            }
        }
    }
    item(key = "sources_pengu") {
        val colors = MaterialTheme.nuvio.colors
        val state by remember {
            PenguPlaySource.ensureLoaded()
            PenguPlaySource.state
        }.collectAsStateWithLifecycle()
        var link by rememberSaveable { mutableStateOf("") }
        var invalid by remember { mutableStateOf(false) }
        SettingsSection(title = PenguPlaySource.NAME, isTablet = isTablet) {
            SettingsGroup(isTablet = isTablet) {
                SettingsSwitchRow(
                    title = PenguPlaySource.NAME,
                    description = stringResource(
                        when {
                            !state.isConfigured -> Res.string.sources_pengu_disabled
                            state.enabled -> Res.string.sources_pengu_enabled
                            else -> Res.string.sources_pengu_off
                        },
                    ),
                    checked = state.enabled,
                    enabled = state.isConfigured,
                    isTablet = isTablet,
                    onCheckedChange = PenguPlaySource::setEnabled,
                )
                SettingsGroupDivider(isTablet = isTablet)
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(if (state.isConfigured) Res.string.sources_pengu_saved else Res.string.sources_pengu_help),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                    )
                    if (!state.isConfigured) {
                        SettingsSecretTextField(
                            value = link,
                            onValueChange = {
                                link = it
                                invalid = false
                            },
                            label = stringResource(Res.string.sources_pengu_link_label),
                            isError = invalid,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (invalid) {
                            Text(
                                stringResource(Res.string.sources_pengu_invalid),
                                color = colors.danger,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val uriHandler = LocalUriHandler.current
                        TextButton(onClick = { uriHandler.openUri(PenguPlaySource.WEBSITE_URL) }) {
                            Text(stringResource(Res.string.sources_pengu_open_site), color = colors.accent)
                        }
                        if (state.isConfigured) {
                            TextButton(onClick = PenguPlaySource::removeLink) {
                                Text(stringResource(Res.string.sources_pengu_remove), color = colors.danger)
                            }
                        } else {
                            TextButton(
                                enabled = link.isNotBlank(),
                                onClick = {
                                    if (PenguPlaySource.saveLink(link)) link = "" else invalid = true
                                },
                            ) {
                                Text(stringResource(Res.string.sources_pengu_save), color = colors.accent)
                            }
                        }
                    }
                }
            }
        }
    }
}
