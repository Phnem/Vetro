package com.example.myapplication.agent

import com.example.myapplication.ui.design.BrandOrange
import com.example.myapplication.ui.design.Icon
import com.example.myapplication.ui.design.PaddingValues
import com.example.myapplication.ui.design.RoundedCornerShape
import com.example.myapplication.ui.design.Text
import com.example.myapplication.ui.design.padding
import com.example.myapplication.ui.design.spacedBy
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.example.myapplication.data.repository.ImageStorageRepository
import com.example.myapplication.ui.shared.components.MotionBottomSheet
import com.example.myapplication.ui.shared.components.rememberIosSheetSwipe
import com.phnem.vetro.R
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/**
 * Выбор вложения: меню «Прикрепить» у кнопки «+», системные выборы картинки и файла, шторка с тайтлами коллекции.
 * Меню — сплошное, раскрывается у самой кнопки ([Menu] ставится рядом с ней). Шторку тайтлов рисует [Overlay]: владелец
 * ставит её отдельным полноразмерным соседом поля ввода.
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
    var menuOpen by mutableStateOf(false)
        private set
    var titlesOpen by mutableStateOf(false)
        private set
    internal var launchImage: () -> Unit = {}
    internal var launchFile: () -> Unit = {}

    fun open() {
        if (current().size >= AgentAttachments.MAX) {
            onProblem(strings.attachFull)
            return
        }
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

    /** Меню «Прикрепить». Ставится в тот же `Box`, что и кнопка «+»: всплывающее окно раскрывается у неё. */
    @Composable
    fun Menu(palette: AgentPalette) {
        val itemColors = MenuDefaults.itemColors(textColor = palette.text, leadingIconColor = BrandOrange)
        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = ::close,
            containerColor = palette.raised,
            shape = RoundedCornerShape(20.dp),
            tonalElevation = 0.dp,
            shadowElevation = 10.dp,
        ) {
            DropdownMenuItem(
                text = { Text(strings.attachTitle, style = MaterialTheme.typography.bodyLarge) },
                leadingIcon = { Icon(painterResource(R.drawable.ph_film_slate_fill), null, Modifier.size(20.dp)) },
                onClick = ::openTitles,
                colors = itemColors,
            )
            DropdownMenuItem(
                text = { Text(strings.attachImage, style = MaterialTheme.typography.bodyLarge) },
                leadingIcon = { Icon(painterResource(R.drawable.ph_image), null, Modifier.size(20.dp)) },
                onClick = { menuOpen = false; launchImage() },
                colors = itemColors,
            )
            DropdownMenuItem(
                text = { Text(strings.attachFile, style = MaterialTheme.typography.bodyLarge) },
                leadingIcon = { Icon(painterResource(R.drawable.ph_folder_plus), null, Modifier.size(20.dp)) },
                onClick = { menuOpen = false; launchFile() },
                colors = itemColors,
            )
        }
    }

    /** Шторка с тайтлами коллекции. Поверх экрана, на весь размер, чтобы было куда вырасти. */
    @Composable
    fun Overlay(palette: AgentPalette) {
        if (titlesOpen) AgentTitlePicker(strings, palette, onPick = { closeTitles(); add(it) }, onDismiss = ::closeTitles)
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

private val typeOrder = listOf("anime", "movie", "tv", "manga", "book")

@Composable
private fun AgentTitlePicker(strings: AgentStrings, palette: AgentPalette, onPick: (AgentAttachment.Title) -> Unit, onDismiss: () -> Unit) {
    val library: AgentLibrary = koinInject()
    val images: ImageStorageRepository = koinInject()
    var entries by remember { mutableStateOf<List<AgentEntry>?>(null) }
    var query by remember { mutableStateOf("") }
    var type by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(library) { entries = runCatching { library.snapshot() }.getOrDefault(emptyList()) }
    val types = remember(entries) { typeOrder.filter { known -> entries.orEmpty().any { it.type == known } } }
    val shown = remember(entries, query, type) {
        val needle = query.trim().lowercase()
        entries.orEmpty()
            .filter { (type == null || it.type == type) && (needle.isEmpty() || it.titles.any { title -> title.lowercase().contains(needle) }) }
            .take(80)
    }

    val motion = remember { MutableTransitionState(false).apply { targetState = true } }
    val close = { motion.targetState = false }
    // Шторка снимается, когда уход доигран: так она уезжает вниз, а не пропадает.
    LaunchedEffect(motion.currentState, motion.targetState) {
        if (!motion.currentState && !motion.targetState) onDismiss()
    }
    val swipe = rememberIosSheetSwipe(onDismiss = close)
    MotionBottomSheet(
        visibleState = motion,
        onDismiss = close,
        isDark = palette.dark,
        panelModifier = Modifier.fillMaxWidth().fillMaxHeight(0.86f).imePadding(),
        swipe = swipe,
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    strings.pickTitle, Modifier.weight(1f), color = palette.text,
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                )
                AgentRoundButton(R.drawable.ph_x, strings.close, palette, onClick = close, size = 38.dp, iconSize = 17.dp)
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(16.dp)).background(palette.surface)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = spacedBy(10.dp),
            ) {
                Icon(Icons.Filled.Search, null, Modifier.size(20.dp), BrandOrange)
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text(strings.pickTitleSearch, color = palette.secondary, style = MaterialTheme.typography.bodyLarge)
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it.take(80) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.text),
                        cursorBrush = SolidColor(BrandOrange),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    )
                }
                if (query.isNotEmpty()) {
                    Icon(
                        painterResource(R.drawable.ph_x), strings.clearSearch,
                        Modifier.size(18.dp).clip(CircleShape).agentPressable { query = "" },
                        palette.secondary,
                    )
                }
            }
            if (types.size > 1) {
                LazyRow(
                    Modifier.fillMaxWidth().padding(top = 10.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = spacedBy(8.dp),
                ) {
                    items(listOf<String?>(null) + types) { option ->
                        val selected = type == option
                        Box(
                            Modifier.clip(CircleShape).background(if (selected) BrandOrange.copy(alpha = 0.18f) else palette.surface)
                                .agentPressable { type = option }.padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(
                                if (option == null) strings.pickTitleAll else strings.typeLabel(option),
                                color = if (selected) palette.text else palette.secondary,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            )
                        }
                    }
                }
            }
            if (entries != null && shown.isEmpty()) {
                Text(strings.pickTitleEmpty, Modifier.padding(24.dp), color = palette.secondary)
            }
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f).padding(top = 6.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            ) {
                items(shown, key = { it.id }) { entry ->
                    val cover = remember(entry.id) {
                        val name = entry.anime?.imageFileName
                        name?.let(images::getImageFilePath)?.let(::File) ?: name?.takeIf { it.startsWith("http") }
                    }
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).agentPressable { onPick(entry.toAttachment()) }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(width = 46.dp, height = 66.dp).clip(RoundedCornerShape(10.dp)).background(palette.raised)) {
                            if (cover != null) AsyncImage(cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                        Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = spacedBy(3.dp)) {
                            Text(
                                entry.title, color = palette.text, style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                listOfNotNull(
                                    strings.typeLabel(entry.type),
                                    entry.anime?.releaseYear?.takeIf { it > 0 }?.toString(),
                                    strings.statusLabel(entry.status),
                                ).joinToString(" · "),
                                color = palette.secondary, style = MaterialTheme.typography.labelMedium, maxLines = 1,
                            )
                        }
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
