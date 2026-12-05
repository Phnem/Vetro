package com.example.myapplication.agent

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.myapplication.ui.shared.theme.isAppInDarkTheme
import com.example.myapplication.ui.workspace.TtmMenu
import com.example.myapplication.ui.workspace.TtmMenuItem
import com.kyant.backdrop.Backdrop
import com.phnem.vetro.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/**
 * Выбор вложения: меню «Прикрепить» (то же, что меню «…» дока), системные выборы картинки и файла, список тайтлов коллекции.
 * Владелец ставит [Overlay] отдельным полноразмерным соседом поля ввода: меню растёт от кнопки вверх и влево и должно иметь место.
 */
@Stable
internal class AgentAttachController(
    private val scope: CoroutineScope,
    private val context: Context,
    private val strings: AgentStrings,
    private val current: () -> List<AgentAttachment>,
    private val onAdd: (AgentAttachment) -> Unit,
    private val onProblem: (String) -> Unit,
) {
    var origin by mutableStateOf<Rect?>(null)
        private set
    var menuOpen by mutableStateOf(false)
        private set
    var titlesOpen by mutableStateOf(false)
        private set
    internal var launchImage: () -> Unit = {}
    internal var launchFile: () -> Unit = {}

    fun open(anchor: Rect) {
        if (current().size >= AgentAttachments.MAX) {
            onProblem(strings.attachFull)
            return
        }
        origin = anchor
        menuOpen = true
    }

    fun close() {
        menuOpen = false
    }

    fun openTitles() {
        menuOpen = false
        titlesOpen = true
    }

    fun closeTitles() {
        titlesOpen = false
    }

    fun add(attachment: AgentAttachment?) {
        when {
            attachment == null -> onProblem(strings.attachFailed)
            !AgentAttachments.canAdd(current(), attachment) -> onProblem(strings.attachFull)
            else -> onAdd(attachment)
        }
    }

    fun imagePicked(uri: Uri?) {
        if (uri == null) return
        scope.launch { add(AgentAttachmentReader.image(context.contentResolver, uri)) }
    }

    fun filePicked(uri: Uri?) {
        if (uri == null) return
        scope.launch {
            val name = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
            }.getOrNull()
            add(AgentAttachmentReader.file(context.contentResolver, uri, name))
        }
    }

    @Composable
    fun Overlay(backdrop: Backdrop) {
        val items = remember(strings) {
            listOf(
                TtmMenuItem(strings.attachTitle, ::openTitles) { tint -> Icon(painterResource(R.drawable.ph_film_slate_fill), null, Modifier.size(20.dp), tint) },
                TtmMenuItem(strings.attachImage, { menuOpen = false; launchImage() }) { tint -> Icon(painterResource(R.drawable.ph_image), null, Modifier.size(20.dp), tint) },
                TtmMenuItem(strings.attachFile, { menuOpen = false; launchFile() }) { tint -> Icon(painterResource(R.drawable.ph_folder_plus), null, Modifier.size(20.dp), tint) },
            )
        }
        TtmMenu(expanded = menuOpen, origin = origin, items = items, backdrop = backdrop, onDismiss = ::close)
        if (titlesOpen) AgentTitlePicker(strings, onPick = { closeTitles(); add(it) }, onDismiss = ::closeTitles)
    }
}

@Composable
internal fun rememberAgentAttach(
    strings: AgentStrings,
    current: List<AgentAttachment>,
    onAdd: (AgentAttachment) -> Unit,
    onProblem: (String) -> Unit,
): AgentAttachController {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latest = rememberUpdatedState(current)
    val latestAdd = rememberUpdatedState(onAdd)
    val latestProblem = rememberUpdatedState(onProblem)
    val controller = remember(context, strings) {
        AgentAttachController(scope, context, strings, { latest.value }, { latestAdd.value(it) }, { latestProblem.value(it) })
    }
    val image = rememberLauncherForActivityResult(ActivityResultContracts.GetContent(), controller::imagePicked)
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), controller::filePicked)
    controller.launchImage = { image.launch("image/*") }
    controller.launchFile = { file.launch(arrayOf("text/*", "application/json", "application/x-subrip", "application/octet-stream")) }
    return controller
}

@Composable
private fun AgentTitlePicker(strings: AgentStrings, onPick: (AgentAttachment.Title) -> Unit, onDismiss: () -> Unit) {
    val library: AgentLibrary = koinInject()
    val dark = isAppInDarkTheme()
    val text = if (dark) Color(0xFFF3F3F3) else Color(0xFF191919)
    val secondary = if (dark) Color(0xFFB9B9B9) else Color(0xFF555555)
    val panel = if (dark) Color(0xFF1E1E1E) else Color(0xFFF4F4F4)
    var entries by remember { mutableStateOf<List<AgentEntry>?>(null) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(library) { entries = runCatching { library.snapshot() }.getOrDefault(emptyList()) }
    val shown = remember(entries, query) {
        val needle = query.trim().lowercase()
        entries.orEmpty().filter { needle.isEmpty() || it.titles.any { title -> title.lowercase().contains(needle) } }.take(60)
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().background(panel, RoundedCornerShape(24.dp)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(strings.pickTitle, color = text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            TextField(
                value = query,
                onValueChange = { query = it.take(80) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text(strings.pickTitleHint) },
                shape = RoundedCornerShape(16.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = text.copy(alpha = 0.08f), unfocusedContainerColor = text.copy(alpha = 0.08f),
                    focusedTextColor = text, unfocusedTextColor = text,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    cursorColor = Color(0xFFE85002),
                ),
            )
            if (entries != null && shown.isEmpty()) Text(strings.pickTitleEmpty, color = secondary)
            LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(shown, key = { it.id }) { entry ->
                    Column(
                        Modifier.fillMaxWidth().clickable { onPick(entry.toAttachment()) }.padding(vertical = 10.dp, horizontal = 4.dp),
                    ) {
                        Text(entry.title, color = text, maxLines = 2)
                        Text(entry.type, color = secondary, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

private fun AgentEntry.toAttachment() = AgentAttachment.Title(
    title = title,
    id = id,
    type = type,
    year = anime?.releaseYear,
    status = status,
    rating = rating?.toDouble(),
)
