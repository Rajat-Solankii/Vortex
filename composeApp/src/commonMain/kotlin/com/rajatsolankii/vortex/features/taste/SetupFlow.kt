package com.rajatsolankii.vortex.features.taste

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rajatsolankii.vortex.core.ui.NuvioPrimaryButton
import com.rajatsolankii.vortex.core.ui.PlatformBackHandler
import com.rajatsolankii.vortex.core.ui.nuvio
import com.rajatsolankii.vortex.core.ui.platformExitApp
import com.rajatsolankii.vortex.features.player.AvailableLanguageOptions
import com.rajatsolankii.vortex.features.player.PlayerSettingsRepository
import com.rajatsolankii.vortex.features.player.SubtitleLanguageOption
import com.rajatsolankii.vortex.features.settings.AppLanguage
import com.rajatsolankii.vortex.features.settings.ThemeSettingsRepository
import com.rajatsolankii.vortex.generated.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private enum class SetupStep { Terms, Language, Subtitles, Done }

/**
 * First-run flow shown over the app: Terms, app language, subtitle language, "You're all set",
 * then (per profile) Pick your taste. Calls [onFinished] when nothing is left to ask.
 */
@Composable
fun SetupFlowOverlay(
    needsSetup: Boolean,
    needsTaste: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.nuvio.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.55f to Color.Transparent,
                    1f to colors.accent.copy(alpha = 0.10f),
                ),
            ),
    ) {
        when {
            needsSetup -> SetupWizard(onFinished = TasteRepository::completeSetup)
            needsTaste -> TastePickerScreen(
                mode = TastePickerMode.Onboarding,
                onDone = {
                    TasteRepository.completeTaste()
                    refreshHomeForTaste()
                },
            )
        }
    }
}

@Composable
private fun SetupWizard(onFinished: () -> Unit) {
    var stepIndex by rememberSaveable {
        mutableIntStateOf(if (TasteRepository.needsTermsAcceptance) 0 else 1)
    }
    val step = SetupStep.entries[stepIndex]
    PlatformBackHandler(enabled = stepIndex > 1) { stepIndex -= 1 }

    AnimatedContent(
        targetState = step,
        transitionSpec = {
            val forward = targetState.ordinal > initialState.ordinal
            (slideInHorizontally(tween(320)) { if (forward) it / 4 else -it / 4 } + fadeIn(tween(320)))
                .togetherWith(slideOutHorizontally(tween(240)) { if (forward) -it / 4 else it / 4 } + fadeOut(tween(200)))
        },
        label = "setup_step",
    ) { current ->
        when (current) {
            SetupStep.Terms -> TermsStep(
                onAccept = {
                    TasteRepository.acceptTerms()
                    stepIndex = SetupStep.Language.ordinal
                },
                onDecline = ::platformExitApp,
            )
            SetupStep.Language -> WizardStepScaffold(
                stepNumber = 1,
                icon = Icons.Rounded.Language,
                title = stringResource(Res.string.setup_language_title),
                subtitle = stringResource(Res.string.setup_language_subtitle),
                onBack = null,
                onContinue = { stepIndex = SetupStep.Subtitles.ordinal },
            ) { AppLanguageOptions() }
            SetupStep.Subtitles -> WizardStepScaffold(
                stepNumber = 2,
                icon = Icons.Rounded.Subtitles,
                title = stringResource(Res.string.setup_subtitles_title),
                subtitle = stringResource(Res.string.setup_subtitles_subtitle),
                onBack = { stepIndex = SetupStep.Language.ordinal },
                onContinue = { stepIndex = SetupStep.Done.ordinal },
            ) { SubtitleLanguageOptions() }
            SetupStep.Done -> WizardStepScaffold(
                stepNumber = 3,
                icon = null,
                title = null,
                subtitle = null,
                onBack = { stepIndex = SetupStep.Subtitles.ordinal },
                continueLabel = stringResource(Res.string.setup_get_started),
                onContinue = onFinished,
            ) { AllSetContent() }
        }
    }
}

// ---- Terms --------------------------------------------------------------------------------

@Composable
private fun TermsStep(onAccept: () -> Unit, onDecline: () -> Unit) {
    val colors = MaterialTheme.nuvio.colors
    var agreed by rememberSaveable { mutableStateOf(false) }
    val sections = listOf(
        Res.string.setup_terms_body_heading_1 to Res.string.setup_terms_body_1,
        Res.string.setup_terms_body_heading_2 to Res.string.setup_terms_body_2,
        Res.string.setup_terms_body_heading_3 to Res.string.setup_terms_body_3,
        Res.string.setup_terms_body_heading_4 to Res.string.setup_terms_body_4,
        Res.string.setup_terms_body_heading_5 to Res.string.setup_terms_body_5,
    )
    Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(32.dp))
            Icon(
                imageVector = Icons.Rounded.Gavel,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(48.dp),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(Res.string.setup_terms_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(Res.string.setup_terms_subtitle),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            sections.forEach { (heading, body) ->
                Text(
                    text = stringResource(heading),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(18.dp))
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surfaceElevated)
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { agreed = !agreed }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = agreed,
                    onCheckedChange = { agreed = it },
                    colors = CheckboxDefaults.colors(
                        checkedColor = colors.accent,
                        checkmarkColor = colors.onAccent,
                        uncheckedColor = colors.textMuted,
                    ),
                )
                Text(
                    text = stringResource(Res.string.setup_terms_checkbox),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.textPrimary,
                )
            }
            Spacer(Modifier.height(8.dp))
            NuvioPrimaryButton(
                text = stringResource(Res.string.setup_terms_accept),
                enabled = agreed,
                onClick = onAccept,
            )
            TextButton(onClick = onDecline, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(Res.string.setup_terms_decline),
                    color = colors.textMuted,
                    style = MaterialTheme.typography.titleSmall,
                )
            }
        }
    }
}

