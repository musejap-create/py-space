package com.pyspace.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pyspace.app.data.AppSettings
import com.pyspace.app.data.SelectorConfig
import com.pyspace.app.i18n.Strings
import com.pyspace.app.ui.theme.PyColors
import com.pyspace.app.ui.theme.goldCard

@Composable
fun SettingsScreen(
    settings: AppSettings,
    strings: Strings,
    onUpdateSettings: (AppSettings) -> Unit,
    onPushCloudflare: (AppSettings) -> Unit,
    onPullSelectors: (AppSettings) -> Unit
) {
    var cfUrl by remember(settings.cloudflareWorkerUrl) { mutableStateOf(settings.cloudflareWorkerUrl) }
    var cfToken by remember(settings.cloudflareApiToken) { mutableStateOf(settings.cloudflareApiToken) }
    var inputSel by remember(settings.selectors.inputSelector) { mutableStateOf(settings.selectors.inputSelector) }
    var sendSel by remember(settings.selectors.sendButtonSelector) { mutableStateOf(settings.selectors.sendButtonSelector) }
    var respSel by remember(settings.selectors.responseSelector) { mutableStateOf(settings.selectors.responseSelector) }
    var busySel by remember(settings.selectors.busySelector) { mutableStateOf(settings.selectors.busySelector) }

    fun current(): AppSettings = settings.copy(
        cloudflareWorkerUrl = cfUrl.trim(),
        cloudflareApiToken = cfToken.trim(),
        selectors = SelectorConfig(
            inputSelector = inputSel.trim(),
            sendButtonSelector = sendSel.trim(),
            responseSelector = respSel.trim(),
            busySelector = busySel.trim()
        )
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PyColors.Obsidian)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(strings.settingsTitle, color = PyColors.GoldLight, fontWeight = FontWeight.Bold, fontSize = 18.sp)

        // Language & Behavior
        Column(modifier = Modifier.fillMaxWidth().goldCard().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(strings.languageLabel, color = PyColors.GoldLight, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("id" to "Bahasa Indonesia", "en" to "English").forEach { (code, label) ->
                    val sel = settings.language == code
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) PyColors.Gold else PyColors.CardElevated)
                            .border(1.dp, if (sel) PyColors.GoldLight else PyColors.SubtleBorder, RoundedCornerShape(10.dp))
                            .clickable { onUpdateSettings(current().copy(language = code)) }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(label, color = if (sel) PyColors.Obsidian else PyColors.Ivory, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(strings.autoSwitchTunnel, color = PyColors.Ivory, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Switch(
                    checked = settings.autoSwitchTunnelOnOpen,
                    onCheckedChange = { onUpdateSettings(current().copy(autoSwitchTunnelOnOpen = it)) },
                    colors = SwitchDefaults.colors(checkedThumbColor = PyColors.Obsidian, checkedTrackColor = PyColors.Gold)
                )
            }
        }

        // Cloudflare Worker Sync
        Column(modifier = Modifier.fillMaxWidth().goldCard().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(strings.cfSectionTitle, color = PyColors.GoldLight, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            SettingField(cfUrl, { cfUrl = it }, strings.cfUrlLabel)
            SettingField(cfToken, { cfToken = it }, strings.cfTokenLabel, secret = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val s = current()
                        onUpdateSettings(s)
                        onPushCloudflare(s)
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = PyColors.Gold, contentColor = PyColors.Obsidian),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(strings.cfSyncPush, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        val s = current()
                        onUpdateSettings(s)
                        onPullSelectors(s)
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, PyColors.GoldBorder)
                ) {
                    Text(strings.cfSyncPull, color = PyColors.GoldLight, fontSize = 11.sp)
                }
            }
        }

        // Remote DOM Selectors
        Column(modifier = Modifier.fillMaxWidth().goldCard().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(strings.selectorSectionTitle, color = PyColors.GoldLight, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            SettingField(inputSel, { inputSel = it }, "Input Box Selector")
            SettingField(sendSel, { sendSel = it }, "Send Button Selector")
            SettingField(respSel, { respSel = it }, "Response Selector")
            SettingField(busySel, { busySel = it }, "Busy/Stop Selector")
            Button(
                onClick = { onUpdateSettings(current()) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = PyColors.Gold, contentColor = PyColors.Obsidian),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(strings.save, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SettingField(value: String, onChange: (String) -> Unit, label: String, secret: Boolean = false) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label, fontSize = 11.sp, color = PyColors.Muted) },
        singleLine = true,
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        shape = RoundedCornerShape(10.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = PyColors.Gold,
            unfocusedBorderColor = PyColors.SubtleBorder,
            focusedContainerColor = PyColors.CardElevated,
            unfocusedContainerColor = PyColors.CardElevated,
            focusedTextColor = PyColors.Ivory,
            unfocusedTextColor = PyColors.Ivory
        )
    )
}
