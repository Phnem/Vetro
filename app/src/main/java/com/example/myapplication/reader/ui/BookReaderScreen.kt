package com.example.myapplication.reader.ui

import android.app.Activity
import android.graphics.BitmapFactory
import android.graphics.drawable.ColorDrawable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myapplication.reader.model.BookDocument
import com.example.myapplication.reader.model.BookPosition
import com.example.myapplication.reader.model.TocEntry
import com.example.myapplication.reader.pdf.PdfPageRenderer
import com.example.myapplication.ui.shared.components.GrabberReservedTop
import com.example.myapplication.ui.shared.components.IosSheetScaffold
import com.example.myapplication.ui.shared.loading.BubbleClusterLoader
import com.example.myapplication.ui.shared.theme.BrandOrange
import com.example.myapplication.ui.shared.theme.SnProFamily
import com.example.myapplication.ui.shared.theme.isAppInDarkTheme
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import java.io.File
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private enum class Popover { DISPLAY, TEXT }

/** Поля страницы по макету и запас под нижний ряд, чтобы он не закрывал последние строки. */
private val PageSide = 24.dp
private val PageTopExtra = 14.dp
private val BarReserve = 112.dp
private val ChapterGap = 36.dp

/** Что нижний ряд знает о книге и чем ею управляет: заполняет тот, кто сейчас рисует листы. */
class ReaderNavigator {
    var pages by mutableStateOf(ReaderPageInfo(0, 0, 0f))
    var hasPrevious by mutableStateOf(false)
    var hasNext by mutableStateOf(false)
    var position by mutableStateOf(BookPosition.START)
    var seek: (Int) -> Unit = {}
    var chapterStep: (Int) -> Unit = {}
    var turn: (Int) -> Unit = {}
    var jump: (BookPosition) -> Unit = {}
}

@Composable
fun BookReaderScreen(viewModel: BookReaderViewModel, ru: Boolean, onClose: () -> Unit) {
    val load by viewModel.state.collectAsStateWithLifecycle()
    // Пока настройки не прочитаны, не рисуем ничего: иначе книга сверстается дважды.
    val settings = viewModel.settings.collectAsStateWithLifecycle().value ?: return
    val theme = settings.theme ?: if (isAppInDarkTheme()) ReaderTheme.DARK else ReaderTheme.LIGHT
    val colors = readerColors(theme)
    var chrome by rememberSaveable { mutableStateOf(ReaderChromeState.BAR) }
    var popover by remember { mutableStateOf<Popover?>(null) }
    var lastPopover by remember { mutableStateOf(Popover.DISPLAY) }
    var gear by remember { mutableStateOf(Rect.Zero) }
    var letters by remember { mutableStateOf(Rect.Zero) }
    var contents by remember { mutableStateOf(false) }
    val navigator = remember { ReaderNavigator() }
    val page by rememberUpdatedState(colors.page)
    val backdrop = rememberLayerBackdrop {
        drawRect(page)
        drawContent()
    }
    ReaderWindow(settings, colors)

    BackHandler(enabled = popover != null || chrome == ReaderChromeState.PANEL) {
        if (popover != null) popover = null else chrome = ReaderChromeState.BAR
    }

    fun open(target: Popover) {
        popover = if (popover == target) null else target
        lastPopover = target
    }

    val ready = load as? BookLoad.Ready
    val toc = ready?.document?.toc.orEmpty()

    IosSheetScaffold(
        sheetVisible = contents,
        onDismiss = { contents = false },
        sheetHeightFraction = 0.72f,
        content = {
            Box(Modifier.fillMaxSize().background(colors.page)) {
                Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                    when (val state = load) {
                        is BookLoad.Loading -> LoadingSheet(viewModel.request.title, state.progress, colors, ru)
                        is BookLoad.Failed -> FailedSheet(state.reason, colors, ru, onRetry = viewModel::load, onClose = onClose)
                        is BookLoad.Ready -> {
                            val onTapCenter = { chrome = chrome.onTap() }
                            when (val document = state.document) {
                                is BookDocument.Reflow -> ReflowReader(
                                    document, state.start, settings, colors, ru, navigator, viewModel::onPosition, onTapCenter,
                                )
                                is BookDocument.Paged -> PdfReader(
                                    document, state.file, state.start, settings.flow, colors, ru, navigator,
                                    viewModel::onPosition, onTapCenter,
                                )
                            }
                        }
                    }
                }

                if (ready != null) {
                    if (chrome == ReaderChromeState.HIDDEN && navigator.pages.count > 0) {
                        Text(
                            "${navigator.pages.index + 1} / ${navigator.pages.count}",
                            color = colors.muted,
                            fontFamily = SnProFamily,
                            fontSize = 12.sp,
                            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 6.dp),
                        )
                    }
                    ReaderChrome(
                        state = chrome,
                        onStateChange = { chrome = it },
                        colors = colors,
                        ru = ru,
                        flow = settings.flow,
                        pageArrow = null,
                        onFlow = { flow -> viewModel.update { it.copy(flow = flow) } },
                        actions = buildList {
                            add(
                                ReaderBarAction(ReaderIcons.Gear, if (ru) "Вид" else "Display", onPositioned = { gear = it }) {
                                    open(Popover.DISPLAY)
                                },
                            )
                            // Страницы PDF готовые: кеглю и шрифту там менять нечего.
                            if (ready.document is BookDocument.Reflow) {
                                add(
                                    ReaderBarAction(ReaderIcons.TextAa, if (ru) "Шрифт" else "Text", onPositioned = { letters = it }) {
                                        open(Popover.TEXT)
                                    },
                                )
                            }
                        },
                        pages = navigator.pages,
                        onSeek = { navigator.seek(it) },
                        hasPrevious = navigator.hasPrevious,
                        hasNext = navigator.hasNext,
                        onPrevious = { navigator.chapterStep(-1) },
                        onNext = { navigator.chapterStep(1) },
                        modifier = Modifier.align(Alignment.BottomCenter),
                        onContents = if (toc.isEmpty()) null else ({ contents = true }),
                    )
                    ReaderPopover(
                        visible = popover != null,
                        anchor = if (lastPopover == Popover.DISPLAY) gear else letters,
                        backdrop = backdrop,
                        darkPage = theme == ReaderTheme.DARK,
                        onDismiss = { popover = null },
                    ) {
                        if (lastPopover == Popover.DISPLAY) {
                            ReaderDisplayOptions(settings, theme, ru, viewModel::update)
                        } else {
                            ReaderTextOptions(settings.typography, ru) { typography ->
                                viewModel.update { it.copy(typography = typography) }
                            }
                        }
                    }
                }
            }
        },
        sheetContent = {
            ContentsList(toc, navigator.position, ru) { entry ->
                contents = false
                navigator.jump(entry.position)
            }
        },
    )
}

