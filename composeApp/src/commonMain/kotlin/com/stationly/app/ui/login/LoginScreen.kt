package com.stationly.app.ui.login

import com.stationly.app.resources.Res
import com.stationly.app.resources.stationly_logo
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.stationly.app.testing.TestTags
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.stationly.app.ui.common.StationlySpinner
import com.stationly.app.ui.common.AppleLogo
import com.stationly.app.ui.common.GoogleGLogo
import com.stationly.app.ui.common.LocalOpenUrl
import com.stationly.app.ui.common.ServiceUnavailableScreen
import com.stationly.app.ui.theme.LocalThemeTokens
import com.stationly.app.ui.theme.isDarkTheme
import com.stationly.core.config.AppConfig
import com.stationly.core.model.sdui.SduiAppComponent
import com.stationly.core.model.sdui.SduiCondition
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Compose-Multiplatform (iOS) port of the redesigned Android LoginScreen.
 *
 * Faithful to the Android visual design (landing with Google-first + "other
 * ways" expander + brand lockup + feature bullets + live pill; SDUI-driven
 * form; reset-confirm; authenticating overlay; theme-aware palette), adapted to
 * the iOS plumbing already in [LoginViewModel]:
 *   - Google sign-in goes through onGoogleSignIn / onGoogleSignInInteractive
 *     (Firebase via the Swift AuthBridge) — NOT Android's activity-result API.
 *   - Brand logo + Google glyph are drawn (no R.drawable on iOS yet); swap in
 *     composeResources assets in a later pass.
 *   - "Open email app" uses LocalOpenUrl("message://") instead of an Intent.
 *
 * The form is SDUI-driven from uiState.layout.components, the same backend
 * templates Android uses.
 */
private fun SduiCondition.isSatisfied(inputs: Map<String, String>): Boolean {
    val v = inputs[dependsOn]?.trim() ?: ""
    return when (operator) {
        "not_empty" -> v.isNotEmpty()
        "empty"     -> v.isEmpty()
        "equals"    -> v == value
        else        -> true
    }
}

// ── Theme-aware palette (reads MaterialTheme.colorScheme so AppTheme flips all) ──
private val Amber     @Composable get() = MaterialTheme.colorScheme.primary
private val AmberDark @Composable get() = MaterialTheme.colorScheme.onPrimary
private val AmberDim  @Composable get() = MaterialTheme.colorScheme.primary.copy(alpha = 0.50f)
private val BgColor   @Composable get() = MaterialTheme.colorScheme.background
private val White80   @Composable get() = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.80f)
private val White50   @Composable get() = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.50f)
private val White20   @Composable get() = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.20f)
private val White10   @Composable get() = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.10f)

@Composable
private fun SubtleBackground() {
    val amber = Amber
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(amber.copy(alpha = 0.06f), Color.Transparent),
                    radius = 900f
                )
            )
    )
}

// ── Brand mark: the real logo PNG once composeResources are bundled; amber
// disc fallback keeps the landing render crash-proof on a stale build. ────────
@Composable
private fun StationlyLogo(sizeDp: Int) {
    if (com.stationly.app.platform.composeResourcesBundled) {
        androidx.compose.foundation.Image(
            painter = org.jetbrains.compose.resources.painterResource(Res.drawable.stationly_logo),
            contentDescription = "Stationly",
            modifier = Modifier.size(sizeDp.dp)
        )
    } else {
        Box(
            modifier = Modifier.size(sizeDp.dp).background(Amber, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text("S", color = AmberDark, fontWeight = FontWeight.Black, fontSize = (sizeDp * 0.45f).sp)
        }
    }
}

// ── Shared components ──────────────────────────────────────────────────────────
@Composable
private fun PrimaryButton(text: String, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().height(54.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Amber, contentColor = AmberDark,
            disabledContainerColor = Amber.copy(0.35f), disabledContentColor = AmberDark.copy(0.50f)
        )
    ) { Text(text, fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 0.3.sp) }
}

// ── Social sign-in buttons ──────────────────────────────────────────────────
// The brand glyphs (real 4-colour Google "G", Apple logo) live in
// `ui/common/BrandGlyphs.kt` so they're reusable and defined once.

/**
 * Shared full-width social-button scaffold (logo slot + label), so the
 * brand-specific buttons below don't duplicate the `Button` + `Row` geometry.
 * [leading] receives the resolved content colour, so a tintable glyph (Apple)
 * can match the label while a fixed-colour glyph (Google "G") just ignores it.
 */
@Composable
private fun SocialSignInButton(
    label: String,
    container: Color,
    content: Color,
    onClick: () -> Unit,
    height: Dp = 54.dp,
    elevation: Dp = 0.dp,
    border: androidx.compose.foundation.BorderStroke? = null,
    labelWeight: FontWeight = FontWeight.SemiBold,
    labelSize: TextUnit = 15.sp,
    testTag: String,
    leading: @Composable (content: Color) -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = Modifier.testTag(testTag).fillMaxWidth().height(height),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = content),
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = elevation,
            pressedElevation = (elevation - 2.dp).coerceAtLeast(0.dp),
        ),
        border = border,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            leading(content)
            Spacer(Modifier.width(10.dp))
            Text(label, fontWeight = labelWeight, fontSize = labelSize)
        }
    }
}

