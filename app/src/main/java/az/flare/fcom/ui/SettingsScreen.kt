package az.flare.fcom.ui

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, onLogout: () -> Unit) {
    val context = LocalContext.current
    BackHandler(onBack = onBack)

    val wallpaperPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && !AppSettings.setCustomWallpaper(context, uri)) {
            Toast.makeText(context, "Şəkil oxunmadı", Toast.LENGTH_SHORT).show()
        }
    }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) AppSettings.setLiveLocation(true)
        else Toast.makeText(context, "Lokasiya icazəsi lazımdır", Toast.LENGTH_SHORT).show()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Parametrlər") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) }
                }
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
            SectionTitle("Görünüş")
            ChipRow {
                ThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = AppSettings.themeMode == mode,
                        onClick = { AppSettings.setTheme(mode) },
                        label = { Text(mode.label) }
                    )
                }
            }

            SectionTitle("Çat divar kağızı")
            ChipRow {
                Wallpaper.entries.forEach { w ->
                    FilterChip(
                        selected = AppSettings.wallpaper == w,
                        onClick = {
                            if (w == Wallpaper.CUSTOM) {
                                wallpaperPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            } else {
                                AppSettings.setWallpaper(w)
                            }
                        },
                        label = { Text(w.label) }
                    )
                }
            }

            SectionTitle("Beta funksiyalar (eksperimental)")
            ListItem(
                headlineContent = { Text("Canlı lokasiya izləmə") },
                supportingContent = { Text("Lokasiya icazəsi tələb olunur") },
                trailingContent = {
                    Switch(
                        checked = AppSettings.liveLocation,
                        onCheckedChange = { on ->
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.ACCESS_FINE_LOCATION
                            ) == PackageManager.PERMISSION_GRANTED
                            when {
                                !on -> AppSettings.setLiveLocation(false)
                                granted -> AppSettings.setLiveLocation(true)
                                else -> locationPermission.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                            }
                        }
                    )
                }
            )
            ListItem(
                headlineContent = { Text("Tətbiq ikonu") },
                supportingContent = { Text("Standart") }
            )

            SectionTitle("Hesab")
            ListItem(
                headlineContent = { Text("Çıxış", color = MaterialTheme.colorScheme.error) },
                modifier = Modifier.clickable(onClick = onLogout)
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp),
        fontWeight = FontWeight.Bold,
        color = Orange
    )
}

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) { content() }
}