/** Строка состояния, цвет значков на ней и яркость окна — по настройкам читалки. */
@Composable
private fun ReaderWindow(settings: ReaderSettings, colors: ReaderColors) {
    val view = LocalView.current
    val window = (view.context as? Activity)?.window ?: return
    LaunchedEffect(settings.statusBar, colors) {
        window.setBackgroundDrawable(ColorDrawable(colors.page.toArgb()))
        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (settings.statusBar) controller.show(WindowInsetsCompat.Type.statusBars())
        else controller.hide(WindowInsetsCompat.Type.statusBars())
        controller.isAppearanceLightStatusBars = !colors.isDark
        controller.isAppearanceLightNavigationBars = !colors.isDark
    }
    LaunchedEffect(settings.brightness) {
        val brightness = settings.brightness ?: return@LaunchedEffect
        window.attributes = window.attributes.apply { screenBrightness = brightness }
    }
}

@Composable
private fun LoadingSheet(title: String, progress: Float?, colors: ReaderColors, ru: Boolean) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        BubbleClusterLoader(Modifier.size(46.dp), color = colors.ink)
        Spacer(Modifier.height(20.dp))
        Text(title, color = colors.ink, fontFamily = SnProFamily, fontWeight = FontWeight.Bold, fontSize = 17.sp,
            textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        val percent = progress?.let { " ${(it * 100).roundToInt()}%" }.orEmpty()
        Text((if (ru) "Открываю книгу…" else "Opening the book…") + percent, color = colors.muted, fontFamily = SnProFamily,
            fontSize = 13.sp)
    }
}