/**
 * PRIMARY action. Apple HIG: white button on dark backgrounds, black on light —
 * i.e. always the MAXIMUM-contrast button against the canvas, so it reads as
 * primary in both themes (a black button blended into the near-black canvas and
 * read as secondary). Taller + bold + a lift shadow reinforce the primacy.
 */
@Composable
private fun AppleButton(label: String, onClick: () -> Unit) {
    val isDark = isDarkTheme()
    SocialSignInButton(
        testTag = TestTags.Login.APPLE,
        label = label,
        container = if (isDark) Color.White else Color.Black,
        content = if (isDark) Color.Black else Color.White,
        onClick = onClick,
        height = 56.dp,
        elevation = 3.dp,
        labelWeight = FontWeight.Bold,
        labelSize = 16.sp,
    ) { content ->
        // Apple mark optically sits low; nudge up 1dp so it centres with text.
        Icon(AppleLogo, null, tint = content, modifier = Modifier.size(19.dp).offset(y = (-1).dp))
    }
}

/**
 * SECONDARY to Apple. On dark themes, Google's dark-brand button (dark surface +
 * white text + colour "G") so it recedes below the white Apple primary; on light
 * themes the standard white button. The colour "G" is brand-fixed either way.
 *
 * [primary] promotes it to the primary treatment — taller, bold, lifted — for
 * the platforms where there is no Apple button above it to recede below. On
 * Android that is every launch: hiding Apple without this left a landing screen
 * whose only sign-in action was styled to look like the lesser of two, so the
 * eye landed on "other ways to sign in" instead. Geometry only; the container,
 * text and "G" keep Google's brand colours in both states, which is what their
 * guidelines actually constrain.
 */