// ---- Wizard scaffold ----------------------------------------------------------------------

private const val WIZARD_STEP_COUNT = 3

@Composable
private fun WizardStepScaffold(
    stepNumber: Int,
    icon: ImageVector?,
    title: String?,
    subtitle: String?,
    onBack: (() -> Unit)?,
    onContinue: () -> Unit,
    continueLabel: String = stringResource(Res.string.action_continue),
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.nuvio.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            repeat(WIZARD_STEP_COUNT) { index ->
                val active = index < stepNumber
                val barColor by animateColorAsState(
                    if (active) colors.accent else colors.borderSubtle,
                    label = "setup_progress",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(barColor),
                )
            }
        }
        if (icon != null && title != null) {
            Spacer(Modifier.height(36.dp))
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(30.dp))
            }
            Spacer(Modifier.height(20.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = colors.textPrimary,
            )
            subtitle?.let {
                Spacer(Modifier.height(8.dp))
                Text(text = it, style = MaterialTheme.typography.bodyLarge, color = colors.textSecondary)
            }
            Spacer(Modifier.height(20.dp))
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) { content() }
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                TextButton(onClick = onBack) {
                    Text(
                        text = stringResource(Res.string.action_back),
                        color = colors.textSecondary,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            NuvioPrimaryButton(
                text = continueLabel,
                onClick = onContinue,
                modifier = Modifier.widthIn(max = 200.dp),
            )
        }
    }
}

@Composable
private fun SelectableOptionCard(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.nuvio.colors
    val border by animateColorAsState(if (selected) colors.accent else colors.borderSubtle, label = "option_border")
    val background by animateColorAsState(
        if (selected) colors.accent.copy(alpha = 0.14f) else colors.surfaceCard,
        label = "option_background",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(background)
            .border(1.5.dp, border, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) colors.textPrimary else colors.textSecondary,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Box(
                modifier = Modifier.size(26.dp).clip(CircleShape).background(colors.accent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun AppLanguageOptions() {
    val selected by remember {
        ThemeSettingsRepository.ensureLoaded()
        ThemeSettingsRepository.selectedAppLanguage
    }.collectAsStateWithLifecycle()
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 8.dp),
    ) {
        items(AppLanguage.entries, key = { it.code }) { language ->
            SelectableOptionCard(
                label = stringResource(language.labelRes),
                selected = language == selected,
                onClick = { ThemeSettingsRepository.setAppLanguage(language) },
            )
        }
    }
}

private val COMMON_SUBTITLE_LANGUAGES = listOf("en", "hi", "es", "fr", "de", "ar", "pt", "it", "ja", "ko", "ta", "te", "ru", "tr")

private data class SubtitleChoice(val code: String, val label: StringResource)

@Composable
private fun SubtitleLanguageOptions() {
    val settings by remember {
        PlayerSettingsRepository.ensureLoaded()
        PlayerSettingsRepository.uiState
    }.collectAsStateWithLifecycle()
    val choices = remember {
        listOf(
            SubtitleChoice(SubtitleLanguageOption.NONE, Res.string.settings_playback_option_none),
            SubtitleChoice(SubtitleLanguageOption.DEVICE, Res.string.settings_playback_option_device_language),
        ) + AvailableLanguageOptions
            .sortedBy { option -> COMMON_SUBTITLE_LANGUAGES.indexOf(option.code).let { if (it < 0) Int.MAX_VALUE else it } }
            .map { SubtitleChoice(it.code, it.labelRes) }
    }
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 8.dp),
    ) {
        items(choices, key = { it.code }) { choice ->
            SelectableOptionCard(
                label = stringResource(choice.label),
                selected = choice.code.equals(settings.preferredSubtitleLanguage, ignoreCase = true),
                onClick = { PlayerSettingsRepository.setPreferredSubtitleLanguage(choice.code) },
            )
        }
    }
}

@Composable
private fun AllSetContent() {
    val colors = MaterialTheme.nuvio.colors
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(120.dp)
                .clip(CircleShape)
                .background(colors.accent.copy(alpha = 0.14f))
                .border(2.dp, colors.accent.copy(alpha = 0.45f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.accent, modifier = Modifier.size(64.dp))
        }
        Spacer(Modifier.height(28.dp))
        Text(
            text = stringResource(Res.string.setup_done_title),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.ExtraBold,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(Res.string.setup_done_subtitle),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}
