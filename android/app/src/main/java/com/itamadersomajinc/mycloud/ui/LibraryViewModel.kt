package com.itamadersomajinc.mycloud.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.itamadersomajinc.mycloud.core.AppContainer
import com.itamadersomajinc.mycloud.core.ai.AiIndexer
import com.itamadersomajinc.mycloud.core.ai.DHash
import com.itamadersomajinc.mycloud.core.data.db.FavoriteEntity
import com.itamadersomajinc.mycloud.core.data.db.MediaIndexEntity
import com.itamadersomajinc.mycloud.core.model.AlbumSummary
import com.itamadersomajinc.mycloud.core.model.MediaItem
import com.itamadersomajinc.mycloud.core.model.PersonSummary
import com.itamadersomajinc.mycloud.core.util.TvLog
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Photos / albums / people / search over the real device library + AI index. */
class LibraryViewModel(private val container: AppContainer) : ViewModel() {

    private val _media = MutableStateFlow<List<MediaItem>>(emptyList())
    val media: StateFlow<List<MediaItem>> = _media.asStateFlow()

    private val _albums = MutableStateFlow<List<AlbumSummary>>(emptyList())
    val albums: StateFlow<List<AlbumSummary>> = _albums.asStateFlow()

    private val _people = MutableStateFlow<List<PersonSummary>>(emptyList())
    val people: StateFlow<List<PersonSummary>> = _people.asStateFlow()

    private val _favorites = MutableStateFlow<Set<Long>>(emptySet())
    val favorites: StateFlow<Set<Long>> = _favorites.asStateFlow()

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _indexing = MutableStateFlow(false)
    val indexing: StateFlow<Boolean> = _indexing.asStateFlow()

    private val _indexedCount = MutableStateFlow(0)
    val indexedCount: StateFlow<Int> = _indexedCount.asStateFlow()

    private val _ocrCount = MutableStateFlow(0)
    val ocrCount: StateFlow<Int> = _ocrCount.asStateFlow()

    private val _faceCount = MutableStateFlow(0)
    val faceCount: StateFlow<Int> = _faceCount.asStateFlow()

    private val _duplicates = MutableStateFlow<List<List<MediaItem>>>(emptyList())
    val duplicates: StateFlow<List<List<MediaItem>>> = _duplicates.asStateFlow()

    private val _searchResults = MutableStateFlow<List<MediaItem>>(emptyList())
    val searchResults: StateFlow<List<MediaItem>> = _searchResults.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private var indexJob: Job? = null

    init {
        refresh()
        viewModelScope.launch(Dispatchers.IO) {
            container.database.mediaIndexDao().observeIndexedCount().collect { _indexedCount.value = it }
        }
        viewModelScope.launch(Dispatchers.IO) {
            container.database.mediaIndexDao().observeOcrCount().collect { _ocrCount.value = it }
        }
        viewModelScope.launch(Dispatchers.IO) {
            container.database.peopleDao().observeFaceCount().collect { _faceCount.value = it }
        }
        viewModelScope.launch(Dispatchers.IO) {
            container.database.favoriteDao().observeFavoriteIds().collect { _favorites.value = it.toSet() }
        }
    }

    fun refresh() {
        viewModelScope.launch(Dispatchers.IO) {
            _loading.value = true
            runCatching {
                val items = container.mediaStore.allMedia(includeVideos = true)
                _media.value = items
                _albums.value = container.mediaStore.albums()
                reloadPeople(items)
                _loading.value = false
            }.onFailure {
                TvLog.w("LibraryViewModel", "media refresh failed", it)
                _loading.value = false
            }
        }
    }

    fun mediaById(id: Long): MediaItem? = _media.value.firstOrNull { it.id == id }