@Composable
private fun GoogleButton(label: String, onClick: () -> Unit, primary: Boolean = false) {
    val isDark = isDarkTheme()
    SocialSignInButton(
        testTag = TestTags.Login.GOOGLE,
        label = label,
        container = if (isDark) Color(0xFF1C1C1E) else Color.White,
        content = if (isDark) Color.White else Color(0xFF1F1F1F),
        onClick = onClick,
        height = if (primary) 56.dp else 54.dp,
        elevation = if (primary) 3.dp else 0.dp,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (isDark) Color.White.copy(if (primary) 0.24f else 0.14f)
            else Color(0xFF747775).copy(if (primary) 0.34f else 0.22f),
        ),
        labelWeight = if (primary) FontWeight.Bold else FontWeight.SemiBold,
        labelSize = if (primary) 16.sp else 15.sp,
    ) { _ ->
        androidx.compose.foundation.Image(imageVector = GoogleGLogo, contentDescription = null, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun OrRow() {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        HorizontalDivider(Modifier.weight(1f), color = White10)
        Text("  or  ", color = White50, fontSize = 12.sp, letterSpacing = 1.sp)
        HorizontalDivider(Modifier.weight(1f), color = White10)
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun AuthField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    keyboardType: KeyboardType = KeyboardType.Text,
    isPassword: Boolean = false,
    showPassword: Boolean = false,
    onTogglePassword: () -> Unit = {},
    imeAction: ImeAction = ImeAction.Next,
    onImeAction: () -> Unit = {},
    focusRequester: FocusRequester? = null,
    fieldError: String? = null,
    helpText: String? = null,
    /** For the device UI tests: `auth.field.<served field id>`. */
    testTag: String? = null,
) {
    val bringIntoView = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    Column {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label, fontSize = 14.sp) },
            modifier = Modifier
                .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
                .fillMaxWidth()
                .bringIntoViewRequester(bringIntoView)
                .onFocusEvent { state ->
                    if (state.isFocused) {
                        scope.launch {
                            delay(250)
                            runCatching { bringIntoView.bringIntoView() }
                        }
                    }
                }
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
            singleLine = true,
            isError = fieldError != null,
            visualTransformation = if (isPassword && !showPassword) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
            keyboardActions = KeyboardActions(onAny = { onImeAction() }),
            leadingIcon = {
                val icon = when {
                    isPassword                         -> Icons.Outlined.Lock
                    keyboardType == KeyboardType.Email -> Icons.Outlined.Email
                    else                               -> Icons.Outlined.Person
                }
                Icon(icon, null, tint = if (fieldError != null) MaterialTheme.colorScheme.error else White50, modifier = Modifier.size(20.dp))
            },
            trailingIcon = if (isPassword) {
                {
                    IconButton(onTogglePassword) {
                        Icon(
                            if (showPassword) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                            contentDescription = if (showPassword) "Hide password" else "Show password",
                            tint = if (fieldError != null) MaterialTheme.colorScheme.error else White50,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            } else null,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor   = if (fieldError != null) MaterialTheme.colorScheme.error else Amber,
                unfocusedBorderColor = if (fieldError != null) MaterialTheme.colorScheme.error.copy(0.60f) else White20,
                focusedContainerColor   = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                focusedTextColor   = MaterialTheme.colorScheme.onBackground,
                unfocusedTextColor = MaterialTheme.colorScheme.onBackground,
                focusedLabelColor  = if (fieldError != null) MaterialTheme.colorScheme.error else Amber,
                unfocusedLabelColor = if (fieldError != null) MaterialTheme.colorScheme.error.copy(0.70f) else White50,
                cursorColor = Amber,
                errorBorderColor = MaterialTheme.colorScheme.error,
                errorLabelColor  = MaterialTheme.colorScheme.error,
                errorCursorColor = MaterialTheme.colorScheme.error
            ),
            shape = RoundedCornerShape(12.dp)
        )
        if (fieldError != null) {
            Text(fieldError, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, modifier = Modifier.padding(start = 14.dp, top = 4.dp))
        } else if (helpText != null) {
            Text(helpText, color = White50, fontSize = 12.sp, modifier = Modifier.padding(start = 14.dp, top = 4.dp))
        }
    }
}

@Composable
private fun ErrorBanner(message: String) {
    Surface(
        Modifier.fillMaxWidth().testTag(TestTags.Login.ERROR),
        color = MaterialTheme.colorScheme.error.copy(0.10f),
        shape = RoundedCornerShape(10.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(0.22f))
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.Info, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
            Text(message, color = MaterialTheme.colorScheme.error, fontSize = 13.sp, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun BackButton(onClick: () -> Unit) {
    IconButton(onClick, Modifier.testTag(TestTags.Login.BACK).size(44.dp).background(White10, CircleShape)) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun TermsCheckbox(accepted: Boolean, showError: Boolean, onToggle: () -> Unit) {
    val openUrl = LocalOpenUrl.current
    val annotatedText = buildAnnotatedString {
        withStyle(SpanStyle(color = White50, fontSize = 13.sp)) { append("I agree to the ") }
        pushStringAnnotation("URL", "${AppConfig.webBaseUrl}/terms/")
        withStyle(SpanStyle(color = Amber, fontSize = 13.sp, textDecoration = TextDecoration.Underline)) { append("Terms of Service") }
        pop()
        withStyle(SpanStyle(color = White50, fontSize = 13.sp)) { append(" and ") }
        pushStringAnnotation("URL", "${AppConfig.webBaseUrl}/privacy/")
        withStyle(SpanStyle(color = Amber, fontSize = 13.sp, textDecoration = TextDecoration.Underline)) { append("Privacy Policy") }
        pop()
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = accepted,
                onCheckedChange = { onToggle() },
                colors = CheckboxDefaults.colors(
                    checkedColor = Amber, uncheckedColor = if (showError) MaterialTheme.colorScheme.error else White50,
                    checkmarkColor = AmberDark
                )
            )
            Spacer(Modifier.width(4.dp))
            ClickableText(
                text = annotatedText,
                onClick = { offset ->
                    annotatedText.getStringAnnotations("URL", offset, offset).firstOrNull()?.let { openUrl(it.item, null) }
                }
            )
        }
        if (showError) {
            Text("Please accept the terms to continue", color = MaterialTheme.colorScheme.error, fontSize = 12.sp, modifier = Modifier.padding(start = 14.dp))
        }
    }
}

@Composable
private fun TermsDisclaimer(modifier: Modifier = Modifier) {
    val openUrl = LocalOpenUrl.current
    val text = buildAnnotatedString {
        withStyle(SpanStyle(color = White50, fontSize = 12.sp)) { append("By continuing, you agree to our ") }
        pushStringAnnotation("URL", "${AppConfig.webBaseUrl}/terms/")
        withStyle(SpanStyle(color = Amber, fontSize = 12.sp, textDecoration = TextDecoration.Underline)) { append("Terms of Service") }
        pop()
        withStyle(SpanStyle(color = White50, fontSize = 12.sp)) { append(" and ") }
        pushStringAnnotation("URL", "${AppConfig.webBaseUrl}/privacy/")
        withStyle(SpanStyle(color = Amber, fontSize = 12.sp, textDecoration = TextDecoration.Underline)) { append("Privacy Policy") }
        pop()
        withStyle(SpanStyle(color = White50, fontSize = 12.sp)) { append(".") }
    }
    ClickableText(
        text = text,
        modifier = modifier,
        style = TextStyle(textAlign = TextAlign.Center, lineHeight = 18.sp),
        onClick = { offset -> text.getStringAnnotations("URL", offset, offset).firstOrNull()?.let { openUrl(it.item, null) } }
    )
}

@Composable
private fun PasswordResetSuccessBanner(onDismiss: () -> Unit) {
    val amber = Amber
    LaunchedEffect(Unit) { delay(5000); onDismiss() }
    Surface(
        Modifier.fillMaxWidth(),
        color = amber.copy(0.10f),
        shape = RoundedCornerShape(10.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, amber.copy(0.28f))
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.CheckCircle, null, tint = amber, modifier = Modifier.size(16.dp))
            Text("Password reset successfully. Sign in with your new password.", color = amber.copy(0.90f), fontSize = 13.sp, modifier = Modifier.weight(1f))
        }
    }
}

// ── SDUI form renderer ─────────────────────────────────────────────────────────
@Composable
private fun SduiFormContent(
    screenType: String,
    components: List<SduiAppComponent>,
    inputs: Map<String, String>,
    error: String?,
    showGoogleSignIn: Boolean = false,
    showPasswordResetSuccess: Boolean = false,
    onInputChanged: (String, String) -> Unit,
    onSubmit: () -> Unit,
    onGoogle: () -> Unit,
    onForgot: () -> Unit,
    onNavigate: (String) -> Unit,
    onPasswordResetBannerDismissed: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isRegister = screenType == "register"

    val allButtons = components.filterIsInstance<SduiAppComponent.Button>()
    val allInputs  = components.filterIsInstance<SduiAppComponent.Input>()
    val visibleButtons = allButtons.filter { it.condition?.isSatisfied(inputs) != false }
    val inputFields    = allInputs.filter  { it.condition?.isSatisfied(inputs) != false }

    val googleBtn = if (showGoogleSignIn) visibleButtons.find { it.action == "GOOGLE_LOGIN_ACTION" } else null
    val submitBtn = visibleButtons.firstOrNull { it.action in setOf("LOGIN_ACTION", "REGISTER_ACTION", "RESET_PASSWORD_ACTION") }
    val forgotBtn = visibleButtons.find { it.action == "NAVIGATE_TO_FORGOT_PASSWORD" || it.action == "FORGOT_PASSWORD_ACTION" }
    val navBtns   = visibleButtons.filter { it.action.startsWith("NAVIGATE_") && it.action != "NAVIGATE_TO_FORGOT_PASSWORD" }

    var passwordVisible by remember { mutableStateOf(emptyMap<String, Boolean>()) }
    var confirmPw       by remember { mutableStateOf("") }
    var showConfirmPw   by remember { mutableStateOf(false) }
    var fieldErrors     by remember { mutableStateOf(emptyMap<String, String>()) }
    var termsAccepted   by remember { mutableStateOf(false) }
    var showTermsError  by remember { mutableStateOf(false) }

    val totalFields = inputFields.size + if (isRegister) 1 else 0
    val focusRequesters = remember(totalFields) { List(totalFields) { FocusRequester() } }

    LaunchedEffect(inputFields.isNotEmpty()) {
        if (inputFields.isNotEmpty()) {
            delay(300)
            runCatching { focusRequesters.firstOrNull()?.requestFocus() }
        }
    }

    fun validate(): Boolean {
        val errs = mutableMapOf<String, String>()
        inputFields.forEach { field ->
            val value = inputs[field.id]?.trim() ?: ""
            val v = field.validation
            if (v != null) {
                if (v.required && value.isEmpty()) {
                    errs[field.id] = v.errorMessage ?: "Please fill in ${field.label}."
                } else if (value.isNotEmpty()) {
                    v.minLength?.let { min -> if (value.length < min) errs[field.id] = v.errorMessage ?: "${field.label} must be at least $min characters." }
                    v.maxLength?.let { max -> if (value.length > max) errs[field.id] = v.errorMessage ?: "${field.label} must be at most $max characters." }
                    v.pattern?.let { pat -> if (!Regex(pat).containsMatchIn(value)) errs[field.id] = v.errorMessage ?: "${field.label} is invalid." }
                }
            }
        }
        if (isRegister) {
            val password = inputs["password"] ?: ""
            if (password.isNotEmpty() && password != confirmPw) errs["confirmPassword"] = "Passwords don't match"
        }
        fieldErrors = errs
        return errs.isEmpty()
    }

    fun doSubmit() {
        if (submitBtn == null) return
        if (isRegister && !termsAccepted) { showTermsError = true; validate(); return }
        showTermsError = false
        if (validate()) onSubmit()
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (showPasswordResetSuccess) PasswordResetSuccessBanner(onPasswordResetBannerDismissed)

        if (googleBtn != null) {
            // Named, not trailing: `primary` is the last parameter now, and a
            // trailing lambda would bind to it.
            GoogleButton(googleBtn.label, onClick = { onGoogle() })
            if (inputFields.isNotEmpty()) OrRow()
        }

        inputFields.forEachIndexed { index, field ->
            val isLastField = !isRegister && index == inputFields.size - 1
            AuthField(
                label = field.label,
                value = inputs[field.id] ?: "",
                onValueChange = {
                    onInputChanged(field.id, it)
                    if (fieldErrors.containsKey(field.id)) fieldErrors = fieldErrors - field.id
                },
                keyboardType = when (field.style) {
                    "email"    -> KeyboardType.Email
                    "password" -> KeyboardType.Password
                    else       -> KeyboardType.Text
                },
                isPassword = field.style == "password",
                showPassword = passwordVisible[field.id] ?: false,
                onTogglePassword = { passwordVisible = passwordVisible + (field.id to !(passwordVisible[field.id] ?: false)) },
                imeAction = if (isLastField) ImeAction.Done else ImeAction.Next,
                onImeAction = if (isLastField) { { doSubmit() } } else { { focusRequesters.getOrNull(index + 1)?.requestFocus() } },
                focusRequester = focusRequesters.getOrNull(index),
                fieldError = fieldErrors[field.id],
                helpText = field.helpText,
                testTag = TestTags.Login.FIELD_PREFIX + field.id,
            )
        }

        if (isRegister) {
            AuthField(
                label = "Confirm password",
                value = confirmPw,
                onValueChange = {
                    confirmPw = it
                    if (fieldErrors.containsKey("confirmPassword")) fieldErrors = fieldErrors - "confirmPassword"
                },
                keyboardType = KeyboardType.Password,
                isPassword = true,
                showPassword = showConfirmPw,
                onTogglePassword = { showConfirmPw = !showConfirmPw },
                imeAction = ImeAction.Done,
                onImeAction = { doSubmit() },
                focusRequester = focusRequesters.getOrNull(inputFields.size),
                fieldError = fieldErrors["confirmPassword"]
            )
            TermsCheckbox(
                accepted = termsAccepted,
                showError = showTermsError,
                onToggle = { termsAccepted = !termsAccepted; showTermsError = false }
            )
        }

        if (submitBtn != null) {
            val allFilled = inputFields.all { (inputs[it.id] ?: "").isNotBlank() } &&
                (!isRegister || confirmPw.isNotBlank()) &&
                (!isRegister || termsAccepted)
            Spacer(Modifier.height(2.dp))
            PrimaryButton(submitBtn.label, enabled = allFilled, modifier = Modifier.testTag(TestTags.Login.SUBMIT)) { doSubmit() }
        }

        AnimatedVisibility(!error.isNullOrBlank(), enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            ErrorBanner(error ?: "")
        }

        if (forgotBtn != null) {
            Box(Modifier.fillMaxWidth(), Alignment.Center) {
                Text(
                    forgotBtn.label,
                    color = White50, fontSize = 14.sp, textDecoration = TextDecoration.Underline,
                    modifier = Modifier.clickable { onForgot() }.padding(vertical = 10.dp, horizontal = 16.dp)
                )
            }
        }

        navBtns.forEach { btn ->
            Box(Modifier.fillMaxWidth(), Alignment.Center) {
                val q = btn.label.indexOf('?')
                if (q != -1 && q < btn.label.lastIndex) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${btn.label.substring(0, q + 1)}  ", color = White50, fontSize = 14.sp)
                        Text(
                            btn.label.substring(q + 1).trim(),
                            color = Amber, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable { onNavigate(btn.action) }
                        )
                    }
                } else {
                    Text(btn.label, color = Amber, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { onNavigate(btn.action) }.padding(8.dp))
                }
            }
        }
    }
}

