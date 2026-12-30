package com.samhith.aurio.ui.auth

import com.samhith.aurio.ui.theme.ClayAccentText
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Password
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.samhith.aurio.ui.theme.ClaySheet
import com.samhith.aurio.data.auth.AuthRepository
import com.samhith.aurio.ui.theme.AurioFontFamily
import com.samhith.aurio.ui.theme.ClayCard
import com.samhith.aurio.ui.theme.ClayLabel
import com.samhith.aurio.ui.theme.ClayPrimary
import com.samhith.aurio.ui.theme.ClaySecondaryLabel
import com.samhith.aurio.ui.theme.clayCard
import kotlinx.coroutines.launch

/** "Forgot password": emails a code, then sets a new password and signs in. */
@Composable
fun ResetPasswordDialog(initialEmail: String, onDismiss: () -> Unit, onDone: () -> Unit) {
    val repository = AuthRepository.getInstance(LocalContext.current)
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf(initialEmail) }
    var code by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var codeSent by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clayCard(cornerRadius = 28.dp, elevation = 10.dp, backgroundColor = ClaySheet)
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Reset password",
                fontSize = 21.sp,
                fontFamily = AurioFontFamily,
                fontWeight = FontWeight.Bold,
                color = ClayLabel
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (codeSent) "If $email has an account, a 6-digit code is on its way." else "We will email you a 6-digit code.",
                fontSize = 13.sp,
                fontFamily = AurioFontFamily,
                color = ClaySecondaryLabel
            )
            Spacer(Modifier.height(16.dp))
            if (!codeSent) {
                AurioTextField(
                    value = email,
                    onValueChange = { email = it },
                    placeholder = "Email address",
                    leadingIcon = Icons.Default.Email,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done)
                )
            } else {
                AurioTextField(
                    value = code,
                    onValueChange = { typed -> code = typed.filter(Char::isDigit).take(6) },
                    placeholder = "6-digit code",
                    leadingIcon = Icons.Default.Password,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next)
                )
                Spacer(Modifier.height(10.dp))
                AurioTextField(
                    value = password,
                    onValueChange = { password = it },
                    placeholder = "New password (8 or more characters)",
                    leadingIcon = Icons.Default.Lock,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done)
                )
            }
            message?.let {
                Spacer(Modifier.height(10.dp))
                Text(text = it, fontSize = 12.5.sp, fontFamily = AurioFontFamily, color = ClayAccentText)
            }
            Spacer(Modifier.height(18.dp))
            AurioGradientButton(
                text = if (busy) "Please wait..." else if (codeSent) "Change password" else "Send code",
                enabled = !busy && if (codeSent) code.length == 6 && password.length >= 8 else email.contains("@"),
                onClick = {
                    busy = true
                    message = null
                    scope.launch {
                        val answer = if (codeSent) repository.resetPassword(email, code, password)
                        else repository.requestCode(email, forReset = true)
                        busy = false
                        answer.onSuccess { if (codeSent) onDone() else codeSent = true }
                            .onFailure { message = it.message }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = "Cancel",
                fontSize = 14.sp,
                fontFamily = AurioFontFamily,
                color = ClaySecondaryLabel,
                modifier = Modifier.clickable(onClick = onDismiss).padding(6.dp)
            )
        }
    }
}
