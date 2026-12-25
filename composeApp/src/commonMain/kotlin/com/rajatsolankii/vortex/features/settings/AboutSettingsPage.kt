package com.rajatsolankii.vortex.features.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.rajatsolankii.vortex.generated.resources.Res
import com.rajatsolankii.vortex.generated.resources.about_licenses_attributions_subtitle
import com.rajatsolankii.vortex.generated.resources.about_telegram_description
import com.rajatsolankii.vortex.generated.resources.about_telegram_title
import com.rajatsolankii.vortex.generated.resources.about_website_description
import com.rajatsolankii.vortex.generated.resources.about_website_title
import com.rajatsolankii.vortex.generated.resources.about_supporters_contributors_subtitle
import com.rajatsolankii.vortex.generated.resources.compose_about_made_with
import com.rajatsolankii.vortex.generated.resources.compose_settings_page_licenses_attributions
import com.rajatsolankii.vortex.generated.resources.compose_settings_page_privacy_policy
import com.rajatsolankii.vortex.generated.resources.compose_settings_page_supporters_contributors
import com.rajatsolankii.vortex.generated.resources.compose_settings_root_about_section
import com.rajatsolankii.vortex.generated.resources.compose_settings_root_check_updates_description
import com.rajatsolankii.vortex.generated.resources.compose_settings_root_check_updates_title
import com.rajatsolankii.vortex.generated.resources.compose_settings_root_privacy_policy_description
import com.rajatsolankii.vortex.generated.resources.updates_debug_test_description
import com.rajatsolankii.vortex.generated.resources.updates_debug_test_title
import org.jetbrains.compose.resources.stringResource

private const val PRIVACY_POLICY_URL = "https://watchvortex.me/privacy"
private const val WEBSITE_URL = "https://watchvortex.me"
private const val TELEGRAM_URL = "https://t.me/+XQN5ZxOT5vVkYzdl"
private const val INTRODB_URL = "https://introdb.app/"
private const val THEINTRODB_URL = "https://theintrodb.org/"

internal fun LazyListScope.aboutSettingsContent(
    isTablet: Boolean,
    onSupportersContributorsClick: () -> Unit,
    onLicensesAttributionsClick: () -> Unit,
    onCheckForUpdatesClick: (() -> Unit)?,
    onTestUpdateBannerClick: (() -> Unit)?,
    showSupportersContributorsPage: Boolean,
) {
    item {
        val uriHandler = LocalUriHandler.current
        SettingsSection(
            title = stringResource(Res.string.compose_settings_root_about_section),
            isTablet = isTablet,
        ) {
            SettingsGroup(isTablet = isTablet) {
                SettingsNavigationRow(
                    title = stringResource(Res.string.about_website_title),
                    description = stringResource(Res.string.about_website_description),
                    icon = Icons.Rounded.Language,
                    isTablet = isTablet,
                    onClick = { uriHandler.openUri(WEBSITE_URL) },
                )
                SettingsGroupDivider(isTablet = isTablet)
                SettingsNavigationRow(
                    title = stringResource(Res.string.about_telegram_title),
                    description = stringResource(Res.string.about_telegram_description),
                    icon = Icons.AutoMirrored.Rounded.Send,
                    isTablet = isTablet,
                    onClick = { uriHandler.openUri(TELEGRAM_URL) },
                )
                SettingsGroupDivider(isTablet = isTablet)
                if (showSupportersContributorsPage) {
                    SettingsNavigationRow(
                        title = stringResource(Res.string.compose_settings_page_supporters_contributors),
                        description = stringResource(Res.string.about_supporters_contributors_subtitle),
                        icon = SettingsPage.SupportersContributors.icon,
                        isTablet = isTablet,
                        onClick = onSupportersContributorsClick,
                    )
                    SettingsGroupDivider(isTablet = isTablet)
                }
                SettingsNavigationRow(
                    title = stringResource(Res.string.compose_settings_page_privacy_policy),
                    description = stringResource(Res.string.compose_settings_root_privacy_policy_description),
                    icon = Icons.Rounded.Policy,
                    isTablet = isTablet,
                    onClick = { uriHandler.openUri(PRIVACY_POLICY_URL) },
                )
                SettingsGroupDivider(isTablet = isTablet)
                SettingsNavigationRow(
                    title = stringResource(Res.string.compose_settings_page_licenses_attributions),
                    description = stringResource(Res.string.about_licenses_attributions_subtitle),
                    icon = SettingsPage.LicensesAttributions.icon,
                    isTablet = isTablet,
                    onClick = onLicensesAttributionsClick,
                )
                SettingsGroupDivider(isTablet = isTablet)
                SettingsNavigationRow(
                    title = "IntroDB",
                    description = "Skip intro, recap & credits timestamps (introdb.app)",
                    icon = Icons.Rounded.FastForward,
                    isTablet = isTablet,
                    onClick = { uriHandler.openUri(INTRODB_URL) },
                )
                SettingsGroupDivider(isTablet = isTablet)
                SettingsNavigationRow(
                    title = "TheIntroDB",
                    description = "Skip intro, recap & credits timestamps (theintrodb.org)",
                    icon = Icons.Rounded.FastForward,
                    isTablet = isTablet,
                    onClick = { uriHandler.openUri(THEINTRODB_URL) },
                )
                if (onCheckForUpdatesClick != null) {
                    SettingsGroupDivider(isTablet = isTablet)
                    UpdateChannelSettingsRow(isTablet = isTablet)
                    SettingsGroupDivider(isTablet = isTablet)
                    SettingsNavigationRow(
                        title = stringResource(Res.string.compose_settings_root_check_updates_title),
                        description = stringResource(Res.string.compose_settings_root_check_updates_description),
                        icon = SettingsSearchTarget.CheckForUpdates.icon,
                        isTablet = isTablet,
                        onClick = onCheckForUpdatesClick,
                    )
                }
                if (onTestUpdateBannerClick != null) {
                    SettingsGroupDivider(isTablet = isTablet)
                    SettingsNavigationRow(
                        title = stringResource(Res.string.updates_debug_test_title),
                        description = stringResource(Res.string.updates_debug_test_description),
                        icon = Icons.Default.BugReport,
                        isTablet = isTablet,
                        onClick = onTestUpdateBannerClick,
                    )
                }
            }
        }
    }
    settingsFooterContent(isTablet)
}

internal fun LazyListScope.settingsFooterContent(isTablet: Boolean) {
    item {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = if (isTablet) 20.dp else 16.dp),
        ) {
            MemberBrandWordmark(
                height = if (isTablet) 30.dp else 26.dp,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            androidx.compose.foundation.layout.Spacer(
                modifier = Modifier.height(if (isTablet) 10.dp else 8.dp),
            )
            Text(
                text = stringResource(Res.string.compose_about_made_with),
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
