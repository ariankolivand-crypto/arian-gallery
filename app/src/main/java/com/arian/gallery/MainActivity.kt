package com.arian.gallery

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

private val Night = Color(0xFF090A12)
private val TextMain = Color(0xFFF8F3FF)
private val TextSoft = Color(0xFFB8B0C7)
private val Violet = Color(0xFFC49AFF)
private val GlassBrush = Brush.verticalGradient(listOf(Color(0xEE393346), Color(0xE61D1C2A), Color(0xF0221C30)))
private val VelvetBrush = Brush.linearGradient(listOf(Color(0xFF70518D), Color(0xFF3B2C4E)))
private data class Media(val uri: Uri, val name: String, val album: String, val video: Boolean, val mime: String)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent { GalleryHome() }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun GalleryHome() {
    val context = LocalContext.current
    val permissions = remember {
        if (Build.VERSION.SDK_INT >= 34) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        else if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
    fun hasAccess() = permissions.any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    var allowed by remember { mutableStateOf(hasAccess()) }
    var media by remember { mutableStateOf(emptyList<Media>()) }
    var tab by remember { mutableIntStateOf(0) }
    var album by remember { mutableStateOf<String?>(null) }
    var opened by remember { mutableStateOf<Media?>(null) }
    var search by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var favorites by remember { mutableStateOf(context.getSharedPreferences("arian_gallery", 0).getStringSet("favorites", emptySet())?.toSet() ?: emptySet()) }
    var favoritesOnly by remember { mutableStateOf(false) }
    var videosOnly by remember { mutableStateOf(false) }
    var photosOnly by remember { mutableStateOf(false) }
    var sortOldest by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var selectionMode by remember { mutableStateOf(false) }
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    var infoItem by remember { mutableStateOf<Media?>(null) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { allowed = hasAccess() }

    suspend fun refresh() {
        if (!allowed) return
        media = withContext(Dispatchers.IO) {
            val result = mutableListOf<Media>()
            val collection = MediaStore.Files.getContentUri("external")
            val projection = arrayOf(MediaStore.Files.FileColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME, MediaStore.Files.FileColumns.MEDIA_TYPE, MediaStore.MediaColumns.MIME_TYPE)
            val selection = "${MediaStore.Files.FileColumns.MEDIA_TYPE}=? OR ${MediaStore.Files.FileColumns.MEDIA_TYPE}=?"
            val args = arrayOf(MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(), MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString())
            context.contentResolver.query(collection, projection, selection, args, "${MediaStore.MediaColumns.DATE_ADDED} DESC")?.use { c ->
                val id = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val name = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val bucket = c.getColumnIndexOrThrow(MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME)
                val type = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
                val mime = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                while (c.moveToNext()) {
                    val video = c.getInt(type) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                    val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    result.add(Media(ContentUris.withAppendedId(base, c.getLong(id)), c.getString(name) ?: "Media", c.getString(bucket) ?: "Other", video, c.getString(mime) ?: if (video) "video/*" else "image/*"))
                }
            }
            result
        }
    }
    LaunchedEffect(allowed) { if (allowed) runCatching { refresh() } }
    val visible = media.filter {
        (album == null || it.album == album) &&
        (!favoritesOnly || it.uri.toString() in favorites) &&
        (!videosOnly || it.video) &&
        (!photosOnly || !it.video) &&
        (query.isBlank() || it.name.contains(query, true) || it.album.contains(query, true))
    }.let { if (sortOldest) it.reversed() else it }
    fun toggleFavorite(item: Media) {
        favorites = if (item.uri.toString() in favorites) favorites - item.uri.toString() else favorites + item.uri.toString()
        context.getSharedPreferences("arian_gallery", 0).edit().putStringSet("favorites", favorites).apply()
    }
    MaterialTheme(colorScheme = darkColorScheme(primary = Violet, background = Night, surface = Color(0xFF211F2D), onSurface = TextMain, onPrimary = Color(0xFF1B1424))) {
        if (opened != null) {
            var zoom by remember(opened) { mutableFloatStateOf(1f) }
            Column(Modifier.fillMaxSize().background(Color.Black)) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { opened = null }) { Icon(Icons.Default.ArrowBack, null, tint = Color.White) }
                    Column(Modifier.weight(1f)) {
                        Text(opened!!.name, color = Color.White, maxLines = 1)
                        Text(opened!!.album, color = Color.LightGray, fontSize = 11.sp)
                    }
                    IconButton(onClick = { toggleFavorite(opened!!) }) { Icon(if (opened!!.uri.toString() in favorites) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null, tint = Color(0xFFFF91B8)) }
                    IconButton(onClick = { infoItem = opened }) { Icon(Icons.Default.Info, null, tint = Color.White) }
                    IconButton(onClick = {
                        val i = Intent(Intent.ACTION_SEND).apply { type = opened!!.mime; putExtra(Intent.EXTRA_STREAM, opened!!.uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                        runCatching { context.startActivity(Intent.createChooser(i, "Share")) }
                    }) { Icon(Icons.Default.Share, null, tint = Color.White) }
                }
                Box(Modifier.weight(1f).fillMaxWidth().pointerInput(opened) { detectTransformGestures { _, _, factor, _ -> zoom = (zoom * factor).coerceIn(1f, 5f) } }, contentAlignment = Alignment.Center) {
                    AsyncImage(opened!!.uri, opened!!.name, Modifier.fillMaxWidth().graphicsLayer { scaleX = zoom; scaleY = zoom }, contentScale = ContentScale.Fit)
                }
                Row(Modifier.fillMaxWidth().padding(18.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    FilledTonalButton(onClick = { val i = Intent(Intent.ACTION_EDIT).setDataAndType(opened!!.uri, opened!!.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION); runCatching { context.startActivity(i) } }) { Icon(Icons.Default.Edit, null); Spacer(Modifier.width(6.dp)); Text("Edit") }
                    FilledTonalButton(onClick = { infoItem = opened }) { Icon(Icons.Default.Info, null); Spacer(Modifier.width(6.dp)); Text("Details") }
                }
            }
        } else {
            Scaffold(
                containerColor = Night,
                topBar = {
                    Column(Modifier.fillMaxWidth().background(Night).statusBarsPadding().padding(horizontal = 18.dp, vertical = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(if (album != null) album!! else listOf("Arian Gallery", "Albums", "Collections", "Menu")[tab], color = TextMain, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                                Text("${visible.size} items · private gallery", color = TextSoft, fontSize = 12.sp)
                            }
                            IconButton(onClick = { search = !search; query = "" }) { Icon(Icons.Default.Search, null, tint = TextMain) }
                            if (selectionMode || selected.isNotEmpty()) {
                                Text("${selected.size}", color = Violet, fontWeight = FontWeight.Bold)
                                IconButton(onClick = { val allVisible = visible.map { it.uri.toString() }.toSet(); selected = if (allVisible.isNotEmpty() && selected.containsAll(allVisible)) emptySet() else allVisible }) { Icon(Icons.Default.SelectAll, null, tint = TextMain) }
                                IconButton(onClick = {
                                    val chosen = media.filter { it.uri.toString() in selected }
                                    val share = Intent(Intent.ACTION_SEND_MULTIPLE).apply { type = "*/*"; putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(chosen.map { it.uri })); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                                    runCatching { context.startActivity(Intent.createChooser(share, "Share selected")) }
                                }) { Icon(Icons.Default.Share, null, tint = TextMain) }
                                IconButton(onClick = { selected = emptySet(); selectionMode = false }) { Icon(Icons.Default.Close, null, tint = TextMain) }
                            } else {
                                if (tab == 0) IconButton(onClick = { selectionMode = true; selected = emptySet() }) { Icon(Icons.Default.Checklist, null, tint = TextMain) }
                                IconButton(onClick = { sortOldest = !sortOldest }) { Icon(Icons.Default.Sort, null, tint = TextMain) }
                                IconButton(onClick = { scope.launch { runCatching { refresh() } } }) { Icon(Icons.Default.Refresh, null, tint = TextMain) }
                            }
                        }
                        if (search) OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().animateContentSize(), placeholder = { Text("Search photos, videos and albums") }, singleLine = true, shape = RoundedCornerShape(22.dp))
                        if (album != null) TextButton(onClick = { album = null; tab = 0 }) { Icon(Icons.Default.ArrowBack, null); Text("All pictures") }
                        if (tab == 0) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 3.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = !photosOnly && !videosOnly && !favoritesOnly, onClick = { photosOnly = false; videosOnly = false; favoritesOnly = false }, label = { Text("All") })
                            FilterChip(selected = photosOnly, onClick = { photosOnly = true; videosOnly = false; favoritesOnly = false }, label = { Text("Photos") })
                            FilterChip(selected = videosOnly, onClick = { videosOnly = true; photosOnly = false; favoritesOnly = false }, label = { Text("Videos") })
                            FilterChip(selected = favoritesOnly, onClick = { favoritesOnly = !favoritesOnly; photosOnly = false; videosOnly = false }, label = { Text("Favorites") })
                        }
                    }
                },
                floatingActionButton = {
                    if (tab == 0 && gridState.firstVisibleItemIndex > 0) {
                        FloatingActionButton(onClick = { scope.launch { gridState.animateScrollToItem(0) } }, containerColor = Color(0xFF49365E), contentColor = Color.White) {
                            Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Scroll to top")
                        }
                    }
                },
                bottomBar = {
                    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 15.dp, vertical = 9.dp).shadow(22.dp, RoundedCornerShape(30.dp)).clip(RoundedCornerShape(30.dp)).background(GlassBrush).border(1.dp, Color(0x55FFFFFF), RoundedCornerShape(30.dp)).padding(5.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        val nav = listOf(Triple(Icons.Default.PhotoLibrary, "Pictures", 0), Triple(Icons.Default.Folder, "Albums", 1), Triple(Icons.Default.CollectionsBookmark, "Collections", 2), Triple(Icons.Default.Menu, "Menu", 3))
                        nav.forEach { (icon, label, index) ->
                            val active = tab == index
                            Column(Modifier.weight(1f).clip(RoundedCornerShape(27.dp)).background(if (active) VelvetBrush else Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))).clickable { tab = index; album = null; favoritesOnly = false; videosOnly = false; photosOnly = false; selected = emptySet(); selectionMode = false }.padding(vertical = 9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(icon, null, tint = if (active) Color.White else Color(0xFFC9C0D4), modifier = Modifier.size(23.dp))
                                Text(label, color = if (active) Color.White else Color(0xFFC9C0D4), fontSize = 10.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                            }
                        }
                    }
                }
            ) { padding ->
                when {
                    !allowed -> Column(Modifier.fillMaxSize().padding(padding).padding(25.dp), verticalArrangement = Arrangement.Center) {
                        Icon(Icons.Default.PhotoLibrary, null, tint = Violet, modifier = Modifier.size(54.dp))
                        Text("اجازه دسترسی به عکس‌ها و ویدیوها لازم است.", color = TextMain, fontSize = 18.sp)
                        Spacer(Modifier.height(14.dp))
                        VelvetButton("اجازه دسترسی") { request.launch(permissions) }
                    }
                    tab == 1 -> {
                        val albums = media.groupBy { it.album }.toList().sortedByDescending { it.second.size }
                        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(14.dp)) {
                            items(albums, key = { it.first }) { (name, entries) ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(22.dp)).background(Color(0xFF201E2C)).clickable { album = name; tab = 0 }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    AsyncImage(entries.first().uri, name, Modifier.size(82.dp).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Crop)
                                    Column(Modifier.padding(start = 14.dp).weight(1f)) { Text(name, color = TextMain, fontWeight = FontWeight.SemiBold); Text("${entries.size} photos and videos", color = TextSoft, fontSize = 12.sp) }
                                    Icon(Icons.Default.ChevronRight, null, tint = TextSoft)
                                }
                            }
                        }
                    }
                    tab == 2 -> Column(Modifier.fillMaxSize().padding(padding).padding(18.dp)) {
                        Text("Your collections", color = TextMain, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(12.dp))
                        CollectionTile("Favorites", "${favorites.size} saved items", Icons.Default.Favorite) { tab = 0; favoritesOnly = true }
                        CollectionTile("Videos", "${media.count { it.video }} videos", Icons.Default.VideoLibrary) { tab = 0; videosOnly = true }
                        CollectionTile("Recently added", "${media.size} items", Icons.Default.Schedule) { tab = 0 }
                    }
                    tab == 3 -> Column(Modifier.fillMaxSize().padding(padding).padding(18.dp)) {
                        Text("Gallery tools", color = TextMain, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(12.dp))
                        CollectionTile("Favorites", "View saved photos and videos", Icons.Default.Favorite) { tab = 0; favoritesOnly = true }
                        CollectionTile("Videos", "Browse all videos", Icons.Default.VideoLibrary) { tab = 0; videosOnly = true }
                        CollectionTile("Refresh library", "Scan your device again", Icons.Default.Refresh) { kotlinx.coroutines.MainScope().launch { runCatching { refresh() } } }
                        CollectionTile("Select items", "Choose multiple photos with one tap", Icons.Default.CheckCircle) { tab = 0; selectionMode = true; selected = emptySet() }
                    }
                    visible.isEmpty() -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { Text("No media found", color = TextSoft) }
                    else -> LazyVerticalGrid(GridCells.Adaptive(minSize = 112.dp), Modifier.fillMaxSize().padding(padding).animateContentSize(), state = gridState, contentPadding = PaddingValues(horizontal = 5.dp, vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        items(visible, key = { it.uri.toString() }) { item ->
                            val isSelected = item.uri.toString() in selected
                            val tileScale by animateFloatAsState(if (isSelected) 0.96f else 1f, label = "tile-selection")
                            Box(Modifier.fillMaxWidth().animateItemPlacement().graphicsLayer { scaleX = tileScale; scaleY = tileScale }.aspectRatio(0.84f).clip(RoundedCornerShape(15.dp)).combinedClickable(
                                onClick = {
                                    if (selectionMode || selected.isNotEmpty()) {
                                        selected = if (isSelected) selected - item.uri.toString() else selected + item.uri.toString()
                                        if (selected.isEmpty()) selectionMode = false
                                    } else opened = item
                                },
                                onLongClick = { selectionMode = true; selected = selected + item.uri.toString() }
                            )) {
                                AsyncImage(item.uri, item.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                if (item.video) Icon(Icons.Default.PlayCircle, null, tint = Color.White, modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp))
                                if (item.uri.toString() in favorites) Icon(Icons.Default.Favorite, null, tint = Color(0xFFFF91B8), modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).size(16.dp))
                                androidx.compose.animation.AnimatedVisibility(isSelected, Modifier.align(Alignment.TopEnd).padding(5.dp)) {
                                    Icon(Icons.Default.CheckCircle, null, tint = Violet, modifier = Modifier.size(22.dp))
                                }
                            }
                        }
                    }
                }
            }
            if (infoItem != null) ModalBottomSheet(onDismissRequest = { infoItem = null }, containerColor = Color(0xFF242131)) {
                Column(Modifier.padding(20.dp)) {
                    Text("File information", color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(12.dp))
                    Text("Name: ${infoItem!!.name}", color = TextMain)
                    Text("Album: ${infoItem!!.album}", color = TextSoft)
                    Text("Type: ${infoItem!!.mime}", color = TextSoft)
                    Spacer(Modifier.height(20.dp))
                }
            }
        }
    }
}

@Composable
private fun CollectionTile(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(20.dp)).background(Brush.horizontalGradient(listOf(Color(0xFF30283E), Color(0xFF1C1B29)))).clickable(onClick = action).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Violet, modifier = Modifier.size(26.dp))
        Column(Modifier.padding(start = 14.dp).weight(1f)) { Text(title, color = TextMain, fontWeight = FontWeight.SemiBold); Text(subtitle, color = TextSoft, fontSize = 12.sp) }
        Icon(Icons.Default.ChevronRight, null, tint = TextSoft)
    }
}

@Composable
private fun VelvetButton(label: String, action: () -> Unit) {
    Box(Modifier.shadow(12.dp, RoundedCornerShape(22.dp)).clip(RoundedCornerShape(22.dp)).background(VelvetBrush).clickable(onClick = action).padding(horizontal = 22.dp, vertical = 13.dp)) {
        Text(label, color = Color.White, fontWeight = FontWeight.SemiBold)
    }
}
