package com.arkoupdate.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
fun ReporterRegistrationForm(api: NewsApi, onRegistered: () -> Unit, onSignIn: () -> Unit) {
    var displayName by rememberSaveable { mutableStateOf("") }
    var district by rememberSaveable { mutableStateOf("") }
    var organization by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Reporter registration", fontSize = 26.sp)
        Text("Create your reporter profile. The newsroom reviews your details before enabling sign-in and story submissions.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(displayName, { displayName = it }, label = { Text("Full name") }, singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(district, { district = it }, label = { Text("Reporting district") }, singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(organization, { organization = it }, label = { Text("Newsroom or organization (optional)") }, singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(email, { email = it }, label = { Text("Email") }, singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(password, { password = it }, label = { Text("Password (at least 12 characters)") },
            visualTransformation = PasswordVisualTransformation(), singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(confirmation, { confirmation = it }, label = { Text("Confirm password") },
            visualTransformation = PasswordVisualTransformation(), singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
        if(error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        Button(enabled = !busy && displayName.trim().length >= 2 && district.trim().length >= 2 && email.contains('@') && password.length >= 12 && password == confirmation,
            onClick = {
                busy = true
                scope.launch {
                    try {
                        api.registerReporter(email.trim(), password, displayName.trim(), district.trim(), organization.trim())
                        password = ""
                        confirmation = ""
                        onRegistered()
                    } catch(e: Exception) { error = e.message.orEmpty() }
                    finally { busy = false }
                }
            }, modifier = Modifier.fillMaxWidth()) { Text(if(busy) "Creating account…" else "Register") }
        TextButton(enabled = !busy, onClick = onSignIn) { Text("Already registered? Sign in") }
    }
}