@Composable
private fun FailedSheet(reason: ReaderFailure, colors: ReaderColors, ru: Boolean, onRetry: () -> Unit, onClose: () -> Unit) {
    val text = when (reason) {
        ReaderFailure.NO_NETWORK ->
            if (ru) "Не получилось связаться с сервером. Проверьте сеть." else "Could not reach the server. Check the network."
        ReaderFailure.NO_TEXT ->
            if (ru) "Для этой книги пока нет файла с текстом." else "There is no text file for this book yet."
        ReaderFailure.BROKEN ->
            if (ru) "Файл книги не скачался или не открылся." else "The book file could not be downloaded or opened."
    }
    Column(
        Modifier.fillMaxSize().padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text, color = colors.ink, fontFamily = SnProFamily, fontSize = 16.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SheetButton(if (ru) "Назад" else "Back", colors, filled = false, onClose)
            if (reason != ReaderFailure.NO_TEXT) SheetButton(if (ru) "Повторить" else "Retry", colors, filled = true, onRetry)
        }
    }
}

@Composable
private fun SheetButton(label: String, colors: ReaderColors, filled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .height(42.dp)
            .clip(CircleShape)
            .background(if (filled) colors.control else Color.Transparent)
            .border(1.dp, colors.control, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (filled) colors.onControl else colors.ink, fontFamily = SnProFamily,
            fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}

/** Порядок вёрстки глав: та, что на экране, затем соседние по очереди. */
internal fun layoutOrder(current: Int, count: Int): Sequence<Int> {
    if (count <= 0) return emptySequence()
    val start = current.coerceIn(0, count - 1)
    return sequence {
        yield(start)
        for (distance in 1 until count) {
            if (start + distance < count) yield(start + distance)
            if (start - distance >= 0) yield(start - distance)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReflowReader(
    document: BookDocument.Reflow,
    start: BookPosition,
    settings: ReaderSettings,
    colors: ReaderColors,
    ru: Boolean,
    navigator: ReaderNavigator,
    onPosition: (BookPosition) -> Unit,
    onTapCenter: () -> Unit,
) {
    var position by remember(document) { mutableStateOf(start) }
    LaunchedEffect(document) { snapshotFlow { position }.collect { onPosition(it) } }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val resolver = LocalFontFamilyResolver.current
        val direction = LocalLayoutDirection.current
        val statusTop = WindowInsets.statusBarsIgnoringVisibility.getTop(density)
        val navigationBottom = WindowInsets.navigationBars.getBottom(density)
        val top = with(density) { statusTop.toDp() } + PageTopExtra
        val bottom = with(density) { navigationBottom.toDp() } + BarReserve
        val width = constraints.maxWidth - with(density) { (PageSide * 2).roundToPx() }
        val height = constraints.maxHeight - with(density) { (top + bottom).roundToPx() }
        val count = document.chapters.size
        if (width <= 0 || height <= 0 || count == 0) return@BoxWithConstraints

        val typography = settings.typography
        val create = {
            Typesetter(
                TextMeasurer(resolver, density, direction, cacheSize = 0),
                density, width, height, typography, document.metadata.language, ru,
            )
        }
        // Вёрстке в фоне и рисованию нужны свои измерители: один на два потока делить нельзя.
        val drawing = remember(width, height, typography, ru, resolver, density) { create() }
        var layouts by remember(drawing) { mutableStateOf<Map<Int, ChapterLayout>>(emptyMap()) }
        // Куда перейти, когда нужная глава свёрстана. После смены набора — на то же место.
        var jump by remember(drawing) { mutableStateOf<BookPosition?>(position) }
        // Перемотка ползунком пролистывает до места; оглавление, главы и смена набора переходят сразу.
        var flip by remember(drawing) { mutableStateOf(false) }
        LaunchedEffect(drawing) {
            val worker = create()
            while (true) {
                val next = layoutOrder(position.chapter, count).firstOrNull { it !in layouts } ?: break
                val layout = withContext(Dispatchers.Default) { worker.chapter(document, next) }
                layouts = layouts + (next to layout)
            }
        }

        val map = remember(layouts) {
            // Пока глава не свёрстана, её страницы оцениваются по средней плотности уже свёрстанных.
            val pages = layouts.values.sumOf { it.pages.size }
            val characters = layouts.keys.sumOf { document.chapters[it].length }
            val perPage = if (pages > 0 && characters > 0) characters.toFloat() / pages else 900f
            PageMap(IntArray(count) { layouts[it]?.pages?.size ?: ceil(document.chapters[it].length / perPage).toInt() })
        }
        val global = map.global(position.chapter, layouts[position.chapter]?.pageOf(position) ?: 0)

        val go: (BookPosition, Boolean) -> Unit = { target, animated ->
            val safe = target.copy(chapter = target.chapter.coerceIn(0, count - 1))
            position = safe
            flip = animated
            jump = safe
        }
        SideEffect {
            navigator.pages = ReaderPageInfo(global, map.total, (global + 1f) / map.total.coerceAtLeast(1))
            navigator.position = position
            navigator.hasPrevious = position.chapter > 0
            navigator.hasNext = position.chapter < count - 1
            navigator.jump = { go(it, false) }
            navigator.chapterStep = { delta -> go(BookPosition((position.chapter + delta).coerceIn(0, count - 1)), false) }
            navigator.seek = { index ->
                val (chapter, page) = map.locate(index)
                go(layouts[chapter]?.pagePosition(page) ?: BookPosition(chapter), true)
            }
        }

        val latestLayouts by rememberUpdatedState(layouts)
        if (settings.flow == ReaderFlow.PAGE) {
            val items = remember(layouts) {
                buildList {
                    for (chapter in 0 until count) {
                        repeat(layouts[chapter]?.pages?.size ?: 1) { add(chapter to it) }
                    }
                }
            }
            val latest by rememberUpdatedState(items)
            val pager = rememberPagerState(initialPage = position.chapter.coerceIn(0, count - 1)) { latest.size }
            val scope = rememberCoroutineScope()
            LaunchedEffect(drawing, jump, layouts) {
                val target = jump ?: return@LaunchedEffect
                val first = items.indexOfFirst { it.first == target.chapter }
                if (first < 0) return@LaunchedEffect
                val layout = layouts[target.chapter]
                val page = first + (layout?.pageOf(target) ?: 0)
                if (flip && layout != null) unlessInterrupted { pager.animateScrollToPage(page) }
                else pager.scrollToPage(page)
                if (layout != null) jump = null
            }
            LaunchedEffect(drawing, pager) {
                snapshotFlow { pager.settledPage }.collect { index ->
                    if (jump != null) return@collect
                    val (chapter, page) = latest.getOrNull(index) ?: return@collect
                    val layout = latestLayouts[chapter]
                    if (layout == null) {
                        if (chapter != position.chapter) position = BookPosition(chapter)
                    } else if (position.chapter != chapter || layout.pageOf(position) != page) {
                        position = layout.pagePosition(page)
                    }
                }
            }
            SideEffect {
                navigator.turn = { delta ->
                    scope.launch {
                        val target = (pager.currentPage + delta).coerceIn(0, (latest.size - 1).coerceAtLeast(0))
                        pager.animateScrollToPage(target)
                    }
                }
            }
            HorizontalPager(
                state = pager,
                beyondViewportPageCount = 1,
                key = { index -> latest.getOrNull(index)?.let { "${it.first}:${it.second}" } ?: index },
                modifier = Modifier.fillMaxSize().readerTaps(navigator, turns = true, onTapCenter),
            ) { index ->
                val (chapter, page) = latest.getOrNull(index) ?: return@HorizontalPager
                val layout = latestLayouts[chapter]
                if (layout == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        BubbleClusterLoader(Modifier.size(40.dp), color = colors.muted)
                    }
                } else {
                    Column(Modifier.fillMaxSize().padding(start = PageSide, end = PageSide, top = top)) {
                        layout.pages.getOrElse(page) { emptyList() }.forEachIndexed { i, slice ->
                            if (i > 0 && slice.fromLine == 0) {
                                Spacer(Modifier.height(layout.flow[slice.piece].spaceBefore.asDp(density.density)))
                            }
                            PieceView(document, layout, slice.piece, slice.fromLine, slice.toLine, drawing, colors)
                        }
                    }
                }
            }
        } else {
            val rows = remember(layouts) {
                buildList {
                    for (chapter in 0 until count) {
                        repeat((layouts[chapter]?.pieces?.size ?: 1).coerceAtLeast(1)) { add(chapter to it) }
                    }
                }
            }
            val latest by rememberUpdatedState(rows)
            val list = rememberLazyListState(initialFirstVisibleItemIndex = position.chapter.coerceIn(0, count - 1))
            LaunchedEffect(drawing, jump, layouts) {
                val target = jump ?: return@LaunchedEffect
                val first = rows.indexOfFirst { it.first == target.chapter }
                if (first < 0) return@LaunchedEffect
                val layout = layouts[target.chapter]
                if (layout == null) {
                    list.scrollToItem(first)
                } else {
                    val (piece, line) = layout.lineOf(target)
                    val flow = layout.flow.getOrNull(piece)
                    val offset = if (line == 0 || flow == null) 0
                    else (flow.spaceBefore + flow.extraTop + flow.lineBottoms[line - 1]).roundToInt()
                    if (flip) unlessInterrupted { list.animateScrollToItem(first + piece, offset) }
                    else list.scrollToItem(first + piece, offset)
                    jump = null
                }
            }
            LaunchedEffect(drawing, list) {
                snapshotFlow { list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }.collect { (index, offset) ->
                    if (jump != null) return@collect
                    val (chapter, piece) = latest.getOrNull(index) ?: return@collect
                    val layout = latestLayouts[chapter]
                    val flow = layout?.flow?.getOrNull(piece)
                    position = if (layout == null || flow == null) {
                        BookPosition(chapter)
                    } else {
                        val inside = offset - flow.spaceBefore - flow.extraTop
                        layout.position(piece, flow.lineBottoms.indexOfFirst { it > inside }.coerceAtLeast(0))
                    }
                }
            }
            LazyColumn(
                state = list,
                contentPadding = PaddingValues(start = PageSide, end = PageSide, top = top, bottom = bottom),
                modifier = Modifier.fillMaxSize().readerTaps(navigator, turns = false, onTapCenter),
            ) {
                items(
                    count = latest.size,
                    key = { index -> latest.getOrNull(index)?.let { "${it.first}:${it.second}" } ?: index },
                ) { index ->
                    val (chapter, piece) = latest.getOrNull(index) ?: return@items
                    val layout = latestLayouts[chapter]
                    if (layout == null) {
                        Box(Modifier.fillMaxWidth().height(240.dp), contentAlignment = Alignment.Center) {
                            BubbleClusterLoader(Modifier.size(40.dp), color = colors.muted)
                        }
                    } else if (piece < layout.pieces.size) {
                        val flow = layout.flow[piece]
                        Column {
                            val gap = when {
                                piece > 0 -> flow.spaceBefore.asDp(density.density)
                                chapter > 0 -> ChapterGap
                                else -> 0.dp
                            }
                            Spacer(Modifier.height(gap))
                            if (flow.lineBottoms.isNotEmpty()) {
                                PieceView(document, layout, piece, 0, flow.lineBottoms.size, drawing, colors)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun Float.asDp(density: Float): Dp = (this / density).dp

/**
 * Прокрутка с анимацией, которую читатель может перехватить пальцем. Перехват отменяет только саму прокрутку, и
 * вызвавший должен продолжить, иначе переход навсегда остаётся «в пути» и место чтения перестаёт запоминаться.
 * Отмену самого эффекта (пришла новая цель) пропускаем дальше.
 */
private suspend fun unlessInterrupted(scroll: suspend () -> Unit) {
    try {
        scroll()
    } catch (e: CancellationException) {
        currentCoroutineContext().ensureActive()
    }
}

/** Тап по краям листает, по середине — показывает и прячет управление. */
private fun Modifier.readerTaps(navigator: ReaderNavigator, turns: Boolean, onTapCenter: () -> Unit): Modifier =
    pointerInput(turns) {
        detectTapGestures { offset ->
            when {
                turns && offset.x < size.width * 0.25f -> navigator.turn(-1)
                turns && offset.x > size.width * 0.75f -> navigator.turn(1)
                else -> onTapCenter()
            }
        }
    }

/** Строки `[from, to)` одного куска главы. Высота ровно та, что заложена при разбиении на страницы. */
@Composable
private fun PieceView(
    document: BookDocument.Reflow,
    layout: ChapterLayout,
    index: Int,
    from: Int,
    to: Int,
    typesetter: Typesetter,
    colors: ReaderColors,
) {
    val piece = layout.pieces.getOrNull(index) ?: return
    val flow = layout.flow[index]
    val top = if (from == 0) 0f else flow.lineBottoms[from - 1]
    val extra = if (from == 0) flow.extraTop else 0f
    val box = Modifier.fillMaxWidth().height((flow.lineBottoms[to - 1] - top + extra).asDp(typesetter.density.density))
    when (piece) {
        is BookPiece.Text -> {
            val result = remember(typesetter, piece) { typesetter.text(piece) }
            val spoken = remember(result, from, to) {
                val text = piece.content.text
                val first = result.getLineStart(from.coerceAtMost(result.lineCount - 1)).coerceIn(0, text.length)
                val last = result.getLineEnd((to - 1).coerceAtMost(result.lineCount - 1)).coerceIn(first, text.length)
                text.substring(first, last)
            }
            Canvas(box.semantics { contentDescription = spoken }) {
                clipRect {
                    drawText(result, color = colors.ink, topLeft = Offset(typesetter.indent(piece.kind).toFloat(), extra - top))
                }
            }
        }
        is BookPiece.Header -> {
            val parts = remember(typesetter, piece) { typesetter.header(piece).first }
            Canvas(box.semantics { contentDescription = listOfNotNull(piece.label, piece.title).joinToString(". ") }) {
                parts.forEachIndexed { i, (text, y) ->
                    val color = if (i == 0 && piece.label != null) colors.muted else colors.ink
                    drawText(text, color = color, topLeft = Offset(0f, y))
                }
            }
        }
        is BookPiece.Picture -> {
            val bitmap by produceState<ImageBitmap?>(null, document, piece.imageId, typesetter.width) {
                value = withContext(Dispatchers.Default) { decodePicture(document, piece.imageId, typesetter.width) }
            }
            Box(box) {
                bitmap?.let { Image(it, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
            }
        }
        is BookPiece.Gap -> Spacer(box)
    }
}

/** Картинка, уменьшенная примерно до ширины страницы: сканы в книгах бывают в тысячи пикселей. */
private fun decodePicture(document: BookDocument.Reflow, imageId: String, width: Int): ImageBitmap? {
    val bytes = document.images[imageId]?.bytes() ?: return null
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    var sample = 1
    while (width > 0 && options.outWidth / (sample * 2) >= width) sample *= 2
    options.inJustDecodeBounds = false
    options.inSampleSize = sample
    return runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap() }.getOrNull()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PdfReader(
    document: BookDocument.Paged,
    file: File,
    start: BookPosition,
    flow: ReaderFlow,
    colors: ReaderColors,
    ru: Boolean,
    navigator: ReaderNavigator,
    onPosition: (BookPosition) -> Unit,
    onTapCenter: () -> Unit,
) {
    val renderer = remember(file) { runCatching { PdfPageRenderer(file) }.getOrNull() }
    DisposableEffect(renderer) { onDispose { renderer?.close() } }
    if (renderer == null || renderer.pageCount == 0) {
        Box(Modifier.fillMaxSize().readerTaps(navigator, turns = false, onTapCenter), contentAlignment = Alignment.Center) {
            Text(if (ru) "Этот PDF не открылся." else "This PDF could not be opened.", color = colors.ink, fontFamily = SnProFamily)
        }
        return
    }
    val count = renderer.pageCount
    var current by remember(file) { mutableStateOf(start.chapter.coerceIn(0, count - 1)) }
    var jump by remember(file) { mutableStateOf<Int?>(null) }
    var flip by remember(file) { mutableStateOf(false) }
    LaunchedEffect(file) { snapshotFlow { current }.collect { onPosition(BookPosition(it)) } }

    val go: (Int, Boolean) -> Unit = { target, animated ->
        val safe = target.coerceIn(0, count - 1)
        current = safe
        flip = animated
        jump = safe
    }
    // Кнопки глав идут по оглавлению файла, а без него — по страницам.
    val chapters = remember(document) { document.toc.map { it.position.chapter }.distinct().sorted() }
    SideEffect {
        navigator.pages = ReaderPageInfo(current, count, (current + 1f) / count)
        navigator.position = BookPosition(current)
        navigator.hasPrevious = current > 0
        navigator.hasNext = current < count - 1
        navigator.seek = { go(it, true) }
        navigator.jump = { go(it.chapter, false) }
        navigator.chapterStep = { delta ->
            val next = if (delta > 0) chapters.firstOrNull { it > current } else chapters.lastOrNull { it < current }
            go(next ?: (current + delta), false)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val top = with(density) { WindowInsets.statusBarsIgnoringVisibility.getTop(density).toDp() } + PageTopExtra
        val bottom = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() } + BarReserve
        val widthPx = constraints.maxWidth

        if (flow == ReaderFlow.PAGE) {
            val pager = rememberPagerState(initialPage = current) { count }
            val scope = rememberCoroutineScope()
            LaunchedEffect(jump) {
                jump?.let { if (flip) unlessInterrupted { pager.animateScrollToPage(it) } else pager.scrollToPage(it) }
                jump = null
            }
            LaunchedEffect(pager) {
                snapshotFlow { pager.settledPage }.collect { if (jump == null) current = it }
            }
            SideEffect {
                navigator.turn = { delta ->
                    scope.launch { pager.animateScrollToPage((pager.currentPage + delta).coerceIn(0, count - 1)) }
                }
            }
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxSize().readerTaps(navigator, turns = true, onTapCenter),
            ) { page ->
                Box(Modifier.fillMaxSize().padding(top = top, bottom = bottom), contentAlignment = Alignment.Center) {
                    PdfPage(renderer, page, widthPx, colors, Modifier.fillMaxSize().pinchZoom())
                }
            }
        } else {
            val list = rememberLazyListState(initialFirstVisibleItemIndex = current)
            LaunchedEffect(jump) {
                jump?.let { if (flip) unlessInterrupted { list.animateScrollToItem(it) } else list.scrollToItem(it) }
                jump = null
            }
            LaunchedEffect(list) {
                snapshotFlow { list.firstVisibleItemIndex }.collect { if (jump == null) current = it }
            }
            LazyColumn(
                state = list,
                contentPadding = PaddingValues(top = top, bottom = bottom),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize().readerTaps(navigator, turns = false, onTapCenter),
            ) {
                items(count) { page -> PdfPage(renderer, page, widthPx, colors, Modifier.fillMaxWidth()) }
            }
        }
    }
}

@Composable
private fun PdfPage(renderer: PdfPageRenderer, page: Int, widthPx: Int, colors: ReaderColors, modifier: Modifier) {
    val bitmap by produceState<ImageBitmap?>(null, renderer, page, widthPx) {
        value = runCatching { renderer.render(page, widthPx)?.asImageBitmap() }.getOrNull()
    }
    val image = bitmap
    if (image == null) {
        Box(Modifier.fillMaxWidth().height(420.dp), contentAlignment = Alignment.Center) {
            BubbleClusterLoader(Modifier.size(40.dp), color = colors.muted)
        }
    } else {
        Image(image, contentDescription = null, contentScale = ContentScale.Fit, modifier = modifier)
    }
}

/** Щипок приближает скан; пока приближено, один палец двигает лист, а не листает. */
@Composable
private fun Modifier.pinchZoom(): Modifier {
    var scale by remember { mutableFloatStateOf(1f) }
    var shift by remember { mutableStateOf(Offset.Zero) }
    return clipToBounds()
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                do {
                    val event = awaitPointerEvent()
                    if (event.changes.size > 1 || scale > 1f) {
                        scale = (scale * event.calculateZoom()).coerceIn(1f, 4f)
                        val limitX = size.width * (scale - 1f) / 2f
                        val limitY = size.height * (scale - 1f) / 2f
                        val moved = shift + event.calculatePan()
                        shift = Offset(moved.x.coerceIn(-limitX, limitX), moved.y.coerceIn(-limitY, limitY))
                        // Неподвижный палец — это тап: его съедать нельзя.
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                } while (event.changes.any { it.pressed })
            }
        }
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            translationX = shift.x
            translationY = shift.y
        }
}

@Composable
private fun ContentsList(toc: List<TocEntry>, position: BookPosition, ru: Boolean, onPick: (TocEntry) -> Unit) {
    val current = toc.indexOfLast { it.position <= position }
    val list = rememberLazyListState()
    LaunchedEffect(current) { if (current > 3) list.scrollToItem(current - 3) }
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = GrabberReservedTop)) {
        Text(if (ru) "Оглавление" else "Contents", fontFamily = SnProFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp,
            color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(8.dp))
        LazyColumn(state = list, modifier = Modifier.fillMaxWidth()) {
            items(toc.size) { index ->
                val entry = toc[index]
                Text(
                    entry.title,
                    fontFamily = SnProFamily,
                    fontWeight = if (index == current) FontWeight.Bold else FontWeight.Normal,
                    fontSize = 16.sp,
                    color = if (index == current) BrandOrange else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPick(entry) }
                        .padding(start = (entry.level.coerceIn(0, 4) * 14).dp, top = 11.dp, bottom = 11.dp),
                )
            }
        }
    }
}
