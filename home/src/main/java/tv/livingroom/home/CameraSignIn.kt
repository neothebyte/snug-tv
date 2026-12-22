package tv.livingroom.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch

/**
 * Asks for go2rtc's user name and password, once, when go2rtc has one. They stay on this box: [onSignIn]
 * tries them and says whether they worked.
 */
@Composable
fun CameraSignIn(onSignIn: suspend (user: String, password: String) -> Boolean, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var user by remember { mutableStateOf("") }
        var password by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val first = remember { FocusRequester() }
        val second = remember { FocusRequester() }
        val button = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            withFrameNanos { }
            runCatching { first.requestFocus() }
        }
        fun submit() {
            if (busy || user.isBlank() || password.isEmpty()) return
            busy = true
            failed = false
            scope.launch {
                val ok = onSignIn(user.trim(), password)
                busy = false
                if (ok) onDismiss() else failed = true
            }
        }
        Column(
            Modifier
                .width(380.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xF2181A21))
                .border(1.dp, Line, RoundedCornerShape(22.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BasicText("Camera password", style = HomeType.hero.copy(fontSize = HomeType.clock.fontSize))
            BasicText(
                if (failed) "That didn't work. Check the user name and password set in go2rtc."
                else "go2rtc asks for a user name and password. They're kept on this TV box only.",
                style = HomeType.hint.copy(color = if (failed) Accent else Muted)
            )
            Spacer(Modifier.height(4.dp))
            Field(
                value = user, onChange = { user = it }, placeholder = "User name", secret = false,
                modifier = Modifier.focusRequester(first),
                options = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next, autoCorrectEnabled = false),
                actions = KeyboardActions(onNext = { runCatching { second.requestFocus() } })
            )
            Field(
                value = password, onChange = { password = it }, placeholder = "Password", secret = true,
                modifier = Modifier.focusRequester(second),
                options = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                actions = KeyboardActions(onDone = { runCatching { button.requestFocus() }; submit() })
            )
            Spacer(Modifier.height(4.dp))
            ChoiceRow(if (busy) "Checking…" else "Sign in", button) { submit() }
            ChoiceRow("Cancel", null) { onDismiss() }
        }
    }
}

@Composable
private fun Field(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    secret: Boolean,
    modifier: Modifier,
    options: KeyboardOptions,
    actions: KeyboardActions
) {
    var focused by remember { mutableStateOf(false) }
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = HomeType.tileName.copy(color = Cream),
        cursorBrush = SolidColor(Cream),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = options,
        keyboardActions = actions,
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = if (focused) 0.16f else 0.08f))
            .border(if (focused) 2.dp else 0.5.dp, if (focused) Color.White else Line, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) BasicText(placeholder, style = HomeType.tileName.copy(color = Muted))
                inner()
            }
        }
    )
}
