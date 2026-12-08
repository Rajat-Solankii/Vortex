package com.rajatsolankii.vortex.features.profiles

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rajatsolankii.vortex.core.ui.DialogSurface
import com.rajatsolankii.vortex.core.ui.NuvioInputField
import com.rajatsolankii.vortex.core.ui.NuvioPrimaryButton
import com.rajatsolankii.vortex.generated.resources.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

private const val CUSTOM_QUESTION = "Write my own question"
private const val PIN_MISMATCH = "PINs didn't match. Enter the new PIN again."

private enum class PinSetupStep { Current, New, Confirm, Security }

/**
 * Set or change a profile PIN: (current PIN) -> new PIN -> confirm -> security question.
 * Nothing is saved until the security question step, so backing out leaves the old PIN intact.
 */
@Composable
fun PinSetupDialog(
    profileIndex: Int,
    hasExistingPin: Boolean,
    onDone: () -> Unit,
    onDismiss: () -> Unit,
) {
    var step by remember { mutableStateOf(if (hasExistingPin) PinSetupStep.Current else PinSetupStep.New) }
    var currentPin by remember { mutableStateOf<String?>(null) }
    var newPin by remember { mutableStateOf("") }
    var newPinError by remember { mutableStateOf<String?>(null) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    when (step) {
        PinSetupStep.Current -> PinEntryDialog(
            title = stringResource(Res.string.profile_enter_current_pin),
            profileName = "Confirm it's you before changing the PIN",
            onVerify = { pin -> ProfileRepository.verifyPin(profileIndex, pin) },
            onVerified = { pin ->
                currentPin = pin
                step = PinSetupStep.New
            },
            onDismiss = onDismiss,
        )

        PinSetupStep.New -> PinEntryDialog(
            title = stringResource(Res.string.profile_enter_new_pin),
            profileName = "Choose a 4-digit PIN",
            initialError = newPinError,
            onVerify = { PinVerifyResult(unlocked = true) },
            onVerified = { pin ->
                newPin = pin
                newPinError = null
                step = PinSetupStep.Confirm
            },
            onDismiss = onDismiss,
        )

        PinSetupStep.Confirm -> PinEntryDialog(
            title = "Confirm new PIN",
            profileName = "Enter the same PIN again",
            onVerify = { pin ->
                if (pin == newPin) {
                    PinVerifyResult(unlocked = true)
                } else {
                    newPinError = PIN_MISMATCH
                    step = PinSetupStep.New
                    PinVerifyResult(unlocked = false, message = PIN_MISMATCH)
                }
            },
            onVerified = { step = PinSetupStep.Security },
            onDismiss = onDismiss,
        )

        PinSetupStep.Security -> PinSecurityQuestionDialog(
            initialQuestion = ProfileRepository.pinSecurityQuestion(profileIndex),
            isSaving = isSaving,
            error = saveError,
            onSave = { question, answer ->
                isSaving = true
                saveError = null
                scope.launch {
                    val result = ProfileRepository.setPin(
                        profileIndex = profileIndex,
                        pin = newPin,
                        currentPin = currentPin,
                    )
                    if (result.unlocked) {
                        ProfileRepository.savePinSecurityQuestion(profileIndex, question, answer, newPin)
                        isSaving = false
                        onDone()
                    } else {
                        isSaving = false
                        saveError = result.message ?: "Couldn't set PIN. Try again."
                    }
                }
            },
            onDismiss = onDismiss,
        )
    }
}

/** Pick a preset question (or write one) and its answer; used to reset a forgotten PIN. */
@Composable
internal fun PinSecurityQuestionDialog(
    initialQuestion: String?,
    isSaving: Boolean,
    error: String?,
    onSave: (question: String, answer: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val initialIsPreset = initialQuestion == null || initialQuestion in PROFILE_PIN_SECURITY_QUESTIONS
    var selected by remember {
        mutableStateOf(
            when {
                initialQuestion == null -> PROFILE_PIN_SECURITY_QUESTIONS.first()
                initialIsPreset -> initialQuestion
                else -> CUSTOM_QUESTION
            },
        )
    }
    var customQuestion by remember { mutableStateOf(if (initialIsPreset) "" else initialQuestion.orEmpty()) }
    var answer by remember { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }

    val question = if (selected == CUSTOM_QUESTION) customQuestion.trim() else selected
    val canSave = question.length >= 5 && normalizeSecurityAnswer(answer).length >= 2 && !isSaving

    DialogSurface(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = "Security question",
        message = "If you forget this PIN, answering this question lets you reset it on this device.",
    ) {
        Box {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                    .clickable { menuOpen = true }
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = selected,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(Icons.Rounded.ArrowDropDown, contentDescription = "Choose question")
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                (PROFILE_PIN_SECURITY_QUESTIONS + CUSTOM_QUESTION).forEach { option ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = option,
                                fontWeight = if (option == selected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        },
                        onClick = {
                            selected = option
                            menuOpen = false
                        },
                    )
                }
            }
        }
        if (selected == CUSTOM_QUESTION) {
            NuvioInputField(
                value = customQuestion,
                onValueChange = { customQuestion = it.take(120) },
                placeholder = "Your question",
            )
        }
        NuvioInputField(
            value = answer,
            onValueChange = { answer = it.take(80) },
            placeholder = "Answer (not case-sensitive)",
        )
        if (error != null) {
            Text(text = error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onDismiss, enabled = !isSaving) { Text(stringResource(Res.string.action_cancel)) }
            NuvioPrimaryButton(
                text = if (isSaving) stringResource(Res.string.profile_saving) else "Save PIN",
                enabled = canSave,
                modifier = Modifier.weight(1f),
                onClick = { onSave(question, answer) },
            )
        }
    }
}

