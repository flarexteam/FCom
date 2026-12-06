package az.flare.fcom.profile

import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Orange = Color(0xFFFF8A00)
private val DeepOrange = Color(0xFFFF3D00)
private val AccentBrush = Brush.linearGradient(listOf(Orange, DeepOrange))

@Composable
fun ProfileScreen(defaultName: String = "", modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val store = remember { ProfileStore(context) }
    val initial = remember { store.load() }

    var name by remember { mutableStateOf(initial.name.ifBlank { defaultName }) }
    var bio by remember { mutableStateOf(initial.bio) }
    var instagram by remember { mutableStateOf(initial.instagram) }
    var telegram by remember { mutableStateOf(initial.telegram) }
    var website by remember { mutableStateOf(initial.website) }
    var avatarPath by remember { mutableStateOf(initial.avatarPath) }
    val code = initial.code

    fun current() = Profile(code, name.trim(), bio.trim(), instagram.trim(), telegram.trim(), website.trim(), avatarPath)

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val path = store.saveAvatar(uri)
            if (path != null) {
                avatarPath = path
                store.save(current())
            } else {
                Toast.makeText(context, "Şəkil oxunmadı", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val avatarBitmap = remember(avatarPath) {
        avatarPath?.let { BitmapFactory.decodeFile(it)?.asImageBitmap() }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(AccentBrush)
                .padding(start = 18.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = code,
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 4.sp
            )
            TextButton(onClick = {
                clipboard.setText(AnnotatedString(code))
                Toast.makeText(context, "Kod kopyalandı", Toast.LENGTH_SHORT).show()
            }) {
                Text("Kopyala", color = Color.White)
            }
        }

        Box(
            modifier = Modifier
                .size(124.dp)
                .border(3.dp, AccentBrush, CircleShape)
                .padding(6.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
            contentAlignment = Alignment.Center
        ) {
            if (avatarBitmap != null) {
                Image(
                    bitmap = avatarBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(112.dp)
                )
            } else {
                Text(
                    text = name.trim().firstOrNull()?.uppercase() ?: "+",
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Bold,
                    color = Orange
                )
            }
        }
        Text("Şəkli dəyiş", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)

        OutlinedTextField(
            value = name,
            onValueChange = { if (it.length <= 40) name = it },
            label = { Text("Ad") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = bio,
            onValueChange = { if (it.length <= 150) bio = it },
            label = { Text("Bio") },
            supportingText = { Text("${bio.length}/150") },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = instagram,
            onValueChange = { instagram = it },
            label = { Text("Instagram") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = telegram,
            onValueChange = { telegram = it },
            label = { Text("Telegram") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = website,
            onValueChange = { website = it },
            label = { Text("Sayt") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = {
                store.save(current())
                Toast.makeText(context, "Yadda saxlanıldı", Toast.LENGTH_SHORT).show()
            },
            colors = ButtonDefaults.buttonColors(containerColor = Orange, contentColor = Color.Black),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Yadda saxla", fontWeight = FontWeight.Bold)
        }
    }
}
