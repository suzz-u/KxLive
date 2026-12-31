package com.suzzu.kxlive

import android.content.ClipData
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.provider.MediaStore
import android.util.LruCache
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

private data class HistoryPhoto(
    val key: String,
    val name: String,
    val uri: Uri,
    val dateMs: Long,
    val sizeBytes: Long,
)

/** 端末に保存された Pictures/KxLive の写真を読み込む。 */
private object HistoryStore {
    private const val MAX_THUMB_PX = 320
    private const val MAX_FULL_PX = 2560
    private const val THUMB_CACHE_COUNT = 48
    private val thumbCache = LruCache<String, Bitmap>(THUMB_CACHE_COUNT)

    fun cachedThumb(key: String): Bitmap? = thumbCache.get(key)

    fun loadThumbnail(context: Context, photo: HistoryPhoto): Bitmap? {
        thumbCache.get(photo.key)?.let { return it }
        val bmp = decodeSampled(context, photo, MAX_THUMB_PX) ?: return null
        thumbCache.put(photo.key, bmp)
        return bmp
    }

    fun loadFull(context: Context, photo: HistoryPhoto): Bitmap? =
        decodeSampled(context, photo, MAX_FULL_PX)

    fun loadPhotos(context: Context): List<HistoryPhoto> {
        val out = ArrayList<HistoryPhoto>()
        val seenNames = HashSet<String>()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val projection = arrayOf(
                    MediaStore.Images.Media._ID,
                    MediaStore.Images.Media.DISPLAY_NAME,
                    MediaStore.Images.Media.DATE_MODIFIED,
                    MediaStore.Images.Media.SIZE,
                )
                val selection = "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?"
                val args = arrayOf(Environment.DIRECTORY_PICTURES + "/KxLive%")
                context.contentResolver.query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    args,
                    "${MediaStore.Images.Media.DATE_MODIFIED} DESC",
                )?.use { c ->
                    val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                    val nameCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                    val dateCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED)
                    val sizeCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
                    while (c.moveToNext()) {
                        val name = c.getString(nameCol) ?: continue
                        val lower = name.lowercase(Locale.US)
                        if (!lower.endsWith(".jpg") && !lower.endsWith(".jpeg")) continue
                        val uri = ContentUris.withAppendedId(
                            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                            c.getLong(idCol),
                        )
                        if (seenNames.add(name)) {
                            out.add(
                                HistoryPhoto(
                                    key = "ms:$uri",
                                    name = name,
                                    uri = uri,
                                    dateMs = c.getLong(dateCol) * 1000L,
                                    sizeBytes = c.getLong(sizeCol),
                                )
                            )
                        }
                    }
                }
            }
        }

        // Android 9 以前の保存先と、MediaStore に登録できなかった場合の保存先
        runCatching {
            val base = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
                ?: File(context.filesDir, "Pictures")
            val dir = File(base, "KxLive")
            dir.listFiles()?.forEach { f ->
                val lower = f.name.lowercase(Locale.US)
                if (!f.isFile || (!lower.endsWith(".jpg") && !lower.endsWith(".jpeg"))) return@forEach
                if (seenNames.add(f.name)) {
                    out.add(
                        HistoryPhoto(
                            key = "file:${f.absolutePath}",
                            name = f.name,
                            uri = Uri.fromFile(f),
                            dateMs = f.lastModified(),
                            sizeBytes = f.length(),
                        )
                    )
                }
            }
        }
        out.sortByDescending { it.dateMs }
        return out
    }

    private fun decodeSampled(context: Context, photo: HistoryPhoto, maxPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        openStream(context, photo)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > maxPx || bounds.outHeight / sample > maxPx) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return openStream(context, photo)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }

    private fun openStream(context: Context, photo: HistoryPhoto): InputStream? =
        runCatching {
            if (photo.uri.scheme == "file") {
                File(photo.uri.path ?: throw IllegalStateException("パスがありません")).inputStream()
            } else {
                context.contentResolver.openInputStream(photo.uri)
            }
        }.getOrNull()

    /** 端末 (Pictures/KxLive) から写真を削除する。 */
    fun deletePhoto(context: Context, photo: HistoryPhoto): Boolean {
        val deleted = runCatching {
            if (photo.uri.scheme == "file") {
                val path = photo.uri.path ?: return@runCatching false
                File(path).delete()
            } else {
                context.contentResolver.delete(photo.uri, null, null) > 0
            }
        }.getOrDefault(false)
        if (deleted) thumbCache.remove(photo.key)
        return deleted
    }

    /** 共有シートで写真を送る。 */
    fun sharePhoto(context: Context, photo: HistoryPhoto): Boolean = runCatching {
        val uri = shareUri(context, photo)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(context.contentResolver, "photo", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "写真を共有").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }.isSuccess

    /** 共有シートで複数の写真をまとめて送る。 */
    fun sharePhotos(context: Context, photos: List<HistoryPhoto>): Boolean {
        if (photos.isEmpty()) return false
        if (photos.size == 1) return sharePhoto(context, photos[0])
        return runCatching {
            val first = shareUri(context, photos.first())
            val uris = ArrayList<Uri>(photos.size)
            uris.add(first)
            val clip = ClipData.newUri(context.contentResolver, "photos", first)
            for (i in 1 until photos.size) {
                val uri = shareUri(context, photos[i])
                uris.add(uri)
                clip.addItem(ClipData.Item(uri))
            }
            val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "image/jpeg"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                clipData = clip
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "写真を共有").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }.isSuccess
    }

    private fun shareUri(context: Context, photo: HistoryPhoto): Uri {
        if (photo.uri.scheme == "content") return photo.uri
        val path = photo.uri.path ?: return photo.uri
        return runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(path))
        }.getOrDefault(photo.uri)
    }
}

