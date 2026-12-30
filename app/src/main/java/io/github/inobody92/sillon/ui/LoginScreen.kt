package io.github.inobody92.sillon.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.inobody92.sillon.data.Backend

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(
    state: AuthState.LoggedOut,
    initialUrl: String,
    initialAccount: String,
    initialInsecure: Boolean,
    onLogin: (url: String, account: String, password: String, insecure: Boolean, otp: String?) -> Unit,
    onLoginSubsonic: (url: String, account: String, password: String) -> Unit,
    initialBackend: String,
    initialSubsonicUrl: String,
    initialSubsonicAccount: String,
    onConfirmCertificate: () -> Unit,
    onRejectCertificate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var mode by rememberSaveable { mutableStateOf(initialBackend) }
    val subsonic = mode == Backend.SUBSONIC
    var url by rememberSaveable { mutableStateOf(initialUrl) }
    var account by rememberSaveable { mutableStateOf(initialAccount) }
    var subUrl by rememberSaveable { mutableStateOf(initialSubsonicUrl) }
    var subAccount by rememberSaveable { mutableStateOf(initialSubsonicAccount) }
    var password by rememberSaveable { mutableStateOf("") }
    var insecure by rememberSaveable { mutableStateOf(initialInsecure) }
    var otp by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier
            .fillMaxSize()
            // Fenêtre large (écran intérieur d'un pliable, tablette) : le formulaire reste une colonne centrée, pas des champs de 700 dp.
            .wrapContentWidth(Alignment.CenterHorizontally)
            .widthIn(max = 480.dp)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Sillon", style = MaterialTheme.typography.displayMedium)
        Text(
            if (subsonic) "Connecte-toi à ton serveur Navidrome" else "Connecte-toi à ton NAS Synology",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !subsonic, onClick = { mode = Backend.SYNOLOGY }, label = { Text("Synology") })
            FilterChip(selected = subsonic, onClick = { mode = Backend.SUBSONIC }, label = { Text("Navidrome / Subsonic") })
        }
        Spacer(Modifier.height(16.dp))

        OutlinedTextField(
            value = if (subsonic) subUrl else url,
            onValueChange = { if (subsonic) subUrl = it else url = it },
            label = { Text(if (subsonic) "Adresse du serveur" else "Adresse du NAS ou ID QuickConnect") },
            placeholder = { Text(if (subsonic) "musique.monnas.fr" else "monnas.synology.me:5001 ou mon-id") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = if (subsonic) subAccount else account,
            onValueChange = { if (subsonic) subAccount = it else account = it },
            label = { Text("Compte") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Mot de passe") },
            singleLine = true,
            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            // Œil ouvert : le mot de passe est masqué, on touche pour l'afficher ; œil barré : il est affiché, on touche pour le masquer.
            trailingIcon = {
                IconButton(onClick = { showPassword = !showPassword }) {
                    Icon(
                        if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = if (showPassword) "Masquer le mot de passe" else "Afficher le mot de passe",
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        if (!subsonic && state.otpRequired) {
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = otp,
                onValueChange = { otp = it.filter(Char::isDigit).take(8) },
                label = { Text("Code à usage unique (2FA)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (!subsonic) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("Certificat auto-signé", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "À n'activer que si ton NAS n'a pas de certificat reconnu",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = insecure, onCheckedChange = { insecure = it })
            }
        }

        val message = when {
            state.error != null -> state.error
            !subsonic && state.otpRequired -> "Ce compte demande un code de vérification."
            else -> null
        }
        if (message != null) {
            Spacer(Modifier.height(12.dp))
            Text(
                message,
                color = if (state.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        Spacer(Modifier.height(20.dp))
        Button(
            onClick = {
                if (subsonic) onLoginSubsonic(subUrl, subAccount, password) else onLogin(url, account, password, insecure, otp.ifBlank { null })
            },
            enabled = (if (subsonic) subUrl else url).isNotBlank() && (if (subsonic) subAccount else account).isNotBlank() && password.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Se connecter") }
    }

    state.certificate?.let { request ->
        AlertDialog(
            onDismissRequest = onRejectCertificate,
            title = { Text("Faire confiance à ce certificat ?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (request.previousSha256 != null) {
                        Text(
                            "ATTENTION : ce NAS présente un certificat DIFFÉRENT de celui que tu avais accepté. " +
                                "C'est normal si tu l'as renouvelé ; sinon, quelqu'un se fait peut-être passer pour ton NAS.",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                    Text(
                        "Ce NAS utilise un certificat auto-signé. Compare l'empreinte ci-dessous avec celle affichée " +
                            "dans DSM (Panneau de configuration, Sécurité, Certificat) avant d'accepter.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("Empreinte SHA-256", style = MaterialTheme.typography.labelMedium)
                    Text(request.info.formatted, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    Text("Sujet : ${request.info.subject}", style = MaterialTheme.typography.bodySmall)
                    Text("Valable jusqu'au : ${request.info.notAfter}", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = onConfirmCertificate) { Text("Faire confiance") } },
            dismissButton = { TextButton(onClick = onRejectCertificate) { Text("Annuler") } },
        )
    }
}
