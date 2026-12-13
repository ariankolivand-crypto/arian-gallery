package com.arian.gallery

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Bg = Color(0xFF080B13)
private val Panel = Color(0xFF171D2A)
private val Panel2 = Color(0xFF222B3C)
private val Ink = Color(0xFFF4F6FC)
private val Muted = Color(0xFFA8B2C4)
private val Accent = Color(0xFF8CB8FF)
private val Accent2 = Color(0xFFB7A1FF)
private data class MediaItem(val uri: Uri, val name: String, val album: String, val video: Boolean, val mime: String, val date: Long, val size: Long)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent { MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = Panel, onSurface = Ink)) { GalleryApp() } }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun GalleryApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("arian_gallery_v12", 0) }
    val permissionList = remember {
        if (Build.VERSION.SDK_INT >= 34) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        else if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
    fun hasPermission() = permissionList.any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    var permitted by remember { mutableStateOf(hasPermission()) }
    var library by remember { mutableStateOf(emptyList<MediaItem>()) }
    var page by remember { mutableStateOf("Photos") }
    var currentAlbum by remember { mutableStateOf<String?>(null) }
    var current by remember { mutableStateOf<MediaItem?>(null) }
    var editing by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("All") }
    var sortNewest by remember { mutableStateOf(true) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var selecting by remember { mutableStateOf(false) }
    var favorites by remember { mutableStateOf(prefs.getStringSet("favorites", emptySet())?.toSet() ?: emptySet()) }
    var info by remember { mutableStateOf<MediaItem?>(null) }
    var slideShow by remember { mutableStateOf(false) }
    val grid = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permitted = hasPermission() }

    suspend fun scan() {
        if (!permitted) return
        library = withContext(Dispatchers.IO) {
            val rows = mutableListOf<MediaItem>()
            val collection = MediaStore.Files.getContentUri("external")
            val projection = arrayOf(MediaStore.Files.FileColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME, MediaStore.Files.FileColumns.MEDIA_TYPE, MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.DATE_ADDED, MediaStore.MediaColumns.SIZE)
            val where = "${MediaStore.Files.FileColumns.MEDIA_TYPE}=? OR ${MediaStore.Files.FileColumns.MEDIA_TYPE}=?"
            val args = arrayOf(MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(), MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString())
            context.contentResolver.query(collection, projection, where, args, "${MediaStore.MediaColumns.DATE_ADDED} DESC")?.use { c ->
                val id = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val name = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val bucket = c.getColumnIndexOrThrow(MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME)
                val type = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
                val mime = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                val date = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                val size = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                while (c.moveToNext()) {
                    val video = c.getInt(type) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                    val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    rows.add(MediaItem(ContentUris.withAppendedId(base, c.getLong(id)), c.getString(name) ?: "Media", c.getString(bucket) ?: "Other", video, c.getString(mime) ?: if (video) "video/*" else "image/*", c.getLong(date), c.getLong(size)))
                }
            }
            rows
        }
    }
    LaunchedEffect(permitted) { if (permitted) runCatching { scan() } }
    LaunchedEffect(slideShow, current) {
        if (slideShow && current != null) {
            val photos = library.filter { !it.video }
            while (slideShow && photos.isNotEmpty()) {
                delay(2800)
                val index = photos.indexOfFirst { it.uri == current?.uri }
                current = photos[(index + 1).mod(photos.size)]
            }
        }
    }
    val shown = library.filter { item ->
        (currentAlbum == null || item.album == currentAlbum) &&
        (filter != "Favorites" || item.uri.toString() in favorites) &&
        (filter != "Videos" || item.video) && (filter != "Photos" || !item.video) &&
        (query.isBlank() || item.name.contains(query, true) || item.album.contains(query, true))
    }.let { if (sortNewest) it else it.reversed() }

    fun persistFavorites(next: Set<String>) {
        favorites = next
        prefs.edit().putStringSet("favorites", next).apply()
    }
    fun share(items: List<MediaItem>) {
        if (items.isEmpty()) return
        val intent = if (items.size == 1) Intent(Intent.ACTION_SEND).apply { type = items[0].mime; putExtra(Intent.EXTRA_STREAM, items[0].uri) }
        else Intent(Intent.ACTION_SEND_MULTIPLE).apply { type = "*/*"; putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(items.map { it.uri })) }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { context.startActivity(Intent.createChooser(intent, "Share")) }
    }

    if (current != null) {
        if (editing && !current!!.video) {
            PhotoEditor(current!!, onClose = { editing = false }, onSaved = { editing = false; scope.launch { scan() } })
        } else {
            var zoom by remember(current) { mutableFloatStateOf(1f) }
            var offsetX by remember(current) { mutableFloatStateOf(0f) }
            var offsetY by remember(current) { mutableFloatStateOf(0f) }
            Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { slideShow = false; current = null }) { Icon(Icons.Default.ArrowBack, null, tint = Ink) }
                    Column(Modifier.weight(1f)) {
                        Text(current!!.name, color = Ink, maxLines = 1, fontWeight = FontWeight.SemiBold)
                        Text(current!!.album, color = Muted, fontSize = 11.sp)
                    }
                    IconButton(onClick = { persistFavorites(if (current!!.uri.toString() in favorites) favorites - current!!.uri.toString() else favorites + current!!.uri.toString()) }) {
                        Icon(if (current!!.uri.toString() in favorites) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null, tint = Color(0xFFFF83A7))
                    }
                    IconButton(onClick = { info = current }) { Icon(Icons.Default.Info, null, tint = Ink) }
                    IconButton(onClick = { share(listOf(current!!)) }) { Icon(Icons.Default.Share, null, tint = Ink) }
                    if (!current!!.video) IconButton(onClick = { editing = true }) { Icon(Icons.Default.Edit, null, tint = Accent) }
                }
                Box(Modifier.weight(1f).fillMaxWidth().pointerInput(current) {
                    detectTransformGestures { centroid, pan, scale, _ ->
                        zoom = (zoom * scale).coerceIn(1f, 6f)
                        offsetX += pan.x
                        offsetY += pan.y
                    }
                }.pointerInput(current, slideShow) {
                    var dx = 0f
                    detectDragGestures(onDragEnd = {
                        if (zoom <= 1.05f && kotlin.math.abs(dx) > 85f) {
                            val photos = library.filter { it.video == current!!.video }
                            val idx = photos.indexOfFirst { it.uri == current!!.uri }
                            val next = if (dx < 0) idx + 1 else idx - 1
                            if (next in photos.indices) current = photos[next]
                        }
                        dx = 0f
                    }) { change, drag -> dx += drag.x; change.consume() }
                }, contentAlignment = Alignment.Center) {
                    if (current!!.video) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.PlayCircle, null, tint = Accent, modifier = Modifier.size(64.dp))
                            Text("Play video", color = Ink)
                            Button(onClick = {
                                val i = Intent(Intent.ACTION_VIEW).setDataAndType(current!!.uri, current!!.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                runCatching { context.startActivity(i) }
                            }) { Text("Open video player") }
                        }
                    } else AsyncImage(current!!.uri, current!!.name, Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = offsetX; translationY = offsetY }, contentScale = ContentScale.Fit)
                }
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { val p = library.filter { it.video == current!!.video }; val i = p.indexOfFirst { it.uri == current!!.uri }; if (i > 0) current = p[i - 1] }) { Icon(Icons.Default.ChevronLeft, null); Text("Previous") }
                    FilledTonalButton(onClick = { slideShow = !slideShow }) { Icon(if (slideShow) Icons.Default.Pause else Icons.Default.Slideshow, null); Spacer(Modifier.width(6.dp)); Text(if (slideShow) "Pause" else "Slideshow") }
                    TextButton(onClick = { val p = library.filter { it.video == current!!.video }; val i = p.indexOfFirst { it.uri == current!!.uri }; if (i < p.lastIndex) current = p[i + 1] }) { Text("Next"); Icon(Icons.Default.ChevronRight, null) }
                }
            }
        }
    } else {
        Scaffold(
            containerColor = Bg,
            topBar = {
                Column(Modifier.fillMaxWidth().background(Bg).statusBarsPadding().padding(horizontal = 16.dp, vertical = 9.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(currentAlbum ?: page, color = Ink, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                            Text("${shown.size} items · Arian Gallery", color = Muted, fontSize = 12.sp)
                        }
                        IconButton(onClick = { searchOpen = !searchOpen; query = "" }) { Icon(Icons.Default.Search, null, tint = Ink) }
                        if (selecting) {
                            Text("${selected.size}", color = Accent, fontWeight = FontWeight.Bold)
                            IconButton(onClick = { val all = shown.map { it.uri.toString() }.toSet(); selected = if (all.isNotEmpty() && selected.containsAll(all)) emptySet() else all }) { Icon(Icons.Default.SelectAll, null, tint = Ink) }
                            IconButton(onClick = { share(library.filter { it.uri.toString() in selected }) }) { Icon(Icons.Default.Share, null, tint = Ink) }
                            IconButton(onClick = { selecting = false; selected = emptySet() }) { Icon(Icons.Default.Close, null, tint = Ink) }
                        } else {
                            IconButton(onClick = { selecting = true; selected = emptySet() }) { Icon(Icons.Default.Checklist, null, tint = Ink) }
                            IconButton(onClick = { sortNewest = !sortNewest }) { Icon(Icons.Default.Sort, null, tint = Ink) }
                            IconButton(onClick = { scope.launch { scan() } }) { Icon(Icons.Default.Refresh, null, tint = Ink) }
                        }
                    }
                    AnimatedVisibility(searchOpen) {
                        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(top = 8.dp).animateContentSize(), placeholder = { Text("Search photos, videos, albums") }, singleLine = true, shape = RoundedCornerShape(20.dp))
                    }
                    if (currentAlbum != null) TextButton(onClick = { currentAlbum = null; page = "Photos" }) { Icon(Icons.Default.ArrowBack, null); Text("All photos") }
                    if (page == "Photos") Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("All", "Photos", "Videos", "Favorites").forEach { label ->
                            FilterChip(selected = filter == label, onClick = { filter = label }, label = { Text(label) })
                        }
                    }
                }
            },
            bottomBar = {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 7.dp).shadow(20.dp, RoundedCornerShape(28.dp)).clip(RoundedCornerShape(28.dp)).background(Brush.verticalGradient(listOf(Color(0xFF29364A), Color(0xFF151D2B)))).border(1.dp, Color(0x335E9BFF), RoundedCornerShape(28.dp)).padding(5.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    listOf(Triple(Icons.Default.PhotoLibrary, "Photos", "Photos"), Triple(Icons.Default.Folder, "Albums", "Albums"), Triple(Icons.Default.CollectionsBookmark, "Stories", "Stories"), Triple(Icons.Default.Menu, "More", "More")).forEach { (icon, label, key) ->
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(22.dp)).background(if (page == key) Color(0xFF49658C) else Color.Transparent).clickable { page = key; currentAlbum = null; selecting = false; selected = emptySet() }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(icon, null, tint = if (page == key) Color.White else Muted, modifier = Modifier.size(22.dp))
                            Text(label, color = if (page == key) Color.White else Muted, fontSize = 10.sp)
                        }
                    }
                }
            },
            floatingActionButton = {
                if (page == "Photos" && grid.firstVisibleItemIndex > 0) FloatingActionButton(onClick = { scope.launch { grid.animateScrollToItem(0) } }, containerColor = Panel2, contentColor = Ink) { Icon(Icons.Default.KeyboardArrowUp, null) }
            }
        ) { padding ->
            when {
                !permitted -> Column(Modifier.fillMaxSize().padding(padding).padding(25.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.PhotoLibrary, null, tint = Accent, modifier = Modifier.size(60.dp))
                    Text("Allow access to photos and videos", color = Ink, fontSize = 19.sp)
                    Button(onClick = { permissionLauncher.launch(permissionList) }) { Text("Grant access") }
                }
                page == "Albums" -> {
                    val albums = library.groupBy { it.album }.toList().sortedByDescending { it.second.size }
                    LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(14.dp)) {
                        items(albums, key = { it.first }) { (name, entries) ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(20.dp)).background(Panel).clickable { currentAlbum = name; page = "Photos" }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                AsyncImage(entries.first().uri, name, Modifier.size(84.dp).clip(RoundedCornerShape(15.dp)), contentScale = ContentScale.Crop)
                                Column(Modifier.padding(start = 13.dp).weight(1f)) { Text(name, color = Ink, fontWeight = FontWeight.SemiBold); Text("${entries.size} items", color = Muted, fontSize = 12.sp) }
                                Icon(Icons.Default.ChevronRight, null, tint = Muted)
                            }
                        }
                    }
                }
                page == "Stories" -> Column(Modifier.fillMaxSize().padding(padding).padding(18.dp)) {
                    Text("Memories", color = Ink, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                    Text("Browse your photos by date and create a slideshow.", color = Muted)
                    Spacer(Modifier.height(12.dp))
                    library.groupBy { SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date(it.date * 1000)) }.forEach { (month, entries) ->
                        GalleryRow(month, "${entries.size} photos and videos", Icons.Default.CalendarMonth) { entries.firstOrNull()?.let { current = it } }
                    }
                }
                page == "More" -> Column(Modifier.fillMaxSize().padding(padding).padding(18.dp)) {
                    Text("Gallery tools", color = Ink, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                    GalleryRow("Favorites", "${favorites.size} saved items", Icons.Default.Favorite) { page = "Photos"; filter = "Favorites" }
                    GalleryRow("Recently added", "${library.size} items", Icons.Default.Schedule) { page = "Photos"; filter = "All"; sortNewest = true }
                    GalleryRow("Select multiple", "Select, share or manage items", Icons.Default.Checklist) { page = "Photos"; selecting = true }
                    GalleryRow("Refresh library", "Scan for new media", Icons.Default.Refresh) { scope.launch { scan() } }
                }
                shown.isEmpty() -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { Text("No media found", color = Muted) }
                else -> LazyVerticalGrid(GridCells.Adaptive(minSize = 112.dp), Modifier.fillMaxSize().padding(padding), state = grid, contentPadding = PaddingValues(5.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    items(shown, key = { it.uri.toString() }) { item ->
                        val key = item.uri.toString()
                        val checked = key in selected
                        val scale by animateFloatAsState(if (checked) .94f else 1f, animationSpec = tween(180), label = "selection")
                        Box(Modifier.fillMaxWidth().animateItemPlacement().graphicsLayer { scaleX = scale; scaleY = scale }.aspectRatio(.82f).clip(RoundedCornerShape(13.dp)).combinedClickable(
                            onClick = { if (selecting) selected = if (checked) selected - key else selected + key else current = item },
                            onLongClick = { selecting = true; selected = selected + key }
                        )) {
                            AsyncImage(item.uri, item.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            if (item.video) Icon(Icons.Default.PlayCircle, null, tint = Color.White, modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp))
                            if (key in favorites) Icon(Icons.Default.Favorite, null, tint = Color(0xFFFF83A7), modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(17.dp))
                            AnimatedVisibility(checked, Modifier.align(Alignment.TopStart).padding(6.dp)) { Icon(Icons.Default.CheckCircle, null, tint = Accent, modifier = Modifier.size(23.dp)) }
                        }
                    }
                }
            }
        }
    }
    if (info != null) ModalBottomSheet(onDismissRequest = { info = null }, containerColor = Panel) {
        Column(Modifier.padding(20.dp)) {
            Text("Details", color = Ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(info!!.name, color = Ink)
            Text("Album: ${info!!.album}", color = Muted)
            Text("Type: ${info!!.mime}", color = Muted)
            Text("Size: ${"%.2f".format(info!!.size / 1048576f)} MB", color = Muted)
            Text("Date: ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(info!!.date * 1000))}", color = Muted)
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun GalleryRow(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(18.dp)).background(Panel).clickable(onClick = action).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Accent, modifier = Modifier.size(25.dp))
        Column(Modifier.padding(start = 13.dp).weight(1f)) { Text(title, color = Ink, fontWeight = FontWeight.SemiBold); Text(subtitle, color = Muted, fontSize = 12.sp) }
        Icon(Icons.Default.ChevronRight, null, tint = Muted)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PhotoEditor(item: MediaItem, onClose: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var bitmap by remember(item) { mutableStateOf<Bitmap?>(null) }
    var brightness by remember { mutableFloatStateOf(0f) }
    var saturation by remember { mutableFloatStateOf(1f) }
    var contrast by remember { mutableFloatStateOf(1f) }
    var rotation by remember { mutableIntStateOf(0) }
    var cropSquare by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    LaunchedEffect(item) { bitmap = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(item.uri)?.use { BitmapFactory.decodeStream(it) } } }
    val source = bitmap
    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Default.Close, null, tint = Ink) }
            Text("Photo editor", color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(enabled = source != null && !saving, onClick = {
                saving = true
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        runCatching {
                            val original = source!!
                            val w = original.width; val h = original.height
                            val left = if (cropSquare && w > h) (w - h) / 2 else 0
                            val top = if (cropSquare && h > w) (h - w) / 2 else 0
                            val sideW = if (cropSquare) minOf(w, h) else w
                            val sideH = if (cropSquare) minOf(w, h) else h
                            val cropped = Bitmap.createBitmap(original, left, top, sideW, sideH)
                            val matrix = android.graphics.Matrix().apply { postRotate(rotation.toFloat()) }
                            val rotated = Bitmap.createBitmap(cropped, 0, 0, cropped.width, cropped.height, matrix, true)
                            val out = Bitmap.createBitmap(rotated.width, rotated.height, Bitmap.Config.ARGB_8888)
                            val canvas = Canvas(out)
                            val cm = ColorMatrix().apply { setSaturation(saturation) }
                            val c = contrast
                            val b = brightness
                            val adjustment = ColorMatrix(floatArrayOf(c,0f,0f,0f,b, 0f,c,0f,0f,b, 0f,0f,c,0f,b, 0f,0f,0f,1f,0f))
                            cm.postConcat(adjustment)
                            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { colorFilter = ColorMatrixColorFilter(cm) }
                            canvas.drawBitmap(rotated, 0f, 0f, paint)
                            val values = ContentValues().apply {
                                put(MediaStore.Images.Media.DISPLAY_NAME, "ArianEdit_${System.currentTimeMillis()}.jpg")
                                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                                if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Arian Gallery")
                            }
                            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: error("Cannot create output file")
                            context.contentResolver.openOutputStream(uri)?.use { stream -> if (!out.compress(Bitmap.CompressFormat.JPEG, 95, stream)) error("Save failed") } ?: error("Cannot open output")
                            out.recycle(); if (rotated !== cropped) rotated.recycle(); if (cropped !== original) cropped.recycle()
                            uri
                        }
                    }
                    saving = false
                    message = if (result.isSuccess) "Saved to Pictures/Arian Gallery" else "Could not save: ${result.exceptionOrNull()?.message ?: "unknown error"}"
                    if (result.isSuccess) { delay(900); onSaved() }
                }
            }) { Text(if (saving) "Saving…" else "Save copy") }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(22.dp)).background(Color.Black), contentAlignment = Alignment.Center) {
            if (source == null) CircularProgressIndicator(color = Accent)
            else {
                val cm = ColorMatrix().apply { setSaturation(saturation); postConcat(ColorMatrix(floatArrayOf(contrast,0f,0f,0f,brightness, 0f,contrast,0f,0f,brightness, 0f,0f,contrast,0f,brightness, 0f,0f,0f,1f,0f))) }
                androidx.compose.foundation.Image(source.asImageBitmap(), null, Modifier.fillMaxSize().graphicsLayer { rotationZ = rotation.toFloat() }, contentScale = if (cropSquare) ContentScale.Crop else ContentScale.Fit, colorFilter = androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix(cm.array)))
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).verticalScroll(rememberScrollState())) {
            Text("Brightness", color = Ink); Slider(brightness, { brightness = it }, valueRange = -100f..100f)
            Text("Contrast", color = Ink); Slider(contrast, { contrast = it }, valueRange = .5f..1.8f)
            Text("Saturation", color = Ink); Slider(saturation, { saturation = it }, valueRange = 0f..2f)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                FilledTonalButton(onClick = { rotation = (rotation + 90) % 360 }) { Icon(Icons.Default.RotateRight, null); Text("Rotate") }
                FilledTonalButton(onClick = { cropSquare = !cropSquare }) { Icon(Icons.Default.Crop, null); Text(if (cropSquare) "Original crop" else "Square crop") }
                FilledTonalButton(onClick = { brightness = 0f; contrast = 1f; saturation = 1f; rotation = 0; cropSquare = false }) { Icon(Icons.Default.RestartAlt, null); Text("Reset") }
            }
            if (message.isNotBlank()) Text(message, color = Accent, modifier = Modifier.padding(vertical = 8.dp))
            Spacer(Modifier.height(10.dp))
        }
    }
}
