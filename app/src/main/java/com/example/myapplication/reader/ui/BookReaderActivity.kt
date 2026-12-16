package com.example.myapplication.reader.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.example.myapplication.data.local.AppLanguagePrefs
import com.example.myapplication.network.AppLanguage
import com.example.myapplication.ui.shared.theme.AppThemed
import kotlinx.coroutines.flow.map
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import org.koin.core.parameter.parametersOf
import org.koin.core.qualifier.named

/** Читалка книг. Отдельная activity, как у манги: свой режим системных панелей и своя яркость окна. */
class BookReaderActivity : ComponentActivity() {

    private val settings: DataStore<Preferences> by inject(named("settings"))

    private val viewModel: BookReaderViewModel by viewModel {
        parametersOf(
            BookRequest(
                vetroId = intent.getStringExtra(EXTRA_VETRO_ID).orEmpty(),
                title = intent.getStringExtra(EXTRA_TITLE).orEmpty(),
                language = intent.getStringExtra(EXTRA_LANGUAGE),
            ),
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AppThemed(settings) {
                val ru by remember { settings.data.map { AppLanguagePrefs.from(it) == AppLanguage.RU } }
                    .collectAsState(initial = false)
                BookReaderScreen(viewModel, ru, onClose = ::finish)
            }
        }
    }

    override fun onStop() {
        viewModel.flush()
        super.onStop()
    }

    companion object {
        private const val EXTRA_VETRO_ID = "book_vetro_id"
        private const val EXTRA_TITLE = "book_title"
        private const val EXTRA_LANGUAGE = "book_language"

        fun intent(context: Context, vetroId: String, title: String, language: String?): Intent =
            Intent(context, BookReaderActivity::class.java)
                .putExtra(EXTRA_VETRO_ID, vetroId)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_LANGUAGE, language)
    }
}
