package com.example.myapplication.di

import android.content.Context
import com.example.myapplication.AppScope
import com.example.myapplication.audiobooks.catalog.BookCatalogConfig
import com.example.myapplication.reader.net.BookFileStore
import com.example.myapplication.reader.net.BookFilesApi
import com.example.myapplication.reader.position.ReadingPositionStore
import com.example.myapplication.reader.ui.BookReaderViewModel
import com.example.myapplication.reader.ui.BookRequest
import com.example.myapplication.reader.ui.ReaderLinkMemory
import java.io.File
import okhttp3.OkHttpClient
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.viewmodel.dsl.viewModel
import org.koin.core.qualifier.named
import org.koin.dsl.module

/** Читалка книг. Ссылки берутся из API каталога (с токеном), сами файлы — обычным клиентом без авторизации. */
val readerModule = module {
    single { BookFilesApi(get<OkHttpClient>(named(CATALOG_HTTP)), BookCatalogConfig.API_V1) }
    single { BookFileStore(File(androidContext().filesDir, "reader/books"), get<OkHttpClient>()) }
    single { ReadingPositionStore(File(androidContext().filesDir, "reader/positions.json")) }
    single { ReaderLinkMemory(androidContext().getSharedPreferences("reader_links", Context.MODE_PRIVATE)) }
    viewModel { (request: BookRequest) ->
        BookReaderViewModel(request, get(), get(), get(), get(), get(named("settings")), get<AppScope>())
    }
}