@Composable
private fun ResetSuccessContent(email: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val openUrl = LocalOpenUrl.current
    val amber = Amber
    val pulse by rememberInfiniteTransition(label = "checkPulse").animateFloat(
        0.96f, 1.04f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), "checkPulseValue"
    )
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Box(
            modifier = Modifier.size(84.dp).scale(pulse)
                .background(amber.copy(alpha = 0.10f), CircleShape)
                .border(1.dp, amber.copy(alpha = 0.30f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.CheckCircle, null, tint = amber, modifier = Modifier.size(44.dp))
        }
        Text("Check your inbox", color = MaterialTheme.colorScheme.onBackground, fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text("We've sent a reset link to", color = White50, fontSize = 14.sp, textAlign = TextAlign.Center)
        Text(email, color = amber, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(
            "Tap the link in the email to set a new password. The link expires in 30 minutes.",
            color = White50, fontSize = 13.sp, textAlign = TextAlign.Center, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 8.dp)
        )
        Spacer(Modifier.height(4.dp))
        PrimaryButton("Open email app", onClick = { runCatching { openUrl("message://", null) } })
        Text("Back to sign in", color = White50, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.clickable(onClick = onBack).padding(8.dp))
    }
}

@Composable
private fun FormScreenContent(
    screenType: String,
    uiState: LoginUiState,
    showPasswordResetSuccess: Boolean = false,
    onInputChanged: (String, String) -> Unit,
    onSubmit: () -> Unit,
    onGoogle: () -> Unit,
    onForgot: () -> Unit,
    onNavigate: (String) -> Unit,
    onPasswordResetBannerDismissed: () -> Unit = {},
    onBack: () -> Unit
) {
    val title = when (screenType) {
        "login"           -> "Welcome back"
        "register"        -> "Create account"
        "forgot-password" -> "Account recovery"
        else              -> ""
    }
    val subtitle = when (screenType) {
        "login"           -> "Sign in to your Stationly account"
        "register"        -> "Join Stationly. Never miss a train"
        "forgot-password" -> "Enter your email and we'll send a reset link"
        else              -> ""
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding()) {
        Box(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, top = 8.dp)) { BackButton(onBack) }
        Spacer(Modifier.height(20.dp))
        Column(Modifier.padding(horizontal = 28.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = MaterialTheme.colorScheme.onBackground, fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
            Text(subtitle, color = White50, fontSize = 14.sp)
        }
        Spacer(Modifier.height(24.dp))
        when {
            // The LAYOUT is still arriving, so there is no form to block — this
            // is a placeholder holding the page's height, not a busy state.
            // Anything that blocks (an auth call in flight) uses the full-screen
            // overlay at the bottom of this screen instead.
            uiState.isLoading -> Box(Modifier.fillMaxWidth().height(220.dp), Alignment.Center) {
                StationlySpinner(size = 32.dp, color = Amber)
            }
            screenType == "forgot-password" && uiState.resetEmailSent ->
                ResetSuccessContent(uiState.resetEmail, onBack, Modifier.padding(horizontal = 28.dp))
            else -> SduiFormContent(
                screenType = screenType,
                components = uiState.layout?.components ?: emptyList(),
                inputs = uiState.inputs,
                // The deletion notice takes precedence over a form error, and
                // survives `isBackendOffline`: it explains why the user is on
                // this screen at all, which matters more than anything the form
                // has to say about the attempt they have not made yet.
                error = uiState.accountRemovedNotice
                    ?: if (!uiState.isBackendOffline) uiState.error else null,
                showPasswordResetSuccess = showPasswordResetSuccess,
                onInputChanged = onInputChanged,
                onSubmit = onSubmit,
                onGoogle = onGoogle,
                onForgot = onForgot,
                onNavigate = onNavigate,
                onPasswordResetBannerDismissed = onPasswordResetBannerDismissed,
                modifier = Modifier.padding(horizontal = 28.dp)
            )
        }
        Spacer(Modifier.height(40.dp))
    }
}

