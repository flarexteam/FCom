package az.flare.fcom.ui

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import az.flare.fcom.AppConfig
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object GiphyClient {
    suspend fun fetch(query: String): List<String> = withContext(Dispatchers.IO) {
        val base = if (query.isBlank()) "https://api.giphy.com/v1/gifs/trending" else "https://api.giphy.com/v1/gifs/search"
        val q = if (query.isBlank()) "" else "&q=${URLEncoder.encode(query, "UTF-8")}"
        val conn = URL("$base?api_key=${AppConfig.GIPHY_API_KEY}&limit=30&rating=pg$q").openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            if (conn.responseCode != 200) throw IOException("http ${conn.responseCode}")
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val data = JSONObject(body).getJSONArray("data")
            (0 until data.length()).mapNotNull { i ->
                data.getJSONObject(i)
                    .optJSONObject("images")
                    ?.optJSONObject("fixed_height")
                    ?.optString("url")
                    ?.takeIf { it.isNotBlank() }
            }
        } finally {
            conn.disconnect()
        }
    }
}

@Composable
fun rememberGifLoader(): ImageLoader {
    val context = LocalContext.current
    return remember {
        ImageLoader.Builder(context)
            .components {
                if (Build.VERSION.SDK_INT >= 28) add(AnimatedImageDecoder.Factory()) else add(GifDecoder.Factory())
            }
            .build()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GifPicker(loader: ImageLoader, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    var gifs by remember { mutableStateOf<List<String>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val keyMissing = AppConfig.GIPHY_API_KEY.isBlank()

    LaunchedEffect(query) {
        if (keyMissing) return@LaunchedEffect
        if (query.isNotEmpty()) delay(400)
        loading = true
        error = null
        try {
            gifs = GiphyClient.fetch(query)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            gifs = emptyList()
            error = "Yüklənmədi. İnterneti yoxla."
        }
        loading = false
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.8f).padding(horizontal = 12.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("GIF axtar") },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Box(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                when {
                    keyMissing -> Text(
                        "Giphy API açarı AppConfig.kt faylında boşdur",
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    loading && gifs.isEmpty() -> CircularProgressIndicator()
                    error != null -> Text(error ?: "", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    gifs.isEmpty() -> Text("Nəticə yoxdur", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(gifs) { url ->
                            AsyncImage(
                                model = url,
                                contentDescription = null,
                                imageLoader = loader,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(110.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onPick(url) }
                            )
                        }
                    }
                }
            }
            Text(
                "Powered by GIPHY",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp).align(Alignment.CenterHorizontally)
            )
        }
    }
}