/** お気に入りにした写真を端末に保存する (写真のファイル名で記憶する)。 */
private object FavoriteStore {
    private const val PREFS_NAME = "kx_history_favorites"
    private const val KEY_NAMES = "names"

    fun load(context: Context): Set<String> =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(KEY_NAMES, emptySet())
            ?.toSet()
            ?: emptySet()

    fun save(context: Context, names: Set<String>) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_NAMES, names)
            .apply()
    }
}

/** 撮影履歴の並び順とサムネイルの列数を端末に保存する。 */
private object HistoryViewStore {
    private const val PREFS_NAME = "kx_history_view"
    private const val KEY_ASCENDING = "sort_ascending"
    private const val KEY_COLUMNS = "grid_columns"

    fun load(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ASCENDING, false)

    fun save(context: Context, ascending: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ASCENDING, ascending)
            .apply()
    }

    fun loadColumns(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_COLUMNS, 3)
            .coerceIn(2, 3)

    fun saveColumns(context: Context, columns: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_COLUMNS, columns.coerceIn(2, 3))
            .apply()
    }
}

@Composable
fun HistoryScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    var photos by remember { mutableStateOf<List<HistoryPhoto>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var viewerIndex by remember { mutableStateOf<Int?>(null) }
    var favorites by remember { mutableStateOf<Set<String>>(emptySet()) }
    var favoritesOnly by remember { mutableStateOf(false) }
    var sortAscending by remember { mutableStateOf(false) }
    var gridColumns by remember { mutableIntStateOf(3) }
    var reloadToken by remember { mutableIntStateOf(0) }

    fun updateFavorite(photo: HistoryPhoto, favorite: Boolean) {
        val next = if (favorite) favorites + photo.name else favorites - photo.name
        if (next != favorites) {
            favorites = next
            FavoriteStore.save(context, next)
        }
    }

    fun updateSort(ascending: Boolean) {
        if (sortAscending != ascending) {
            sortAscending = ascending
            HistoryViewStore.save(context, ascending)
        }
    }

    fun updateColumns(columns: Int) {
        val next = columns.coerceIn(2, 3)
        if (gridColumns != next) {
            gridColumns = next
            HistoryViewStore.saveColumns(context, next)
        }
    }

    LaunchedEffect(reloadToken) {
        photos = null
        error = null
        favorites = withContext(Dispatchers.IO) { FavoriteStore.load(context) }
        sortAscending = withContext(Dispatchers.IO) { HistoryViewStore.load(context) }
        gridColumns = withContext(Dispatchers.IO) { HistoryViewStore.loadColumns(context) }
        withContext(Dispatchers.IO) { runCatching { HistoryStore.loadPhotos(context) } }
            .onSuccess { photos = it }
            .onFailure {
                error = it.message ?: it.javaClass.simpleName
                photos = emptyList()
            }
    }

    BackHandler {
        if (viewerIndex != null) viewerIndex = null else onClose()
    }

    val index = viewerIndex
    val loaded = photos
    // 「お気に入り」に切り替えているときは、全画面表示もお気に入りだけを対象にする
    val viewerPhotos = when {
        loaded == null -> null
        favoritesOnly -> sortedHistory(loaded.filter { it.name in favorites }, sortAscending)
        else -> sortedHistory(loaded, sortAscending)
    }

    LaunchedEffect(index, viewerPhotos) {
        if (index != null && viewerPhotos != null && viewerPhotos.isEmpty()) {
            viewerIndex = null
        }
    }

    if (index != null && viewerPhotos != null && viewerPhotos.isNotEmpty()) {
        HistoryViewer(
            photos = viewerPhotos,
            initialIndex = index.coerceIn(0, viewerPhotos.lastIndex),
            favorites = favorites,
            onToggleFavorite = { photo -> updateFavorite(photo, photo.name !in favorites) },
            onBack = { viewerIndex = null },
            onPhotoDeleted = { deleted ->
                photos = photos?.filterNot { it.key == deleted.key }
                if (deleted.name in favorites) {
                    updateFavorite(deleted, false)
                }
            },
        )
    } else {
        HistoryGrid(
            photos = loaded,
            error = error,
            favorites = favorites,
            favoritesOnly = favoritesOnly,
            onChangeFavoritesOnly = { favoritesOnly = it },
            sortAscending = sortAscending,
            onChangeSortAscending = { updateSort(it) },
            columns = gridColumns,
            onChangeColumns = { updateColumns(it) },
            onOpen = { photo ->
                val target = viewerPhotos?.indexOfFirst { it.key == photo.key } ?: -1
                if (target >= 0) viewerIndex = target
            },
            onPhotosDeleted = { deleted ->
                val keys = deleted.map { it.key }.toSet()
                val names = deleted.map { it.name }.toSet()
                photos = photos?.filterNot { it.key in keys }
                if (favorites.any { it in names }) {
                    val next = favorites - names
                    favorites = next
                    FavoriteStore.save(context, next)
                }
            },
            onAddFavorites = { added ->
                val names = added.map { it.name }.toSet()
                val next = favorites + names
                if (next != favorites) {
                    favorites = next
                    FavoriteStore.save(context, next)
                }
            },
            onRemoveFavorites = { removed ->
                val names = removed.map { it.name }.toSet()
                val next = favorites - names
                if (next != favorites) {
                    favorites = next
                    FavoriteStore.save(context, next)
                }
            },
            onClose = onClose,
            onReload = { reloadToken++ },
        )
    }
}