// ── Landing ────────────────────────────────────────────────────────────────────
@Composable
private fun LandingContent(
    showApple: Boolean,
    onAppleClick: () -> Unit,
    onGoogleClick: () -> Unit,
    onEmailClick: () -> Unit,
    onRegisterClick: () -> Unit,
) {
    var showMoreOptions by remember { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(if (showMoreOptions) 180f else 0f, label = "chevron")

    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.weight(0.45f))
        LivePill()
        Spacer(Modifier.height(18.dp))
        StationlyBrandLockup()
        Spacer(Modifier.height(10.dp))
        Text("Stop being late. Start being smarter.", color = White50, fontSize = 13.sp, letterSpacing = 0.3.sp, textAlign = TextAlign.Center)

        Spacer(Modifier.height(36.dp))
        FeatureBullets()

        Spacer(Modifier.weight(0.55f))
        // Primary: Sign in with Apple (iOS-native first), then Google. Email +
        // "create account" stay tucked behind the "other ways" expander.
        //
        // [showApple] is the platform's own answer (PlatformAuthProvider.
        // supportsAppleSignIn), not a build flag: Apple's flow exists only on
        // Apple platforms, so Android offered a button whose only outcome was
        // "Sign in with Apple is not available on Android." Where it is absent,
        // Google inherits the primary treatment rather than the screen being
        // left with no primary action at all.
        if (showApple) {
            AppleButton("Continue with Apple", onAppleClick)
            Spacer(Modifier.height(12.dp))
        }
        GoogleButton("Continue with Google", onGoogleClick, primary = !showApple)
        Spacer(Modifier.height(12.dp))

        OtherWaysToggle(expanded = showMoreOptions, chevronRotation = chevronRotation, onClick = { showMoreOptions = !showMoreOptions })

        AnimatedVisibility(
            visible = showMoreOptions,
            enter = fadeIn(tween(200)) + expandVertically(tween(220)),
            exit = fadeOut(tween(150)) + shrinkVertically(tween(180))
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onEmailClick, Modifier.testTag(TestTags.Login.EMAIL).fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, AmberDim),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Amber)
                ) { Text("Continue with email", fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("New here?  ", color = White50, fontSize = 14.sp)
                    Text(
                        "Create account",
                        color = Amber, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag(TestTags.Login.REGISTER).clickable(onClick = onRegisterClick).padding(vertical = 6.dp, horizontal = 6.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        TermsDisclaimer(Modifier.padding(horizontal = 12.dp))
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun LivePill() {
    val live = LocalThemeTokens.current.live
    val pulse by rememberInfiniteTransition(label = "livePulse").animateFloat(
        0.4f, 1f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), "livePulseValue"
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f), RoundedCornerShape(50))
            .border(1.dp, White10, RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Box(Modifier.size(8.dp).background(live.copy(alpha = pulse), CircleShape))
        Spacer(Modifier.width(8.dp))
        Text("Live across London", color = White80, fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.8.sp)
    }
}

@Composable
private fun FeatureBullets() {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
        FeatureRow(Icons.Outlined.Schedule, "Live arrivals", "Tube · Overground · Elizabeth · DLR · Bus")
        FeatureRow(Icons.Outlined.Widgets, "Home-screen widgets", "Glance and go, no app needed")
        FeatureRow(Icons.Outlined.NotificationsActive, "Quiet alerts", "Only when your line actually needs you")
    }
}

@Composable
private fun FeatureRow(icon: ImageVector, title: String, subtitle: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier.size(38.dp).background(Amber.copy(alpha = 0.10f), CircleShape).border(1.dp, Amber.copy(alpha = 0.22f), CircleShape),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = Amber, modifier = Modifier.size(20.dp)) }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = MaterialTheme.colorScheme.onBackground, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = White50, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}

