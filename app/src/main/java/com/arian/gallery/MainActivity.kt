package com.arian.gallery

import android.Manifest
import android.content.ContentUris
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage

private data class GalleryMedia(val uri: Uri, val name: String)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { GalleryScreen() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GalleryScreen() {
    val context = LocalContext.current
    val permissions = remember {
        when {
            Build.VERSION.SDK_INT >= 34 -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            )
            Build.VERSION.SDK_INT >= 33 -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO
            )
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }
    fun hasAccess(): Boolean = permissions.any {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }
    var allowed by remember { mutableStateOf(hasAccess()) }
    var media by remember { mutableStateOf(emptyList<GalleryMedia>()) }
    var selected by remember { mutableStateOf<GalleryMedia?>(null) }
    var favorites by remember { mutableStateOf(setOf<String>()) }
    val request = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { allowed = hasAccess() }

    LaunchedEffect(allowed) {
        if (allowed) {
            media = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val result = mutableListOf<GalleryMedia>()
                val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                val projection = arrayOf(
                    MediaStore.Images.Media._ID,
                    MediaStore.Images.Media.DISPLAY_NAME
                )
                context.contentResolver.query(
                    collection, projection, null, null,
                    "${MediaStore.Images.Media.DATE_ADDED} DESC"
                )?.use { cursor ->
                    val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                    val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                    while (cursor.moveToNext()) {
                        result += GalleryMedia(
                            ContentUris.withAppendedId(collection, cursor.getLong(idColumn)),
                            cursor.getString(nameColumn) ?: "Photo"
                        )
                    }
                }
                result
            }
        }
    }

    MaterialTheme {
        if (selected != null) {
            Column(Modifier.fillMaxSize()) {
                TextButton(onClick = { selected = null }) { Text("Back to gallery") }
                AsyncImage(
                    model = selected!!.uri,
                    contentDescription = selected!!.name,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
            }
        } else {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text("Arian Gallery") },
                        actions = {
                            IconButton(onClick = {
                                favorites = if (favorites.isEmpty()) media.take(1).map { it.uri.toString() }.toSet() else emptySet()
                            }) { Icon(Icons.Default.Favorite, contentDescription = "Favorites") }
                        }
                    )
                }
            ) { padding ->
                if (!allowed) {
                    Column(Modifier.fillMaxSize().padding(padding).padding(24.dp)) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null)
                        Text("اجازه دسترسی به عکس‌ها برای نمایش گالری لازم است.")
                        Button(onClick = { request.launch(permissions) }) { Text("اجازه دسترسی") }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.fillMaxSize().padding(padding),
                        contentPadding = PaddingValues(2.dp)
                    ) {
                        items(media, key = { it.uri.toString() }) { item ->
                            AsyncImage(
                                model = item.uri,
                                contentDescription = item.name,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .padding(1.dp)
                                    .clickable { selected = item },
                                contentScale = ContentScale.Crop
                            )
                        }
                    }
                }
            }
        }
    }
}