private enum class ForgotPinStep { Answer, NewPin, ConfirmPin, Password }

/**
 * Forgot-PIN flow: answer the security question, then choose a new PIN. Signed-in accounts can
 * also remove the PIN with their account password (works even without a question on this device).
 */
@Composable
fun ForgotPinDialog(
    profile: NuvioProfile,
    onDismiss: () -> Unit,
    onReset: () -> Unit,
) {
    val question = remember(profile.profileIndex) { ProfileRepository.pinSecurityQuestion(profile.profileIndex) }
    val canUsePassword = ProfileRepository.canResetPinWithAccountPassword
    var step by remember { mutableStateOf(if (question == null && canUsePassword) ForgotPinStep.Password else ForgotPinStep.Answer) }
    var answer by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var newPinError by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var password by remember { mutableStateOf("") }
    var isWorking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    when (step) {
        ForgotPinStep.Answer -> DialogSurface(
            onDismissRequest = onDismiss,
            title = stringResource(Res.string.pin_forgot),
            message = if (question != null) {
                "Answer your security question to set a new PIN for ${profile.name}."
            } else {
                "No security question was set for ${profile.name} on this device, so the PIN can't be reset here. " +
                    "Set one next time from Edit Profile → Security."
            },
        ) {
            if (question != null) {
                Text(
                    text = question,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
                NuvioInputField(
                    value = answer,
                    onValueChange = {
                        answer = it.take(80)
                        error = null
                    },
                    placeholder = "Your answer",
                )
            }
            if (error != null) {
                Text(text = error!!, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
            if (canUsePassword) {
                TextButton(onClick = {
                    error = null
                    step = ForgotPinStep.Password
                }) { Text("Use account password instead") }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) }
                if (question != null) {
                    NuvioPrimaryButton(
                        text = "Continue",
                        enabled = normalizeSecurityAnswer(answer).isNotEmpty(),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (ProfileRepository.recoverPinWithSecurityAnswer(profile.profileIndex, answer) != null) {
                                error = null
                                step = ForgotPinStep.NewPin
                            } else {
                                error = "That answer doesn't match. Try again."
                            }
                        },
                    )
                }
            }
        }

        ForgotPinStep.NewPin -> PinEntryDialog(
            title = stringResource(Res.string.profile_enter_new_pin),
            profileName = "Choose a new 4-digit PIN for ${profile.name}",
            initialError = newPinError,
            onVerify = { PinVerifyResult(unlocked = true) },
            onVerified = { pin ->
                newPin = pin
                newPinError = null
                step = ForgotPinStep.ConfirmPin
            },
            onDismiss = onDismiss,
        )

        ForgotPinStep.ConfirmPin -> PinEntryDialog(
            title = "Confirm new PIN",
            profileName = "Enter the same PIN again",
            onVerify = { pin ->
                if (pin != newPin) {
                    newPinError = PIN_MISMATCH
                    step = ForgotPinStep.NewPin
                    PinVerifyResult(unlocked = false, message = PIN_MISMATCH)
                } else {
                    ProfileRepository.resetPinWithSecurityAnswer(profile.profileIndex, answer, newPin)
                }
            },
            onVerified = { onReset() },
            onDismiss = onDismiss,
        )

        ForgotPinStep.Password -> DialogSurface(
            onDismissRequest = { if (!isWorking) onDismiss() },
            title = "Remove PIN with password",
            message = "Enter your account password to remove the PIN from ${profile.name}. You can set a new PIN afterwards in Edit Profile.",
        ) {
            OutlinedTextField(
                value = password,
                onValueChange = {
                    password = it
                    error = null
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("Account password") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            )
            if (error != null) {
                Text(text = error!!, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
            if (question != null) {
                TextButton(onClick = {
                    error = null
                    step = ForgotPinStep.Answer
                }) { Text("Answer security question instead") }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss, enabled = !isWorking) { Text(stringResource(Res.string.action_cancel)) }
                NuvioPrimaryButton(
                    text = if (isWorking) "Removing…" else "Remove PIN",
                    enabled = password.isNotEmpty() && !isWorking,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        isWorking = true
                        scope.launch {
                            val result = ProfileRepository.clearPinWithPassword(profile.profileIndex, password)
                            isWorking = false
                            if (result.unlocked) onReset() else error = result.message
                        }
                    },
                )
            }
        }
    }
}