@Composable
private fun StationlyBrandLockup() {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        StationlyLogo(96)
        Spacer(Modifier.height(14.dp))
        Text("STATIONLY", color = Amber, fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.0).sp)
    }
}

@Composable
private fun OtherWaysToggle(expanded: Boolean, chevronRotation: Float, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.testTag(TestTags.Login.OTHER_WAYS).clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 12.dp)
    ) {
        Text(
            if (expanded) "Hide other options" else "Other ways to sign in",
            color = White50, fontSize = 13.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.3.sp
        )
        Spacer(Modifier.width(6.dp))
        Icon(Icons.Filled.KeyboardArrowDown, null, tint = White50, modifier = Modifier.size(16.dp).rotate(chevronRotation))
    }
}

@Composable
private fun AuthenticatingOverlay(message: String = "Signing you in…") {
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        0.88f, 1.08f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), "s"
    )
    Box(
        Modifier.fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.86f))
            .pointerInput(Unit) { detectTapGestures { } },
        Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Box(Modifier.size(72.dp).scale(pulse).background(Amber, CircleShape).border(2.dp, White20, CircleShape), Alignment.Center) {
                Text("S", color = AmberDark, fontSize = 32.sp, fontWeight = FontWeight.Black)
            }
            Text(message, color = White50, fontSize = 13.sp, letterSpacing = 0.5.sp)
        }
    }
}

