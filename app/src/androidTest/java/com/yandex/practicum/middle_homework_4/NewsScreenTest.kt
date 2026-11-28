package com.yandex.practicum.middle_homework_4

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.work.Configuration
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.yandex.practicum.middle_homework_4.data.database.NewsDatabase
import kotlinx.coroutines.runBlocking
import org.koin.core.context.GlobalContext.get
import com.yandex.practicum.middle_homework_4.data.work_manager.WorkManagerServiceImp
import com.yandex.practicum.middle_homework_4.ui.MainActivity
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.TimeUnit

class NewsScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun newsAndSettingsWorkAndScheduleUsesSavedValues() {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            compose.activity,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build()
        )
        val testDriver = requireNotNull(WorkManagerTestInitHelper.getTestDriver(compose.activity))
        compose.waitUntil(15_000) {
            compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToIndex(3)
        compose.onNodeWithText("Настройки").performClick()
        compose.onNode(hasSetTextAction() and hasText("Период обновления данных(минуты)"))
            .performTextReplacement("30")
        compose.onNode(hasSetTextAction() and hasText("Отсрочка первого обновления(секунды)"))
            .performTextReplacement("5")
        val database = get().get<NewsDatabase>()
        val previousRefresh = runBlocking { database.getRemoteKeysDao().getCreationTime() ?: 0L }
        compose.onNodeWithText("Сохранить настройки").performClick()
        compose.onNodeWithText("Новости").performClick()
        val manager = WorkManager.getInstance(compose.activity)
        var info: WorkInfo? = null
        compose.waitUntil(15_000) {
            info = manager.getWorkInfosForUniqueWork(WorkManagerServiceImp.REFRESH_WORK_NAME)
                .get(5, TimeUnit.SECONDS).lastOrNull { !it.state.isFinished }
            info?.initialDelayMillis == 5_000L &&
                info?.periodicityInfo?.repeatIntervalMillis == TimeUnit.MINUTES.toMillis(30)
        }
        assertEquals(NetworkType.CONNECTED, info!!.constraints.requiredNetworkType)
        testDriver.setAllConstraintsMet(info!!.id)
        testDriver.setInitialDelayMet(info!!.id)
        compose.waitUntil(20_000) {
            runBlocking { (database.getRemoteKeysDao().getCreationTime() ?: 0L) > previousRefresh }
        }
        compose.waitUntil(15_000) {
            compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToIndex(3)
    }
}
