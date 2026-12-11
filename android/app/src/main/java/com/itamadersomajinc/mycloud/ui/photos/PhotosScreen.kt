package com.itamadersomajinc.mycloud.ui.photos

import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.itamadersomajinc.mycloud.core.model.MediaItem
import com.itamadersomajinc.mycloud.core.util.Format
import com.itamadersomajinc.mycloud.ui.LibraryViewModel
import com.itamadersomajinc.mycloud.ui.VaultViewModel
import com.itamadersomajinc.mycloud.ui.components.EmptyState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotosScreen(
    library: LibraryViewModel,
    vault: VaultViewModel,
    onOpenViewer: (Long) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenPerson: (Long) -> Unit
) {
    val context = LocalContext.current
    val media by library.media.collectAsStateWithLifecycle()
    val loading by library.loading.collectAsStateWithLifecycle()
    val favorites by library.favorites.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<Set<Long>>(emptySet()) }

    val selectedItems = media.filter { it.id in selected }
    val selectionMode = selected.isNotEmpty()

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                if (selectionMode) {
                    Text("${selected.size} selected")
                } else {
                    Column {
                        Text("Photos", fontWeight = FontWeight.SemiBold)
                        Text(
                            "${media.count { !it.isVideo }} photos · ${media.count { it.isVideo }} videos",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            navigationIcon = {
                if (selectionMode) {
                    IconButton(onClick = { selected = emptySet() }) {
                        Icon(Icons.Outlined.Close, contentDescription = "Cancel selection")
                    }
                }
            },
            actions = {
                if (selectionMode) {
                    IconButton(onClick = {
                        selectedItems.forEach { library.toggleFavorite(it) }
                        selected = emptySet()
                    }) {
                        Icon(Icons.Outlined.FavoriteBorder, contentDescription = "Favorite")
                    }
                    IconButton(onClick = {
                        selectedItems.forEach { vault.upload(context, it.uri, it.name) }
                        selected = emptySet()
                    }) {
                        Icon(Icons.Outlined.CloudUpload, contentDescription = "Upload to vault")
                    }
                    IconButton(onClick = {
                        val uris = selectedItems.map { it.uri }
                        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                            type = "*/*"
                            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(intent, "Share"))
                    }) {
                        Icon(Icons.Outlined.Share, contentDescription = "Share")
                    }
                } else {
                    IconButton(onClick = onOpenSearch) {
                        Icon(Icons.Outlined.Search, contentDescription = "Search")
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background
            )
        )

        when {
            loading && media.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            media.isEmpty() -> EmptyState(
                icon = Icons.Outlined.PhotoLibrary,
                title = "No photos found",
                message = "Grant photo access, or take a picture with the camera — MyCloud reads the device gallery directly."
            )
            else -> {
                val buckets = library.timelineBuckets(media)
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(112.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    buckets.forEach { (label, items) ->
                        item(key = "h_$label", span = { GridItemSpan(maxLineSpan) }) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(label, style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.size(8.dp))
                                Text(
                                    "${items.size}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        items(items, key = { it.id }) { item ->
                            PhotoCell(
                                item = item,
                                selected = item.id in selected,
                                favorite = item.id in favorites,
                                onClick = {
                                    if (selectionMode) {
                                        selected = if (item.id in selected) selected - item.id
                                        else selected + item.id
                                    } else onOpenViewer(item.id)
                                },
                                onLongClick = { selected = selected + item.id }
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhotoCell(
    item: MediaItem,
    selected: Boolean,
    favorite: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(2.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(item.uri)
                .crossfade(true)
                .build(),
            contentDescription = item.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        if (item.isVideo) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Videocam, null, tint = Color.White, modifier = Modifier.size(12.dp))
                Spacer(Modifier.size(3.dp))
                Text(Format.duration(item.durationMs), color = Color.White, style = MaterialTheme.typography.labelSmall)
            }
        }
        if (favorite) {
            Icon(
                Icons.Outlined.Favorite,
                contentDescription = "Favorite",
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(16.dp)
            )
        }
        if (selected) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
            )
            Icon(
                Icons.Filled.CheckCircle,
                contentDescription = "Selected",
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .size(20.dp)
            )
        }
    }
}