@Composable
private fun ResetConfirmContent(
    uiState: LoginUiState,
    onInputChanged: (String, String) -> Unit,
    onSubmit: () -> Unit,
    onBack: () -> Unit,
    /**
     * The password rule, from the view model rather than repeated here.
     *
     * This form used to carry its own `length < 6` and its own message. Once the
     * rule became something the backend can move, two copies meant the submit
     * path would honour a served length while the form in front of the user kept
     * refusing at six — the field saying one thing and the button doing another.
     */
    passwordMinLength: Int,
    passwordTooShort: String,
) {
    var newPassword     by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showNewPw       by remember { mutableStateOf(false) }
    var showConfirmPw   by remember { mutableStateOf(false) }
    var fieldErrors     by remember { mutableStateOf(emptyMap<String, String>()) }
    val newPwFocus      = remember { FocusRequester() }
    val confirmFocus    = remember { FocusRequester() }

    LaunchedEffect(Unit) { delay(300); runCatching { newPwFocus.requestFocus() } }

    fun validate(): Boolean {
        val errs = mutableMapOf<String, String>()
        if (newPassword.isEmpty())       errs["new"]     = "Please enter a new password"
        else if (newPassword.length < passwordMinLength) errs["new"] = passwordTooShort
        if (confirmPassword.isEmpty())   errs["confirm"] = "Please confirm your password"
        else if (newPassword != confirmPassword) errs["confirm"] = "Passwords don't match"
        fieldErrors = errs
        return errs.isEmpty()
    }

    fun submit() {
        if (!validate()) return
        onInputChanged("newPassword", newPassword)
        onSubmit()
    }

    val allFilled = newPassword.isNotBlank() && confirmPassword.isNotBlank()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding()) {
        Box(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, top = 8.dp)) { BackButton(onBack) }
        Spacer(Modifier.height(20.dp))
        Column(Modifier.padding(horizontal = 28.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Set new password", color = MaterialTheme.colorScheme.onBackground, fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
            Text("Choose something you'll actually remember.", color = White50, fontSize = 14.sp)
        }
        Spacer(Modifier.height(28.dp))
        Column(Modifier.padding(horizontal = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            AuthField(
                label = "New password", value = newPassword,
                onValueChange = { newPassword = it; fieldErrors = fieldErrors - "new" },
                keyboardType = KeyboardType.Password, isPassword = true, showPassword = showNewPw,
                onTogglePassword = { showNewPw = !showNewPw },
                imeAction = ImeAction.Next, onImeAction = { confirmFocus.requestFocus() },
                focusRequester = newPwFocus, fieldError = fieldErrors["new"]
            )
            AuthField(
                label = "Confirm password", value = confirmPassword,
                onValueChange = { confirmPassword = it; fieldErrors = fieldErrors - "confirm" },
                keyboardType = KeyboardType.Password, isPassword = true, showPassword = showConfirmPw,
                onTogglePassword = { showConfirmPw = !showConfirmPw },
                imeAction = ImeAction.Done, onImeAction = { submit() },
                focusRequester = confirmFocus, fieldError = fieldErrors["confirm"]
            )
            Spacer(Modifier.height(2.dp))
            PrimaryButton("Reset Password", enabled = allFilled) { submit() }
            AnimatedVisibility(!uiState.error.isNullOrBlank(), enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                ErrorBanner(uiState.error ?: "")
            }
        }
        Spacer(Modifier.height(40.dp))
    }
}

