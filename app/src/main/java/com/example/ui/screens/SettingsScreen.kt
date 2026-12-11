package com.example.ui.screens

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.model.SponsorAction
import com.example.data.model.ThemeMode
import com.example.data.model.UserProfile
import com.example.data.model.VideoQualityPref

@Composable
fun SettingsScreenOverlay(
    profile: UserProfile,
    isCloudSynced: Boolean,
    youTubeConnected: Boolean,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onUpdatePref: (Map<String, Any?>) -> Unit,
    onSaveYouTubeCookies: (String) -> Boolean,
    onDisconnectYouTube: () -> Unit,
    onSignOut: () -> Unit
) {
    BackHandler(onBack = onBack)
    var showYouTubeWebLogin by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("settings_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Close settings")
                }
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineSmall
                )
            }

            LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 4.dp,
                    bottom = bottomPadding + 32.dp
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.testTag("settings_list")
            ) {
                // Account & Native YouTube Feed Section
                item {
                    SettingsSectionCard(
                        icon = Icons.Rounded.AutoAwesome,
                        title = "Account & Recommendations"
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (!profile.photoUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = profile.photoUrl,
                                    contentDescription = profile.displayName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(CircleShape)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(profile.displayName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    if (isCloudSynced) {
                                        "Google Cloud Sync active across devices"
                                    } else {
                                        "Saved locally on this device (no cloud sync)"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedButton(
                                onClick = onSignOut,
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.testTag("settings_sign_out_button")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isCloudSynced) "Sign Out" else "Switch")
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "YouTube.com Algorithmic Feed (InnerTube)",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                if (youTubeConnected) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = "Connected",
                                        tint = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Text(
                                text = if (youTubeConnected) {
                                    "Connected via on-device session signing (SAPISIDHASH). Your Home tab pulls your exact YouTube recommendations."
                                } else {
                                    "Optionally sign in to YouTube Web once to pull your exact YouTube.com algorithmic Home recommendations via InnerTube."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = { showYouTubeWebLogin = true },
                                    shape = RoundedCornerShape(18.dp),
                                    modifier = Modifier.testTag("connect_youtube_feed_button")
                                ) {
                                    Text(if (youTubeConnected) "Reconnect YouTube Feed" else "Connect YouTube Feed")
                                }
                                if (youTubeConnected) {
                                    FilledTonalButton(
                                        onClick = onDisconnectYouTube,
                                        shape = RoundedCornerShape(18.dp)
                                    ) {
                                        Text("Disconnect")
                                    }
                                }
                            }
                        }
                    }
                }

                // Appearance Section
                item {
                    SettingsSectionCard(
                        icon = Icons.Rounded.ColorLens,
                        title = "Material 3 Expressive Appearance"
                    ) {
                        Text(
                            text = "Theme Mode",
                            style = MaterialTheme.typography.labelLarge
                        )
                        val modes = ThemeMode.entries
                        val currentMode = profile.resolvedThemeMode()
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            modes.forEachIndexed { index, mode ->
                                SegmentedButton(
                                    selected = currentMode == mode,
                                    onClick = { onUpdatePref(mapOf("themeMode" to mode.name)) },
                                    shape = SegmentedButtonDefaults.itemShape(index, modes.size)
                                ) {
                                    Text(mode.name.lowercase().replaceFirstChar { it.uppercase() })
                                }
                            }
                        }

                        SettingsSwitchRow(
                            title = "Dynamic Material You Color",
                            subtitle = "Adapt surfaces and accents to your Android wallpaper",
                            checked = profile.dynamicColor,
                            onCheckedChange = { onUpdatePref(mapOf("dynamicColor" to it)) }
                        )
                        SettingsSwitchRow(
                            title = "AMOLED Pure Black",
                            subtitle = "True #000000 dark canvas for OLED displays",
                            checked = profile.amoledBlack,
                            onCheckedChange = { onUpdatePref(mapOf("amoledBlack" to it)) }
                        )
                    }
                }

                // Playback & Controls Section
                item {
                    SettingsSectionCard(
                        icon = Icons.Rounded.PlayCircle,
                        title = "Playback, PiP & Gestures"
                    ) {
                        SettingsPickerRow(
                            title = "Default Video Quality",
                            currentValue = profile.defaultQuality,
                            options = VideoQualityPref.entries.map { it.label },
                            onSelect = { onUpdatePref(mapOf("defaultQuality" to it)) }
                        )
                        SettingsPickerRow(
                            title = "Default Playback Speed",
                            currentValue = "${profile.defaultSpeed}x",
                            options = listOf("0.5", "0.75", "1.0", "1.25", "1.5", "1.75", "2.0", "2.5"),
                            displayTransform = { "${it}x" },
                            onSelect = { raw ->
                                raw.toDoubleOrNull()?.let { onUpdatePref(mapOf("defaultSpeed" to it)) }
                            }
                        )
                        SettingsSwitchRow(
                            title = "Background Audio Playback",
                            subtitle = "Keep audio playing with notification controls when app is minimized",
                            checked = profile.backgroundPlayback,
                            onCheckedChange = { onUpdatePref(mapOf("backgroundPlayback" to it)) }
                        )
                        SettingsSwitchRow(
                            title = "Auto Picture-in-Picture",
                            subtitle = "Automatically shrink video into floating PiP when leaving the app",
                            checked = profile.autoPip,
                            onCheckedChange = { onUpdatePref(mapOf("autoPip" to it)) }
                        )
                        SettingsSwitchRow(
                            title = "Swipe Brightness & Volume Gestures",
                            subtitle = "Drag vertically on left half for brightness, right half for volume",
                            checked = profile.swipeGesturesEnabled,
                            onCheckedChange = { onUpdatePref(mapOf("swipeGesturesEnabled" to it)) }
                        )
                        SettingsSwitchRow(
                            title = "Captions Enabled by Default",
                            subtitle = "Auto-load English or default subtitles when available",
                            checked = profile.captionsEnabled,
                            onCheckedChange = { onUpdatePref(mapOf("captionsEnabled" to it)) }
                        )
                        SettingsSwitchRow(
                            title = "Auto-Play Up Next",
                            subtitle = "Automatically play the next recommended video when playback ends",
                            checked = profile.autoPlayNext,
                            onCheckedChange = { onUpdatePref(mapOf("autoPlayNext" to it)) }
                        )
                    }
                }

                // SponsorBlock Section
                item {
                    SettingsSectionCard(
                        icon = Icons.Rounded.Shield,
                        title = "SponsorBlock"
                    ) {
                        SettingsSwitchRow(
                            title = "Enable SponsorBlock",
                            subtitle = "Fetch community sponsor timestamps and mark them on the scrubber",
                            checked = profile.sponsorBlockEnabled,
                            onCheckedChange = { onUpdatePref(mapOf("sponsorBlockEnabled" to it)) }
                        )

                        if (profile.sponsorBlockEnabled) {
                            val actionLabels = SponsorAction.entries.map { it.name }
                            SettingsPickerRow(
                                title = "Sponsors",
                                currentValue = SponsorAction.fromRaw(profile.sponsorAction).label,
                                options = actionLabels,
                                displayTransform = { SponsorAction.fromRaw(it).label },
                                onSelect = { onUpdatePref(mapOf("sponsorAction" to it)) }
                            )
                            SettingsPickerRow(
                                title = "Intros / Intermissions",
                                currentValue = SponsorAction.fromRaw(profile.introAction).label,
                                options = actionLabels,
                                displayTransform = { SponsorAction.fromRaw(it).label },
                                onSelect = { onUpdatePref(mapOf("introAction" to it)) }
                            )
                            SettingsPickerRow(
                                title = "Outros / Endcards",
                                currentValue = SponsorAction.fromRaw(profile.outroAction).label,
                                options = actionLabels,
                                displayTransform = { SponsorAction.fromRaw(it).label },
                                onSelect = { onUpdatePref(mapOf("outroAction" to it)) }
                            )
                            SettingsPickerRow(
                                title = "Self-Promotion",
                                currentValue = SponsorAction.fromRaw(profile.selfPromoAction).label,
                                options = actionLabels,
                                displayTransform = { SponsorAction.fromRaw(it).label },
                                onSelect = { onUpdatePref(mapOf("selfPromoAction" to it)) }
                            )
                            SettingsPickerRow(
                                title = "Interaction Reminders",
                                currentValue = SponsorAction.fromRaw(profile.interactionAction).label,
                                options = actionLabels,
                                displayTransform = { SponsorAction.fromRaw(it).label },
                                onSelect = { onUpdatePref(mapOf("interactionAction" to it)) }
                            )
                        }
                    }
                }

                // Extras Section
                item {
                    SettingsSectionCard(
                        icon = Icons.Rounded.Tune,
                        title = "Interface & Extras"
                    ) {
                        SettingsSwitchRow(
                            title = "Return YouTube Dislike",
                            subtitle = "Show dislike counts and like/dislike ratio bar on videos & Shorts",
                            checked = profile.returnDislikeEnabled,
                            onCheckedChange = { onUpdatePref(mapOf("returnDislikeEnabled" to it)) }
                        )
                        SettingsSwitchRow(
                            title = "Show Shorts Tab",
                            subtitle = "Include vertical Shorts player in bottom navigation",
                            checked = profile.showShortsTab,
                            onCheckedChange = { onUpdatePref(mapOf("showShortsTab" to it)) }
                        )
                    }
                }
            }
        }
    }

    if (showYouTubeWebLogin) {
        YouTubeSessionLoginDialog(
            onDismiss = { showYouTubeWebLogin = false },
            onCookiesCaptured = { cookies ->
                if (onSaveYouTubeCookies(cookies)) {
                    showYouTubeWebLogin = false
                }
            }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    icon: ImageVector,
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsPickerRow(
    title: String,
    currentValue: String,
    options: List<String>,
    displayTransform: (String) -> String = { it },
    onSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { expanded = true }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Text(
                text = currentValue,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { opt ->
                    DropdownMenuItem(
                        text = { Text(displayTransform(opt)) },
                        onClick = {
                            expanded = false
                            onSelect(opt)
                        }
                    )
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun YouTubeSessionLoginDialog(
    onDismiss: () -> Unit,
    onCookiesCaptured: (String) -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close login")
                    }
                    Text(
                        text = "Sign in to YouTube",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            val cm = CookieManager.getInstance()
                            cm.flush()
                            val cookies = cm.getCookie("https://www.youtube.com")
                                ?: cm.getCookie("https://m.youtube.com")
                                ?: ""
                            onCookiesCaptured(cookies)
                        },
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Text("Sync Feed")
                    }
                }

                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            val cm = CookieManager.getInstance()
                            cm.setAcceptCookie(true)
                            cm.setAcceptThirdPartyCookies(this, true)
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    val c = CookieManager.getInstance().getCookie("https://www.youtube.com")
                                    if (!c.isNullOrBlank() && (c.contains("SAPISID=") || c.contains("__Secure-3PAPISID="))) {
                                        if (url?.contains("youtube.com") == true && !url.contains("accounts.google.com")) {
                                            onCookiesCaptured(c)
                                        }
                                    }
                                }
                            }
                            loadUrl("https://accounts.google.com/ServiceLogin?service=youtube&continue=https://m.youtube.com/")
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
