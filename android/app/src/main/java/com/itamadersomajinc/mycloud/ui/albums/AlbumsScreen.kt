package com.itamadersomajinc.mycloud.ui.albums

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.itamadersomajinc.mycloud.core.model.AlbumSummary
import com.itamadersomajinc.mycloud.core.model.MediaItem
import com.itamadersomajinc.mycloud.core.model.PersonSummary
import com.itamadersomajinc.mycloud.ui.LibraryViewModel
import com.itamadersomajinc.mycloud.ui.components.EmptyState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumsScreen(
    library: LibraryViewModel,
    onOpenViewer: (Long) -> Unit,
    onOpenPerson: (Long) -> Unit
) {
    val albums by library.albums.collectAsStateWithLifecycle()
    val people by library.people.collectAsStateWithLifecycle()
    val duplicates by library.duplicates.collectAsStateWithLifecycle()
    val media by library.media.collectAsStateWithLifecycle()
    var tab by remember { mutableIntStateOf(0) }
    var openAlbum by remember { mutableStateOf<AlbumSummary?>(null) }

    val albumItems = remember(openAlbum, media) {
        openAlbum?.let { album -> media.filter { it.bucketId == album.bucketId } }.orEmpty()
    }

    if (openAlbum != null) {
        AlbumDetail(
            album = openAlbum!!,
            items = albumItems,
            onBack = { openAlbum = null },
            onOpenViewer = onOpenViewer
        )
        return
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Albums", fontWeight = FontWeight.SemiBold) },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
        )
        PrimaryTabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Folders") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("People") })
            Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Duplicates") })
        }

        when (tab) {
            0 -> if (albums.isEmpty()) {
                EmptyState(
                    icon = Icons.Outlined.Folder,
                    title = "No albums",
                    message = "Albums mirror the folders in your device gallery."
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(albums, key = { it.bucketId }) { album ->
                        AlbumCard(album) { openAlbum = album }
                    }
                }
            }

            1 -> if (people.isEmpty()) {
                EmptyState(
                    icon = Icons.Outlined.Person,
                    title = "No people yet",
                    message = "Run “Index now” on the Home tab. Faces are grouped on this device — no face data is uploaded."
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(people, key = { it.id }) { person ->
                        val cover = media.firstOrNull { it.id == person.coverMediaId }?.uri
                        PersonCard(person, cover) { onOpenPerson(person.id) }
                    }
                }
            }

            2 -> if (duplicates.isEmpty()) {
                EmptyState(
                    icon = Icons.Outlined.ContentCopy,
                    title = "No duplicates found",
                    message = "Duplicate detection compares 64-bit perceptual hashes of your photos after indexing."
                )
            } else {
                LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(duplicates) { group ->
                        DuplicateGroup(group) { onOpenViewer(group.first().id) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AlbumCard(album: AlbumSummary, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick)) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.25f)
        ) {
            AsyncImage(
                model = album.coverUri,
                contentDescription = album.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(album.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
        Text(
            "${album.itemCount} item(s)",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun PersonCard(person: PersonSummary, cover: android.net.Uri?, onClick: () -> Unit) {
    Column(
        modifier = Modifier.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.size(132.dp)
        ) {
            if (cover != null) {
                AsyncImage(
                    model = cover,
                    contentDescription = person.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Person, null, Modifier.size(52.dp))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(person.name, style = MaterialTheme.typography.titleSmall)
        Text(
            "${person.faceCount} photo(s)",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun DuplicateGroup(group: List<MediaItem>, onOpen: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                "${group.size} similar photos",
                style = MaterialTheme.typography.titleSmall
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                group.take(4).forEach { item ->
                    AsyncImage(
                        model = item.uri,
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(72.dp)
                            .background(Color.Black.copy(alpha = 0.05f), RoundedCornerShape(8.dp))
                            .clickable(onClick = onOpen)
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "Newest: ${group.maxByOrNull { it.sortDateMs }?.name ?: "—"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlbumDetail(
    album: AlbumSummary,
    items: List<MediaItem>,
    onBack: () -> Unit,
    onOpenViewer: (Long) -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Text(album.name, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${items.size} item(s)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.Outlined.ArrowBack, contentDescription = "Back")
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
        )
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            contentPadding = PaddingValues(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            items(items, key = { it.id }) { item ->
                AsyncImage(
                    model = item.uri,
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .aspectRatio(1f)
                        .clickable { onOpenViewer(item.id) }
                )
            }
        }
    }
}