    /** Timeline buckets: today / yesterday / this week / month / year. */
    fun timelineBuckets(items: List<MediaItem>): List<Pair<String, List<MediaItem>>> {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        return items.groupBy { item ->
            val date = Instant.ofEpochMilli(item.sortDateMs).atZone(zone).toLocalDate()
            when {
                date == today -> "Today"
                date == today.minusDays(1) -> "Yesterday"
                date.isAfter(today.minusDays(7)) -> "This week"
                date.month == today.month && date.year == today.year -> "Earlier this month"
                date.year == today.year -> date.month.name.lowercase()
                    .replaceFirstChar { it.uppercase() }
                else -> date.year.toString()
            }
        }.toList()
    }

    fun toggleFavorite(item: MediaItem) {
        viewModelScope.launch(Dispatchers.IO) {
            val dao = container.database.favoriteDao()
            if (dao.favoriteIds().contains(item.id)) dao.remove(item.id)
            else dao.add(FavoriteEntity(item.id, System.currentTimeMillis()))
        }
    }

    fun isFavorite(id: Long): Boolean = _favorites.value.contains(id)

    /** Runs the on-device AI over every not-yet-indexed item, newest first. */
    fun indexLibrary(force: Boolean = false) {
        if (_indexing.value) return
        indexJob = viewModelScope.launch(Dispatchers.IO) {
            _indexing.value = true
            val indexer = container.newIndexer()
            try {
                val items = _media.value.ifEmpty { container.mediaStore.allMedia(true) }
                for (item in items) {
                    if (!isActive) break
                    runCatching { indexer.index(item, force) }
                }
                reloadPeople(items)
                computeDuplicates()
            } finally {
                runCatching { indexer.close() }
                _indexing.value = false
            }
        }
    }

    fun cancelIndexing() {
        indexJob?.cancel()
        indexJob = null
        _indexing.value = false
    }

    fun computeDuplicates() {
        viewModelScope.launch(Dispatchers.IO) {
            val hashed = container.database.mediaIndexDao().hashed()
            val groups = ArrayList<MutableList<MediaIndexEntity>>()
            hashed.forEach { entry ->
                if (entry.perceptualHash == 0L) return@forEach
                val group = groups.firstOrNull { g ->
                    g.any { DHash.isNearDuplicate(it.perceptualHash, entry.perceptualHash) }
                }
                if (group != null) group += entry else groups += mutableListOf(entry)
            }
            val media = _media.value.associateBy { it.id }
            _duplicates.value = groups
                .filter { it.size > 1 }
                .map { g -> g.mapNotNull { media[it.mediaId] } }
                .filter { it.size > 1 }
        }
    }

    fun search(raw: String) {
        _query.value = raw
        if (raw.isBlank()) {
            _searchResults.value = emptyList()
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val media = _media.value
            val matchedIds = runCatching {
                container.database.mediaIndexDao().searchMedia(raw)
            }.getOrDefault(emptyList()).toSet()
            val lower = raw.lowercase()
            _searchResults.value = media.filter { item ->
                item.id in matchedIds || item.name.lowercase().contains(lower) ||
                    item.bucketName.lowercase().contains(lower)
            }
        }
    }

    private suspend fun reloadPeople(items: List<MediaItem>) {
        val dao = container.database.peopleDao()
        val list = runCatching { dao.observePeople().first() }.getOrDefault(emptyList())
        val media = items.associateBy { it.id }
        _people.value = list.map { person ->
            val mediaIds = dao.mediaForPerson(person.id)
            PersonSummary(
                id = person.id,
                name = person.name,
                faceCount = mediaIds.size,
                coverMediaId = mediaIds.firstNotNullOfOrNull { id -> media[id]?.id }
            )
        }
    }

    fun renamePerson(id: Long, name: String) {
        viewModelScope.launch(Dispatchers.IO) {
            container.database.peopleDao().renamePerson(id, name)
            reloadPeople(_media.value)
        }
    }

    fun personMedia(personId: Long): List<MediaItem> {
        val ids = runCatching {
            kotlinx.coroutines.runBlocking { container.database.peopleDao().mediaForPerson(personId) }
        }.getOrDefault(emptyList()).toSet()
        return _media.value.filter { it.id in ids }
    }
}