/** モニター画面からスワイプで開く、過去の写真の全画面ビューア。 */
@Composable
fun HistoryViewerOverlay(initialIndex: Int, onClose: () -> Unit) {
    val context = LocalContext.current
    var photos by remember { mutableStateOf<List<HistoryPhoto>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var favorites by remember { mutableStateOf<Set<String>>(emptySet()) }

    fun updateFavorite(photo: HistoryPhoto, favorite: Boolean) {
        val next = if (favorite) favorites + photo.name else favorites - photo.name
        if (next != favorites) {
            favorites = next
            FavoriteStore.save(context, next)
        }
    }

    LaunchedEffect(Unit) {
        favorites = withContext(Dispatchers.IO) { FavoriteStore.load(context) }
        withContext(Dispatchers.IO) { runCatching { HistoryStore.loadPhotos(context) } }
            .onSuccess { photos = it }
            .onFailure {
                error = it.message ?: it.javaClass.simpleName
                photos = emptyList()
            }
    }

    BackHandler { onClose() }

    val loaded = photos
    if (loaded != null && loaded.isNotEmpty()) {
        HistoryViewer(
            photos = loaded,
            initialIndex = initialIndex.coerceIn(0, loaded.lastIndex),
            favorites = favorites,
            onToggleFavorite = { photo -> updateFavorite(photo, photo.name !in favorites) },
            onBack = onClose,
            onPhotoDeleted = { deleted ->
                photos = photos?.filterNot { it.key == deleted.key }
                if (deleted.name in favorites) {
                    updateFavorite(deleted, false)
                }
            },
        )
    } else {
        Box(Modifier.fillMaxSize().background(KxBlack)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KxIconButton(
                    icon = Icons.Outlined.ArrowBack,
                    contentDescription = "戻る",
                    onClick = onClose,
                    size = 42.dp,
                    iconSize = 21.dp,
                    background = Color.Transparent,
                )
            }
            when {
                loaded == null -> CircularProgressIndicator(
                    Modifier.align(Alignment.Center).size(28.dp),
                    color = KxAccent,
                    strokeWidth = 2.dp,
                )
                else -> Column(
                    Modifier.align(Alignment.Center).padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "まだ写真はありません",
                        color = KxText,
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (error != null) {
                            "写真を読み込めませんでした: $error"
                        } else {
                            "撮影した写真がここに並びます"
                        },
                        color = KxTextDim,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryGrid(
    photos: List<HistoryPhoto>?,
    error: String?,
    favorites: Set<String>,
    favoritesOnly: Boolean,
    onChangeFavoritesOnly: (Boolean) -> Unit,
    sortAscending: Boolean,
    onChangeSortAscending: (Boolean) -> Unit,
    columns: Int,
    onChangeColumns: (Int) -> Unit,
    onOpen: (HistoryPhoto) -> Unit,
    onPhotosDeleted: (List<HistoryPhoto>) -> Unit,
    onAddFavorites: (List<HistoryPhoto>) -> Unit,
    onRemoveFavorites: (List<HistoryPhoto>) -> Unit,
    onClose: () -> Unit,
    onReload: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var confirmDelete by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val visible = photos?.let { list ->
        val filtered = if (favoritesOnly) list.filter { it.name in favorites } else list
        sortedHistory(filtered, sortAscending)
    }
    val today = remember { LocalDate.now() }
    val groups = remember(visible, today) {
        visible?.let { groupHistoryByDay(it, today) }.orEmpty()
    }

    fun exitSelection() {
        selecting = false
        selected = emptySet()
        confirmDelete = false
    }

    LaunchedEffect(photos) {
        if (selected.isNotEmpty()) {
            val keys = photos?.map { it.key }?.toSet().orEmpty()
            val next = selected.intersect(keys)
            if (next != selected) selected = next
            if (selecting && next.isEmpty()) selecting = false
        }
    }

    BackHandler(enabled = selecting) { exitSelection() }

    Column(
        Modifier.fillMaxSize().background(KxBlack).systemBarsPadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selecting) {
                KxIconButton(
                    icon = Icons.Outlined.Close,
                    contentDescription = "選択をやめる",
                    onClick = { exitSelection() },
                    size = 40.dp,
                    iconSize = 20.dp,
                    background = Color.Transparent,
                )
            } else {
                KxIconButton(
                    icon = Icons.Outlined.ArrowBack,
                    contentDescription = "戻る",
                    onClick = onClose,
                    size = 40.dp,
                    iconSize = 20.dp,
                    background = Color.Transparent,
                )
            }
            Spacer(Modifier.width(2.dp))
            Text(
                if (selecting) "${selected.size} 枚選択" else "撮影履歴",
                color = KxText,
                fontSize = 20.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.2).sp,
                modifier = Modifier.weight(1f),
            )
            if (selecting) {
                KxIconButton(
                    icon = Icons.Outlined.Star,
                    contentDescription = "選択した写真をお気に入りに追加",
                    onClick = {
                        val chosen = visible.orEmpty().filter { it.key in selected && it.name !in favorites }
                        if (chosen.isNotEmpty()) onAddFavorites(chosen)
                        exitSelection()
                    },
                    enabled = selected.isNotEmpty(),
                    size = 38.dp,
                    iconSize = 18.dp,
                    tint = if (selected.isNotEmpty()) KxText else KxTextFaint,
                    background = Color(0x12FFFFFF),
                )
                Spacer(Modifier.width(4.dp))
                FavoriteRemoveIconButton(
                    enabled = selected.isNotEmpty(),
                    onClick = {
                        val chosen = visible.orEmpty().filter { it.key in selected && it.name in favorites }
                        if (chosen.isNotEmpty()) onRemoveFavorites(chosen)
                        exitSelection()
                    },
                )
                Spacer(Modifier.width(4.dp))
                KxIconButton(
                    icon = Icons.Outlined.Share,
                    contentDescription = "選択した写真を共有",
                    onClick = {
                        val chosen = visible.orEmpty().filter { it.key in selected }
                        if (chosen.isNotEmpty() && !HistoryStore.sharePhotos(context, chosen)) {
                            Toast.makeText(context, "共有できませんでした", Toast.LENGTH_SHORT).show()
                        }
                    },
                    enabled = selected.isNotEmpty(),
                    size = 38.dp,
                    iconSize = 18.dp,
                    tint = if (selected.isNotEmpty()) KxText else KxTextFaint,
                    background = Color(0x12FFFFFF),
                )
                Spacer(Modifier.width(4.dp))
                KxIconButton(
                    icon = Icons.Outlined.Delete,
                    contentDescription = "選択した写真を削除",
                    onClick = { if (selected.isNotEmpty()) confirmDelete = true },
                    enabled = selected.isNotEmpty(),
                    size = 38.dp,
                    iconSize = 18.dp,
                    tint = if (selected.isNotEmpty()) KxText else KxTextFaint,
                    background = Color(0x12FFFFFF),
                )
            } else {
                if (photos != null && photos.isNotEmpty()) {
                    Text(
                        "${visible?.size ?: 0} 枚",
                        color = KxTextDim,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.Medium,
                        style = KxNumberStyle,
                        modifier = Modifier.padding(end = 6.dp),
                    )
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF222730))
                            .clickable(role = Role.Button) {
                                onChangeColumns(if (columns == 3) 2 else 3)
                            }
                            .semantics {
                                contentDescription = if (columns == 2) {
                                    "2列で表示中。タップで3列"
                                } else {
                                    "3列で表示中。タップで2列"
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Outlined.GridOn,
                            contentDescription = null,
                            tint = KxTextDim,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            "${columns}列",
                            color = KxText,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                }
                KxIconButton(
                    icon = Icons.Outlined.Refresh,
                    contentDescription = "再読み込み",
                    onClick = onReload,
                    size = 38.dp,
                    iconSize = 18.dp,
                    tint = KxTextDim,
                    background = Color(0x12FFFFFF),
                )
            }
        }
        KxHairline()
        if (!selecting) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KxOptionChip(
                    label = "すべて",
                    selected = !favoritesOnly,
                    enabled = true,
                    onClick = { onChangeFavoritesOnly(false) },
                )
                KxOptionChip(
                    label = "お気に入り",
                    selected = favoritesOnly,
                    enabled = true,
                    onClick = { onChangeFavoritesOnly(true) },
                )
                Spacer(Modifier.weight(1f))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF222730))
                        .clickable(role = Role.Button) { onChangeSortAscending(!sortAscending) }
                        .semantics {
                            contentDescription = if (sortAscending) {
                                "古い順に並べ替え中。タップで新しい順"
                            } else {
                                "新しい順に並べ替え中。タップで古い順"
                            }
                        }
                        .padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Outlined.SwapVert,
                        contentDescription = null,
                        tint = KxTextDim,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        if (sortAscending) "古い順" else "新しい順",
                        color = KxText,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
            KxHairline()
        } else {
            val visiblePhotos = visible.orEmpty()
            val allSelected = visiblePhotos.isNotEmpty() && visiblePhotos.all { it.key in selected }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KxTextButton(
                    text = if (allSelected) "すべて解除" else "すべて選択",
                    onClick = {
                        if (allSelected) {
                            exitSelection()
                        } else {
                            selected = visiblePhotos.map { it.key }.toSet()
                        }
                    },
                    enabled = visiblePhotos.isNotEmpty(),
                    color = KxAccent,
                )
            }
            KxHairline()
        }
        when {
            photos == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(26.dp), color = KxAccent, strokeWidth = 2.dp)
            }
            photos.isEmpty() -> EmptyHistory(error, favoritesOnly = false)
            visible.isNullOrEmpty() -> EmptyHistory(error = null, favoritesOnly = true)
            else -> HistoryDayList(
                groups = groups,
                columns = columns,
                favorites = favorites,
                selected = selected,
                onPhotoClick = { photo ->
                    if (selecting) {
                        val next = if (photo.key in selected) selected - photo.key else selected + photo.key
                        selected = next
                        if (next.isEmpty()) selecting = false
                    } else {
                        onOpen(photo)
                    }
                },
                onPhotoLongClick = { photo ->
                    val next = if (photo.key in selected) selected - photo.key else selected + photo.key
                    if (!selecting) {
                        selecting = true
                        selected = setOf(photo.key)
                    } else {
                        selected = next
                        if (next.isEmpty()) selecting = false
                    }
                },
            )
        }
    }

    if (confirmDelete) {
        val count = selected.size
        Dialog(onDismissRequest = { if (!deleting) confirmDelete = false }) {
            KxDialogSurface {
                Column(Modifier.padding(20.dp)) {
                    Text(
                        "選んだ写真を削除しますか？",
                        color = KxText,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 18.sp,
                        lineHeight = 24.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "端末の Pictures/KxLive から ${count} 枚削除します。元に戻せません。",
                        color = KxTextDim,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                    Spacer(Modifier.height(20.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.weight(1f))
                        KxTextButton(
                            text = "キャンセル",
                            onClick = { confirmDelete = false },
                            enabled = !deleting,
                        )
                        Spacer(Modifier.width(4.dp))
                        KxPrimaryButton(
                            text = if (deleting) "削除中…" else "削除する",
                            onClick = {
                                if (!deleting) {
                                    val targets = visible.orEmpty().filter { it.key in selected }
                                    if (targets.isNotEmpty()) {
                                        deleting = true
                                        scope.launch {
                                            val deleted = withContext(Dispatchers.IO) {
                                                targets.filter { photo ->
                                                    runCatching { HistoryStore.deletePhoto(context, photo) }
                                                        .getOrDefault(false)
                                                }
                                            }
                                            deleting = false
                                            confirmDelete = false
                                            val failed = targets.size - deleted.size
                                            if (failed > 0) {
                                                Toast.makeText(
                                                    context,
                                                    "${failed} 枚を削除できませんでした",
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                            }
                                            onPhotosDeleted(deleted)
                                            selecting = false
                                            selected = emptySet()
                                        }
                                    }
                                }
                            },
                            enabled = !deleting && count > 0,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HistoryDayList(
    groups: List<HistoryDayGroup>,
    columns: Int,
    favorites: Set<String>,
    selected: Set<String>,
    onPhotoClick: (HistoryPhoto) -> Unit,
    onPhotoLongClick: (HistoryPhoto) -> Unit,
) {
    val spacing = 6.dp
    LazyColumn(
        contentPadding = PaddingValues(top = 4.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        groups.forEach { group ->
            stickyHeader(key = "header:${group.date}") {
                DayHeader(label = group.label, count = group.photos.size)
            }
            val rows = group.photos.chunked(columns)
            itemsIndexed(
                rows,
                key = { rowIndex, _ -> "row:${group.date}:$rowIndex" },
            ) { _, row ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(spacing),
                ) {
                    row.forEach { photo ->
                        HistoryThumb(
                            photo = photo,
                            favorite = photo.name in favorites,
                            selected = photo.key in selected,
                            onClick = { onPhotoClick(photo) },
                            onLongClick = { onPhotoLongClick(photo) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(columns - row.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun FavoriteRemoveIconButton(
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val tint = if (enabled) KxText else KxTextFaint
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(Color(0x12FFFFFF))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "選択した写真をお気に入りから外す" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Outlined.Star,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(6.dp)
                .size(12.dp)
                .clip(CircleShape)
                .background(Color(0xE60A0C10)),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .width(6.dp)
                    .height(1.5.dp)
                    .background(tint),
            )
        }
    }
}

@Composable
private fun DayHeader(label: String, count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(KxBlack)
            .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            color = KxText,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        Text(
            "${count} 枚",
            color = KxTextDim,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.Medium,
            style = KxNumberStyle,
        )
    }
}

private data class HistoryDayGroup(
    val date: LocalDate,
    val label: String,
    val photos: List<HistoryPhoto>,
)

/** 選んだ並び順 (新しい順 / 古い順) に写真を並べ替える。 */
private fun sortedHistory(photos: List<HistoryPhoto>, ascending: Boolean): List<HistoryPhoto> =
    if (ascending) photos.sortedBy { it.dateMs } else photos.sortedByDescending { it.dateMs }

/** 写真を撮影日ごとのまとまりに分ける (並び順は元の新しい順のまま)。 */
private fun groupHistoryByDay(photos: List<HistoryPhoto>, today: LocalDate): List<HistoryDayGroup> {
    val zone = ZoneId.systemDefault()
    val groups = LinkedHashMap<LocalDate, MutableList<HistoryPhoto>>()
    for (photo in photos) {
        val day = Instant.ofEpochMilli(photo.dateMs).atZone(zone).toLocalDate()
        groups.getOrPut(day) { mutableListOf() }.add(photo)
    }
    return groups.map { (day, list) ->
        HistoryDayGroup(day, historyDayLabel(day, today), list)
    }
}

private fun historyDayLabel(day: LocalDate, today: LocalDate): String = when {
    day == today -> "今日"
    day == today.minusDays(1) -> "昨日"
    day.year == today.year -> "${day.monthValue}月${day.dayOfMonth}日"
    else -> "${day.year}年${day.monthValue}月${day.dayOfMonth}日"
}

/** 拡大した写真を画面外にはみ出さない範囲で移動させる。 */
private fun clampHistoryOffset(offset: Offset, bitmap: IntSize, box: IntSize, zoom: Float): Offset {
    if (bitmap.width <= 0 || bitmap.height <= 0 || box.width <= 0 || box.height <= 0 || zoom <= 1f) {
        return Offset.Zero
    }
    val fit = minOf(
        box.width.toFloat() / bitmap.width,
        box.height.toFloat() / bitmap.height,
    )
    val dispW = bitmap.width * fit * zoom
    val dispH = bitmap.height * fit * zoom
    val maxX = ((dispW - box.width) / 2f).coerceAtLeast(0f)
    val maxY = ((dispH - box.height) / 2f).coerceAtLeast(0f)
    return Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
}

@Composable
private fun EmptyHistory(error: String?, favoritesOnly: Boolean = false) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).background(KxAccentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (favoritesOnly) Icons.Outlined.Star else Icons.Outlined.PhotoLibrary,
                contentDescription = null,
                tint = KxAccentBright,
                modifier = Modifier.size(28.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            if (favoritesOnly) "お気に入りはまだありません" else "まだ写真はありません",
            color = KxText,
            fontSize = 16.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            when {
                favoritesOnly -> "写真の全画面表示で星をタップすると、ここに表示されます"
                error != null -> "写真を読み込めませんでした: $error"
                else -> "撮影した写真がここに並びます\n保存先: Pictures/KxLive"
            },
            color = KxTextDim,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun HistoryPhotoDetailsDialog(context: Context, photo: HistoryPhoto, onDismiss: () -> Unit) {
    var details by remember(photo.key) { mutableStateOf<List<PhotoDetail>?>(null) }
    LaunchedEffect(photo.key) {
        details = withContext(Dispatchers.IO) {
            runCatching { PhotoInfo.extractFromUri(context, photo.uri, photo.name, photo.sizeBytes) }
                .getOrDefault(emptyList())
        }
    }
    Dialog(onDismissRequest = onDismiss) {
        KxDialogSurface {
            Column(Modifier.padding(20.dp)) {
                KxDialogHeader("写真の詳細", onDismiss = onDismiss)
                Spacer(Modifier.height(4.dp))
                Text(
                    photo.name,
                    color = KxTextDim,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(12.dp))
                KxHairline()
                val rows = details
                if (rows == null) {
                    Box(
                        Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(Modifier.size(22.dp), color = KxAccent, strokeWidth = 2.dp)
                    }
                } else {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        rows.forEachIndexed { index, detail ->
                            if (index > 0) KxHairline()
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 11.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Text(
                                    detail.label,
                                    color = KxTextDim,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    modifier = Modifier.weight(0.38f),
                                )
                                Text(
                                    detail.value,
                                    color = KxText,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(0.62f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Android の印刷画面を開いて写真を印刷する。開けなかったら false。 */
internal fun printPhoto(context: Context, name: String, bitmap: Bitmap): Boolean = runCatching {
    val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
        ?: throw IllegalStateException("印刷サービスがありません")
    val landscape = bitmap.width > bitmap.height
    val mediaSize = if (landscape) {
        PrintAttributes.MediaSize.ISO_A4.asLandscape()
    } else {
        PrintAttributes.MediaSize.ISO_A4.asPortrait()
    }
    val pageWidth = if (landscape) 842 else 595
    val pageHeight = if (landscape) 595 else 842
    val attributes = PrintAttributes.Builder()
        .setMediaSize(mediaSize)
        .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
        .build()
    printManager.print(
        "Cam Tether - $name",
        PhotoPrintAdapter(name, bitmap, pageWidth, pageHeight),
        attributes,
    )
    true
}.getOrDefault(false)

/** 1 ページの PDF に写真を収めて印刷するアダプター。 */
private class PhotoPrintAdapter(
    private val fileName: String,
    private val bitmap: Bitmap,
    private val pageWidth: Int,
    private val pageHeight: Int,
) : PrintDocumentAdapter() {
    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes?,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback?,
        extras: Bundle?,
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback?.onLayoutCancelled()
            return
        }
        val info = PrintDocumentInfo.Builder(fileName)
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_PHOTO)
            .setPageCount(1)
            .build()
        callback?.onLayoutFinished(info, true)
    }

    override fun onWrite(
        pages: Array<out PageRange>?,
        destination: ParcelFileDescriptor?,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback?,
    ) {
        if (destination == null) {
            callback?.onWriteFailed(null)
            return
        }
        Thread {
            try {
                val pdf = PdfDocument()
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create())
                page.canvas.drawColor(android.graphics.Color.WHITE)
                val scale = minOf(
                    pageWidth.toFloat() / bitmap.width,
                    pageHeight.toFloat() / bitmap.height,
                )
                val drawW = bitmap.width * scale
                val drawH = bitmap.height * scale
                val left = (pageWidth - drawW) / 2f
                val top = (pageHeight - drawH) / 2f
                page.canvas.drawBitmap(
                    bitmap,
                    Rect(0, 0, bitmap.width, bitmap.height),
                    RectF(left, top, left + drawW, top + drawH),
                    Paint(Paint.FILTER_BITMAP_FLAG),
                )
                pdf.finishPage(page)
                FileOutputStream(destination.fileDescriptor).use { out -> pdf.writeTo(out) }
                pdf.close()
                runCatching { destination.close() }
                callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: Throwable) {
                runCatching { destination.close() }
                callback?.onWriteFailed(e.message)
            }
        }.start()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HistoryThumb(
    photo: HistoryPhoto,
    favorite: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val timeText = remember(photo.dateMs) {
        DateTimeFormatter.ofPattern("HH:mm", Locale.US).format(
            Instant.ofEpochMilli(photo.dateMs).atZone(ZoneId.systemDefault())
        )
    }
    val bitmap by produceState<Bitmap?>(
        initialValue = HistoryStore.cachedThumb(photo.key),
        key1 = photo.key,
    ) {
        if (value == null) {
            value = withContext(Dispatchers.IO) { HistoryStore.loadThumbnail(context, photo) }
        }
    }
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(KxSurface)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) KxAccent else Color(0x14FFFFFF),
                shape = shape,
            )
            .combinedClickable(
                role = Role.Button,
                onClickLabel = if (selected) "選択を解除" else "選択",
                onLongClickLabel = "選択",
                onLongClick = onLongClick,
                onClick = onClick,
            )
            .semantics {
                contentDescription = photo.name +
                    (if (favorite) " お気に入り" else "") +
                    (if (selected) " 選択中" else "")
            },
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                Icons.Outlined.PhotoLibrary,
                contentDescription = null,
                tint = KxTextFaint,
                modifier = Modifier.size(22.dp),
            )
        }
        if (favorite) {
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color(0x99000000)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Star,
                    contentDescription = null,
                    tint = KxAccent,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(6.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xB30A0C10))
                .padding(horizontal = 5.dp, vertical = 2.dp),
        ) {
            Text(
                timeText,
                color = Color(0xF2F4F6F9),
                fontSize = 10.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.Medium,
                style = KxNumberStyle,
                maxLines = 1,
            )
        }
        if (selected) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(KxAccent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = null,
                    tint = KxAccentInk,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun HistoryViewer(
    photos: List<HistoryPhoto>,
    initialIndex: Int,
    favorites: Set<String>,
    onToggleFavorite: (HistoryPhoto) -> Unit,
    onBack: () -> Unit,
    onPhotoDeleted: (HistoryPhoto) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = initialIndex) { photos.size }
    val slideshowSettings = remember { SettingsStore.load(context) }
    val slideshowSeconds = slideshowSettings.slideshowSeconds
    val slideshowRepeat = slideshowSettings.slideshowRepeat
    val slideshowShuffle = slideshowSettings.slideshowShuffle
    var playing by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var infoPhoto by remember { mutableStateOf<HistoryPhoto?>(null) }
    var zoom by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var pageBitmapSize by remember { mutableStateOf(IntSize.Zero) }
    val zoomed = zoom > 1.01f

    // ページが変わったら等倍に戻す
    LaunchedEffect(pagerState.currentPage) {
        zoom = 1f
        offset = Offset.Zero
    }

    // スライドショー: 表示設定で選んだ間隔ごとに次の写真へ（シャッフル / 繰り返しに対応）
    LaunchedEffect(playing, pagerState.currentPage, slideshowSeconds, slideshowRepeat, slideshowShuffle) {
        if (!playing) return@LaunchedEffect
        delay(slideshowSeconds * 1000L)
        val last = photos.lastIndex
        if (last <= 0) return@LaunchedEffect
        if (slideshowShuffle) {
            val current = pagerState.currentPage.coerceIn(0, last)
            val next = if (last == 1) {
                1 - current
            } else {
                var pick = current
                while (pick == current) pick = (0..last).random()
                pick
            }
            pagerState.scrollToPage(next)
        } else if (pagerState.currentPage < last) {
            pagerState.animateScrollToPage(pagerState.currentPage + 1)
        } else if (slideshowRepeat) {
            pagerState.scrollToPage(0)
        } else {
            playing = false
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { boxSize = it }
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !zoomed,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val photo = photos[page]
            val bitmap by produceState<Bitmap?>(initialValue = null, key1 = photo.key) {
                value = withContext(Dispatchers.IO) { HistoryStore.loadFull(context, photo) }
            }
            if (page == pagerState.currentPage) {
                LaunchedEffect(bitmap) {
                    pageBitmapSize = bitmap?.let { IntSize(it.width, it.height) } ?: IntSize.Zero
                }
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (zoom > 1f) {
                                    zoom = 1f
                                    offset = Offset.Zero
                                } else {
                                    zoom = 2.5f
                                    offset = Offset.Zero
                                }
                            },
                        )
                    }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            var zoomAccum = 1f
                            var panAccum = Offset.Zero
                            var pastTouchSlop = false
                            val touchSlop = viewConfiguration.touchSlop
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent()
                                val canceled = event.changes.any { it.isConsumed }
                                if (!canceled) {
                                    val zoomChange = event.calculateZoom()
                                    val panChange = event.calculatePan()
                                    if (!pastTouchSlop) {
                                        zoomAccum *= zoomChange
                                        panAccum += panChange
                                        val centroidSize = event.calculateCentroidSize(useCurrent = false)
                                        val zoomMotion = abs(1f - zoomAccum) * centroidSize
                                        val panMotion = panAccum.getDistance()
                                        // 等倍のときは指1本のドラッグを Pager の左右スワイプに任せ、ピンチだけを拾う
                                        if (zoomMotion > touchSlop || (zoom > 1.01f && panMotion > touchSlop)) {
                                            pastTouchSlop = true
                                        }
                                    }
                                    if (pastTouchSlop) {
                                        val newZoom = (zoom * zoomChange).coerceIn(1f, 6f)
                                        zoom = newZoom
                                        offset = if (newZoom <= 1f) {
                                            Offset.Zero
                                        } else {
                                            clampHistoryOffset(
                                                offset + panChange,
                                                pageBitmapSize,
                                                boxSize,
                                                newZoom,
                                            )
                                        }
                                        event.changes.forEach { change ->
                                            if (change.position != change.previousPosition) change.consume()
                                        }
                                    }
                                }
                            } while (!canceled && event.changes.any { it.pressed })
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                val bmp = bitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = photo.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = zoom
                                scaleY = zoom
                                translationX = offset.x
                                translationY = offset.y
                            },
                    )
                } else {
                    CircularProgressIndicator(Modifier.size(28.dp), color = KxAccent, strokeWidth = 2.dp)
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(listOf(Color(0xCC000000), Color(0x00000000)))
                )
                .statusBarsPadding()
                .displayCutoutPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KxIconButton(
                icon = Icons.Outlined.ArrowBack,
                contentDescription = "履歴に戻る",
                onClick = onBack,
                size = 42.dp,
                iconSize = 21.dp,
                tint = KxText,
                background = Color.Transparent,
            )
            Spacer(Modifier.weight(1f))
            Text(
                "${pagerState.currentPage + 1} / ${photos.size}",
                color = KxText,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                style = KxNumberStyle,
            )
            Spacer(Modifier.width(6.dp))
            val currentPhoto = photos.getOrNull(pagerState.currentPage)
            val isFavorite = currentPhoto != null && currentPhoto.name in favorites
            KxIconButton(
                icon = Icons.Outlined.Info,
                contentDescription = "写真の詳細",
                onClick = {
                    currentPhoto?.let {
                        playing = false
                        infoPhoto = it
                    }
                },
                size = 38.dp,
                iconSize = 18.dp,
                tint = KxText,
                background = Color(0x4D000000),
                borderColor = KxStroke,
            )
            Spacer(Modifier.width(4.dp))
            KxIconButton(
                icon = if (isFavorite) Icons.Filled.Star else Icons.Outlined.Star,
                contentDescription = if (isFavorite) "お気に入りから外す" else "お気に入りに追加",
                onClick = { currentPhoto?.let(onToggleFavorite) },
                size = 38.dp,
                iconSize = 18.dp,
                tint = if (isFavorite) KxAccent else KxText,
                background = Color(0x4D000000),
                borderColor = KxStroke,
            )
            Spacer(Modifier.width(4.dp))
            KxIconButton(
                icon = Icons.Outlined.Share,
                contentDescription = "共有",
                onClick = {
                    val photo = photos.getOrNull(pagerState.currentPage)
                    if (photo != null && !HistoryStore.sharePhoto(context, photo)) {
                        Toast.makeText(context, "共有できませんでした", Toast.LENGTH_SHORT).show()
                    }
                },
                size = 38.dp,
                iconSize = 18.dp,
                tint = KxText,
                background = Color(0x4D000000),
                borderColor = KxStroke,
            )
            Spacer(Modifier.width(4.dp))
            KxIconButton(
                icon = Icons.Outlined.Print,
                contentDescription = "印刷",
                onClick = {
                    currentPhoto?.let { photo ->
                        playing = false
                        scope.launch {
                            val bitmap = withContext(Dispatchers.IO) { HistoryStore.loadFull(context, photo) }
                            if (bitmap == null) {
                                Toast.makeText(context, "印刷できませんでした", Toast.LENGTH_SHORT).show()
                            } else if (!printPhoto(context, photo.name, bitmap)) {
                                Toast.makeText(context, "印刷画面を開けませんでした", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                },
                size = 38.dp,
                iconSize = 18.dp,
                tint = KxText,
                background = Color(0x4D000000),
                borderColor = KxStroke,
            )
            Spacer(Modifier.width(4.dp))
            KxIconButton(
                icon = Icons.Outlined.Delete,
                contentDescription = "削除",
                onClick = {
                    playing = false
                    confirmDelete = true
                },
                size = 38.dp,
                iconSize = 18.dp,
                tint = KxText,
                background = Color(0x4D000000),
                borderColor = KxStroke,
            )
            Spacer(Modifier.width(4.dp))
            KxIconButton(
                icon = if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                contentDescription = if (playing) "スライドショーを停止" else "スライドショーを開始",
                onClick = {
                    if (playing) {
                        playing = false
                    } else {
                        if (pagerState.currentPage >= photos.lastIndex) {
                            scope.launch { pagerState.scrollToPage(0) }
                        }
                        playing = true
                    }
                },
                size = 38.dp,
                iconSize = 18.dp,
                tint = if (playing) KxAccentInk else KxText,
                background = if (playing) KxAccent else Color(0x4D000000),
                borderColor = if (playing) null else KxStroke,
            )
        }
    }

    val detailTarget = infoPhoto
    if (detailTarget != null) {
        HistoryPhotoDetailsDialog(context = context, photo = detailTarget, onDismiss = { infoPhoto = null })
    }

    if (confirmDelete) {
        Dialog(onDismissRequest = { if (!deleting) confirmDelete = false }) {
            KxDialogSurface {
                Column(Modifier.padding(20.dp)) {
                    Text(
                        "この写真を削除しますか？",
                        color = KxText,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 18.sp,
                        lineHeight = 24.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "端末の Pictures/KxLive から削除します。元に戻せません。",
                        color = KxTextDim,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                    Spacer(Modifier.height(20.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.weight(1f))
                        KxTextButton(
                            text = "キャンセル",
                            onClick = { confirmDelete = false },
                            enabled = !deleting,
                        )
                        Spacer(Modifier.width(4.dp))
                        KxPrimaryButton(
                            text = if (deleting) "削除中…" else "削除する",
                            onClick = {
                                val photo = photos.getOrNull(pagerState.currentPage)
                                if (photo != null && !deleting) {
                                    deleting = true
                                    scope.launch {
                                        val ok = withContext(Dispatchers.IO) {
                                            HistoryStore.deletePhoto(context, photo)
                                        }
                                        deleting = false
                                        confirmDelete = false
                                        if (!ok) {
                                            Toast.makeText(context, "削除できませんでした", Toast.LENGTH_SHORT).show()
                                        } else {
                                            playing = false
                                            if (photos.size <= 1) {
                                                onPhotoDeleted(photo)
                                                onBack()
                                            } else {
                                                if (pagerState.currentPage >= photos.lastIndex) {
                                                    runCatching { pagerState.scrollToPage(photos.lastIndex - 1) }
                                                }
                                                onPhotoDeleted(photo)
                                            }
                                        }
                                    }
                                }
                            },
                            enabled = !deleting,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
}
