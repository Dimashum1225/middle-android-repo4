package com.yandex.practicum.middle_homework_4.data.news_service

import android.content.ContentValues.TAG
import android.content.Context
import android.util.Log
import com.google.gson.Gson
import com.yandex.practicum.middle_homework_4.data.database.entity.News
import com.yandex.practicum.middle_homework_4.ui.contract.NewsService
import kotlin.text.Charsets.UTF_8


class NewsServiceImpl(
    application: Context,
    fileName: String
) : NewsService {
    private var source: List<News>? = null
    private val maxItem = PAGE_SIZE
    private val size: Int
        get() = source?.size ?: 0

    init {
        loadAssetsFromFile(application, fileName)
    }

    override fun fetchData(page: Int): NewsResponse {
        require(page > 0) { "Номер страницы должен быть положительным" }
        val start = (page.toLong() - 1) * maxItem
        if (start >= size) return NewsResponse(nextPage = null, news = emptyList())
        val end = (start + maxItem).coerceAtMost(size.toLong()).toInt()
        val responseList = source?.subList(start.toInt(), end) ?: emptyList()
        Log.i(TAG, "NewsService loading data : page = $page | data $responseList")
        return NewsResponse(nextPage = if (end < size) page + 1 else null, news = responseList)
    }

    private fun loadAssetsFromFile(context: Context, fileName: String) {
        val inputStream = context.assets.open(fileName)
        val size = inputStream.available()
        val buffer = ByteArray(size)
        inputStream.read(buffer)
        inputStream.close()
        val json = String(buffer, charset = UTF_8)
        val gson = Gson()
        source = gson.fromJson(json, Array<News>::class.java).toList()
    }

    companion object {
        const val PAGE_SIZE = 11
    }
}
