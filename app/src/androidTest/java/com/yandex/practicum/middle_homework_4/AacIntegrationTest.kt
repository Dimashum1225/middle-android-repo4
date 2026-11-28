package com.yandex.practicum.middle_homework_4

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.paging.ExperimentalPagingApi
import androidx.paging.LoadType
import androidx.paging.PagingConfig
import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.paging.RemoteMediator
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yandex.practicum.middle_homework_4.data.NewsRemoteMediator
import com.yandex.practicum.middle_homework_4.data.database.NewsDatabase
import com.yandex.practicum.middle_homework_4.data.database.entity.News
import com.yandex.practicum.middle_homework_4.data.news_service.NewsServiceImpl
import com.yandex.practicum.middle_homework_4.data.setting_repository.SettingContainer
import com.yandex.practicum.middle_homework_4.data.setting_repository.SettingsRepositoryImpl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@OptIn(ExperimentalPagingApi::class)
@RunWith(AndroidJUnit4::class)
class AacIntegrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun settingsUseDefaultsForMissingKeysAndPersistBothValues() = runBlocking {
        val file = File(context.cacheDir, "settings-${System.nanoTime()}.preferences_pb")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = PreferenceDataStoreFactory.create(scope = scope) { file }
        try {
            val repository = SettingsRepositoryImpl(store)
            repository.readSetting()
            assertEquals(SettingContainer.initial, repository.state.value)

            store.edit { it[longPreferencesKey("REFRESH_PERIOD")] = 30 }
            repository.readSetting()
            assertEquals(SettingContainer(30, SettingContainer.FIST_LAUNCH_DELAY), repository.state.value)

            store.edit { it.clear(); it[longPreferencesKey("FIRST_LAUNCH_DELAY")] = 5 }
            repository.readSetting()
            assertEquals(SettingContainer(SettingContainer.DEFAULT_REFRESH_PERIOD, 5), repository.state.value)

            repository.saveSetting(periodic = 45, delayed = 5)
            assertEquals(SettingContainer(45, 5), repository.state.value)
            val stored = store.data.first()
            assertEquals(45L, stored[longPreferencesKey("REFRESH_PERIOD")])
            assertEquals(5L, stored[longPreferencesKey("FIRST_LAUNCH_DELAY")])
            val anotherRepository = SettingsRepositoryImpl(store)
            anotherRepository.readSetting()
            assertEquals(SettingContainer(45, 5), anotherRepository.state.value)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun allNewsLoadInNinePagesWithoutDuplicatesOrMissingItems() {
        val service = NewsServiceImpl(context, "runews.json")
        val ids = mutableListOf<Int>()
        var page: Int? = 1
        var pages = 0
        while (page != null) {
            val response = service.fetchData(page)
            ids += response.news.map { it.id }
            page = response.nextPage
            pages++
            assertTrue("Бесконечная пагинация", pages <= 9)
        }
        assertEquals(9, pages)
        assertEquals(91, ids.size)
        assertEquals(ids.size, ids.distinct().size)
        assertTrue(service.fetchData(10).news.isEmpty())
    }

    @Test
    fun mediatorCachesAllPagesAndReusesFreshDatabase() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, NewsDatabase::class.java).build()
        try {
            val mediator = NewsRemoteMediator(NewsServiceImpl(context, "runews.json"), database)
            assertEquals(RemoteMediator.InitializeAction.LAUNCH_INITIAL_REFRESH, mediator.initialize())
            var state = PagingState<Int, News>(emptyList(), null, PagingConfig(11), 0)
            for (page in 1..9) {
                val result = mediator.load(if (page == 1) LoadType.REFRESH else LoadType.APPEND, state)
                assertTrue(result is RemoteMediator.MediatorResult.Success)
                assertEquals(page == 9, (result as RemoteMediator.MediatorResult.Success).endOfPaginationReached)
                val source = database.getNewsDao().getNews()
                val loaded = source.load(PagingSource.LoadParams.Refresh(null, 100, false))
                    as PagingSource.LoadResult.Page<Int, News>
                source.invalidate()
                state = PagingState(listOf(loaded), null, PagingConfig(11), 0)
            }
            assertEquals(91, state.pages.single().data.size)
            assertEquals(RemoteMediator.InitializeAction.SKIP_INITIAL_REFRESH, mediator.initialize())
            val last = state.pages.single().data.last()
            assertNull(database.getRemoteKeysDao().getRemoteKeyByNewsID(last.id)?.nextKey)
        } finally {
            database.close()
        }
    }
}
