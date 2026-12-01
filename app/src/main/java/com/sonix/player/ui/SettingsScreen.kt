package com.sonix.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonix.player.ui.theme.SonixBackground
import com.sonix.player.ui.theme.SonixGreen
import com.sonix.player.ui.theme.SonixTextSecondary

@Composable
fun SettingsScreen(
    initialKey: String,
    initialModel: String,
    onSave: (key: String, model: String) -> Unit,
    onBack: () -> Unit
) {
    var key by remember { mutableStateOf(initialKey) }
    var model by remember { mutableStateOf(initialModel) }
    var showKey by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val uriHandler = LocalUriHandler.current

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        focusedBorderColor = SonixGreen,
        unfocusedBorderColor = SonixTextSecondary,
        focusedLabelColor = SonixGreen,
        unfocusedLabelColor = SonixTextSecondary,
        cursorColor = SonixGreen,
        focusedSupportingTextColor = SonixTextSecondary,
        unfocusedSupportingTextColor = SonixTextSecondary
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SonixBackground)
            .statusBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = Color.White
                )
            }
            Text(
                text = "Settings",
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.height(20.dp))

        Text(
            text = "Gemini API key",
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Used for the \"Picked for you\" section on Home. Gemini looks at what you play " +
                "most and suggests songs, albums and playlists from your own library.",
            color = SonixTextSecondary,
            fontSize = 13.sp,
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
        )

        OutlinedTextField(
            value = key,
            onValueChange = { key = it; status = "" },
            singleLine = true,
            label = { Text("API key") },
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                TextButton(onClick = { showKey = !showKey }) {
                    Text(if (showKey) "Hide" else "Show", color = SonixGreen)
                }
            },
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = model,
            onValueChange = { model = it; status = "" },
            singleLine = true,
            label = { Text("Model") },
            supportingText = { Text("Change this if Google retires the default model.") },
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(16.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = {
                    onSave(key, model)
                    status = if (key.isBlank()) "Key removed." else "Saved. Your picks are refreshing."
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = SonixGreen,
                    contentColor = Color.Black
                )
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
            TextButton(
                onClick = {
                    key = ""
                    onSave("", model)
                    status = "Key removed."
                }
            ) {
                Text("Remove key", color = SonixTextSecondary)
            }
        }

        if (status.isNotEmpty()) {
            Text(
                text = status,
                color = SonixGreen,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        Spacer(Modifier.height(20.dp))

        Text(
            text = "Get a free key at aistudio.google.com/apikey",
            color = SonixGreen,
            fontSize = 14.sp,
            modifier = Modifier.clickable { uriHandler.openUri("https://aistudio.google.com/apikey") }
        )

        Text(
            text = "Privacy: to make picks, Sonix sends Google the titles, artists and albums of songs " +
                "in your library, plus your play counts. Your audio files and album art never leave " +
                "your phone. The key is stored on this phone only.",
            color = SonixTextSecondary,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 16.dp, bottom = 24.dp)
        )
    }
}