// ── Root screen ────────────────────────────────────────────────────────────────
@Composable
fun LoginScreen(
    screenType: String,
    authProvider: PlatformAuthProvider,
    onNavigateToSummary: () -> Unit = {},
    onNeedsEmailVerification: () -> Unit = {},
    onNavigateToLogin: () -> Unit = {},
    onNavigateToRegister: () -> Unit = {},
    onNavigateToForgotPassword: () -> Unit = {},
    onGoogleSignIn: (() -> Unit)? = null,
    onAppleSignIn: (() -> Unit)? = null,
    resetOobCode: String? = null,
    showPasswordResetSuccess: Boolean = false,
    onPasswordResetBannerShown: () -> Unit = {},
    viewModel: LoginViewModel = viewModel { LoginViewModel(authProvider) }
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val step by viewModel.step.collectAsStateWithLifecycle()
    LaunchedEffect(step) {
        val next = step ?: return@LaunchedEffect
        viewModel.stepTaken()
        when (next) {
            LoginStep.SIGNED_IN     -> onNavigateToSummary()
            LoginStep.VERIFY_EMAIL  -> onNeedsEmailVerification()
            LoginStep.BACK_TO_LOGIN -> onNavigateToLogin()
        }
    }
    val overlayMessage = when (screenType) {
        "register"        -> "Creating your account…"
        "forgot-password" -> "Sending reset link…"
        else              -> "Signing you in…"
    }

    LaunchedEffect(screenType, resetOobCode) {
        if (screenType == "reset-confirm" && !resetOobCode.isNullOrBlank()) {
            viewModel.setResetOobCode(resetOobCode)
        } else {
            viewModel.loadLayout(screenType)
        }
    }

    fun launchGoogle() {
        if (onGoogleSignIn != null) onGoogleSignIn.invoke()
        else viewModel.onGoogleSignInInteractive()
    }

    // Sign in with Apple — mirrors launchGoogle: hosts may override via
    // onAppleSignIn; by default the ViewModel drives the native
    // ASAuthorization flow through the Swift AuthBridge → Firebase OAuth
    // credential (see AuthBridge.signInWithApple). Live since 2026-07-25 —
    // the `applesignin` entitlement landed with the Stationly Limited team.
    fun launchApple() {
        if (onAppleSignIn != null) onAppleSignIn.invoke()
        else viewModel.onAppleSignInInteractive()
    }

    // Map SDUI navigation action ids to the nav callbacks.
    fun onNavigate(action: String) = when (action) {
        "NAVIGATE_TO_REGISTER" -> onNavigateToRegister()
        "NAVIGATE_TO_LOGIN"    -> onNavigateToLogin()
        else                   -> onNavigateToLogin()
    }

    Box(Modifier.fillMaxSize().background(BgColor).testTag(TestTags.Login.SCREEN)) {
        SubtleBackground()

        when (screenType) {
            "login" -> {
                var showEmailForm by remember { mutableStateOf(false) }
                AnimatedContent(
                    showEmailForm,
                    transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
                    label = "loginFlow"
                ) { emailMode ->
                    if (emailMode) {
                        FormScreenContent(
                            screenType = "login",
                            uiState = uiState,
                            showPasswordResetSuccess = showPasswordResetSuccess,
                            onInputChanged = { id, value ->
                                viewModel.onInputChanged(id, value)
                                if (uiState.error != null) viewModel.clearError()
                            },
                            onSubmit = { viewModel.onSubmit("login") },
                            onGoogle = ::launchGoogle,
                            onForgot = onNavigateToForgotPassword,
                            onNavigate = ::onNavigate,
                            onPasswordResetBannerDismissed = onPasswordResetBannerShown,
                            onBack = { showEmailForm = false; viewModel.clearFormState() }
                        )
                    } else {
                        LandingContent(
                            showApple = authProvider.supportsAppleSignIn,
                            onAppleClick = ::launchApple,
                            onGoogleClick = ::launchGoogle,
                            onEmailClick = {
                                // A failed Apple/Google landing attempt leaves
                                // uiState.error set; without clearing it here
                                // the stale banner rode along into the email
                                // form and rendered before the user typed
                                // anything. (The example that found this was
                                // Android's "Sign in with Apple isn't
                                // available" — a button that is no longer
                                // shown there. A cancelled Google chooser
                                // reproduces it on both platforms.)
                                if (uiState.error != null) viewModel.clearError()
                                showEmailForm = true
                            },
                            onRegisterClick = onNavigateToRegister
                        )
                    }
                }
            }
            "register" -> FormScreenContent(
                screenType = "register",
                uiState = uiState,
                onInputChanged = { id, value ->
                    viewModel.onInputChanged(id, value)
                    if (uiState.error != null) viewModel.clearError()
                },
                onSubmit = { viewModel.onSubmit("register") },
                onGoogle = ::launchGoogle,
                onForgot = onNavigateToForgotPassword,
                onNavigate = ::onNavigate,
                onBack = { viewModel.clearFormState(); onNavigateToLogin() }
            )
            "forgot-password" -> FormScreenContent(
                screenType = "forgot-password",
                uiState = uiState,
                onInputChanged = { id, value ->
                    viewModel.onInputChanged(id, value)
                    if (uiState.error != null) viewModel.clearError()
                },
                onSubmit = { viewModel.onForgotPasswordSubmit(uiState.inputs["email"] ?: "", onSent = {}) },
                onGoogle = ::launchGoogle,
                onForgot = onNavigateToForgotPassword,
                onNavigate = ::onNavigate,
                onBack = { viewModel.clearFormState(); onNavigateToLogin() }
            )
            "reset-confirm" -> ResetConfirmContent(
                uiState = uiState,
                onInputChanged = { id, value ->
                    viewModel.onInputChanged(id, value)
                    if (uiState.error != null) viewModel.clearError()
                },
                onSubmit = { viewModel.confirmPasswordReset() },
                onBack = { viewModel.clearFormState(); onNavigateToLogin() },
                passwordMinLength = viewModel.passwordMinLength,
                passwordTooShort = viewModel.passwordTooShortMessage
            )
        }

        AnimatedVisibility(uiState.isAuthenticating, enter = fadeIn(tween(300)), exit = fadeOut(tween(300))) {
            AuthenticatingOverlay(overlayMessage)
        }
        // Full-screen offline state when the SDUI layout can't be fetched —
        // Android parity (LoginScreen renders ServiceUnavailableScreen over
        // everything when isBackendOffline). Retry re-fetches this screen's
        // layout; dismiss returns to the (cached) form underneath.
        AnimatedVisibility(uiState.isBackendOffline, enter = fadeIn(tween(400)), exit = fadeOut(tween(300))) {
            ServiceUnavailableScreen(
                context                = "login_sync",
                overridingErrorMessage = uiState.error,
                onRetry                = { viewModel.setScreenType(screenType) },
                onDismiss              = { viewModel.clearOfflineState() }
            )
        }
    }
}
