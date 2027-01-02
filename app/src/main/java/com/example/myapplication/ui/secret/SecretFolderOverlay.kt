package com.example.myapplication.ui.secret

import com.example.myapplication.ui.design.step
import com.example.myapplication.ui.design.OnBrand
import com.example.myapplication.ui.design.touchOnly
import com.example.myapplication.ui.design.BrandOrange
import com.example.myapplication.ui.design.Icon
import com.example.myapplication.ui.design.PaddingValues
import com.example.myapplication.ui.design.Text
import com.example.myapplication.ui.design.padding
import com.example.myapplication.ui.design.spacedBy
import com.example.myapplication.ui.design.nextColors
import androidx.compose.runtime.mutableFloatStateOf
import com.example.myapplication.ui.shared.mascot.MascotEmptyState
import com.example.myapplication.ui.shared.mascot.MascotScene
import androidx.compose.ui.graphics.luminance
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.delay
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.example.myapplication.data.models.Anime
import com.example.myapplication.data.models.MediaType
import com.example.myapplication.data.models.typeManga
import com.example.myapplication.data.models.typeMovie
import com.example.myapplication.data.models.typeSeries
import com.example.myapplication.data.repository.GenreRepository
import com.example.myapplication.network.AppLanguage
import com.example.myapplication.security.SecretFolderAuth
import com.example.myapplication.security.findFragmentActivity
import com.example.myapplication.ui.home.AnimeCardState
import com.example.myapplication.ui.home.OneUiAnimeCard
import com.example.myapplication.ui.navigation.navigateToAddEdit
import com.example.myapplication.ui.navigation.navigateToDetails
import com.example.myapplication.ui.shared.theme.SnProFamily
import com.example.myapplication.ui.shared.theme.isAppInDarkTheme
import com.example.myapplication.utils.Haptic
import com.example.myapplication.utils.getStrings
import com.example.myapplication.utils.performHaptic
import kotlinx.collections.immutable.persistentListOf
import org.koin.compose.koinInject
import kotlin.math.PI
import kotlin.math.sin

private const val BULGE_SEGMENTS = 64

/** Сколько замок держится сжатым после чтения пальца. */
private const val SCAN_HOLD_MILLIS = 260L

/** Цвета секретной папки: те же бренд-зелёный и моно, но в другом ключе, чем оранжевая главная. */
private class SecretPalette(
    val background: Color,
    val surface: Color,
    val ink: Color,
    val muted: Color,
    val onAccent: Color,
) {
    val accent: Color = BrandOrange

    companion object {
        fun of(dark: Boolean) = if (dark) {
            SecretPalette(
                background = Color(0xFF0C0A09),
                surface = Color(0xFF1A1613),
                ink = Color(0xFFF5F0EC),
                muted = Color(0xFF9C928A),
                onAccent = OnBrand,
            )
        } else {
            SecretPalette(
                background = Color(0xFFF5EFEA),
                surface = Color(0xFFFFFFFF),
                ink = Color(0xFF1A1411),
                muted = Color(0xFF6F645C),
                onAccent = Color.White,
            )
        }
    }
}

/** Вытянутая кромка как контур слоя: левый край уходит за экран, правый — «пузырь» у пальца. */
private class SecretBulgeShape(
    private val touchY: Float,
    private val edge: Float,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = Path()
        path.moveTo(0f, 0f)
        for (i in 0..BULGE_SEGMENTS) {
            val y = size.height * i / BULGE_SEGMENTS
            // Граница задана в экранных координатах, слой сдвинут влево на (ширина − edge).
            val x = SecretBulge.screenX(y, touchY, size.height, edge, size.width) + (size.width - edge)
            path.lineTo(x, y)
        }
        path.lineTo(0f, size.height)
        path.close()
        return Outline.Generic(path)
    }
}

private fun bulgePath(touchY: Float, edge: Float, width: Float, height: Float): Path {
    val path = Path()
    for (i in 0..BULGE_SEGMENTS) {
        val y = height * i / BULGE_SEGMENTS
        val x = SecretBulge.screenX(y, touchY, height, edge, width)
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    return path
}

/**
 * Секретная папка поверх рабочей области: вытянутая кромка при жесте, потом три экрана —
 * замок (каждый раз при открытии, пока не пройдена биометрия), пустое состояние и основной
 * список. Содержимое не компонуется, пока замок не открыт.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun SecretFolderOverlay(
    host: SecretFolderHostState,
    viewModel: SecretFolderViewModel,
    language: AppLanguage,
    navController: NavController,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    modifier: Modifier = Modifier,
) {
    val open = viewModel.isOpen
    BackHandler(enabled = open) { host.close() }

    // Приложение ушло в фон — папка закрывается и снова встретит замком.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, host) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) host.closeNow()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val visible by remember(host) { derivedStateOf { viewModel.isOpen || host.edge > 0.5f } }
    if (!visible) return

    val isDark = isAppInDarkTheme()
    val palette = remember(isDark, nextColors) { SecretPalette.of(isDark) }
    val ru = language == AppLanguage.RU
    val context = LocalContext.current
    val view = LocalView.current
    val activity = remember(context) { context.findFragmentActivity() }
    val unlocked = viewModel.unlocked

    var message by remember { mutableStateOf<String?>(null) }
    var running by remember { mutableStateOf(false) }
    // Реакция замка на палец. Момент самого касания система приложению не сообщает,
    // только итог чтения: узнан палец или нет.
    var accepted by remember { mutableStateOf(false) }
    var misses by remember { mutableIntStateOf(0) }
    var missed by remember { mutableStateOf(false) }
    val authenticate: () -> Unit = {
        if (!running && !accepted && activity != null) {
            message = null
            running = SecretFolderAuth.authenticate(
                activity = activity,
                ru = ru,
                onSuccess = {
                    running = false
                    accepted = true
                },
                onMiss = { misses++ },
                onFailure = {
                    running = false
                    message = it
                },
            )
        }
    }
    val currentAuthenticate by rememberUpdatedState(authenticate)
    val fullyOpen by remember(host) {
        derivedStateOf { viewModel.isOpen && host.screenWidth > 0f && host.edge >= host.screenWidth * 0.98f }
    }
    // Замок сам просит биометрию, как только папка встала на место.
    LaunchedEffect(fullyOpen, unlocked) {
        if (fullyOpen && !unlocked) currentAuthenticate()
    }

    LaunchedEffect(misses) {
        if (misses > 0) {
            missed = true
            delay(SCAN_HOLD_MILLIS)
            missed = false
        }
    }
    // Узнанный палец: замок мгновение остаётся сжатым и подсвеченным и только потом открывается.
    // Папку за это время могли закрыть — тогда открывать нечего.
    LaunchedEffect(accepted) {
        if (accepted) {
            delay(SCAN_HOLD_MILLIS)
            if (viewModel.isOpen) {
                performHaptic(view, Haptic.Success)
                viewModel.unlock()
            }
            accepted = false
        }
    }

    // Экран замка уходит с задержкой: сначала должно быть видно, как замок открылся.
    val lockExit = animateFloatAsState(
        targetValue = if (unlocked) 1f else 0f,
        animationSpec = tween(durationMillis = 420, delayMillis = 480, easing = FastOutSlowInEasing),
        label = "secretLockExit",
    )
    val showLock by remember { derivedStateOf { !viewModel.unlocked || lockExit.value < 0.999f } }

    val base = MaterialTheme.colorScheme
    val scheme = remember(base, palette) {
        base.copy(
            background = palette.background,
            surface = palette.surface,
            surfaceVariant = palette.surface,
            primary = palette.accent,
            onBackground = palette.ink,
            onSurface = palette.ink,
            secondary = palette.muted,
            onSurfaceVariant = palette.muted,
        )
    }

    val closeThreshold = with(LocalDensity.current) { 72.dp.toPx() }
    var dragged by remember { mutableFloatStateOf(0f) }

    Box(modifier.fillMaxSize().onSizeChanged { host.updateSize(it.width.toFloat(), it.height.toFloat()) }) {
        // Мягкий шлейф за кромкой: три штриха разной ширины вместо дорогого размытия.
        Canvas(Modifier.fillMaxSize()) {
            val edge = host.edge
            if (edge <= 0.5f || edge >= size.width - 1f) return@Canvas
            val path = bulgePath(host.touchY, edge, size.width, size.height)
            val strength = (edge / (size.width * SecretPullGeometry.MAX_STRETCH_FRACTION)).coerceIn(0f, 1f)
            drawPath(path, Color.Black.copy(alpha = 0.05f * strength), style = Stroke(width = 96.dp.toPx()))
            drawPath(path, Color.Black.copy(alpha = 0.07f * strength), style = Stroke(width = 56.dp.toPx()))
            drawPath(path, Color.Black.copy(alpha = 0.10f * strength), style = Stroke(width = 24.dp.toPx()))
        }

        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val width = host.screenWidth
                    val edge = host.edge
                    translationX = edge - width
                    if (edge >= width - 0.5f) {
                        clip = false
                        shape = RectangleShape
                    } else {
                        clip = true
                        shape = SecretBulgeShape(host.touchY, edge)
                    }
                }
                // Папка — верхний слой: страницы под ней касаний не получают.
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) awaitPointerEvent().changes.forEach { it.consume() }
                    }
                }
                // Потянуть влево — закрыть, как закрывается шторка.
                .pointerInput(open) {
                    if (open) {
                        detectHorizontalDragGestures(
                            onDragStart = { dragged = 0f },
                            onDragEnd = {
                                if (dragged < -closeThreshold) host.close()
                                dragged = 0f
                            },
                            onDragCancel = { dragged = 0f },
                            onHorizontalDrag = { change, delta ->
                                change.consume()
                                dragged += delta
                            },
                        )
                    }
                },
        ) {
            MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
                Box(Modifier.fillMaxSize().background(palette.background)) {
                    if (unlocked) {
                        SecretContent(
                            viewModel = viewModel,
                            palette = palette,
                            language = language,
                            navController = navController,
                            sharedTransitionScope = sharedTransitionScope,
                            animatedVisibilityScope = animatedVisibilityScope,
                            onClose = {
                                performHaptic(view, Haptic.Light)
                                host.close()
                            },
                        )
                    }
                    if (showLock) {
                        SecretLockScreen(
                            palette = palette,
                            ru = ru,
                            touched = accepted || missed,
                            unlocked = unlocked,
                            message = message,
                            running = running || accepted,
                            onAuthenticate = authenticate,
                            onClose = {
                                performHaptic(view, Haptic.Light)
                                host.close()
                            },
                            // Открытый замок приближается и растворяется, под ним уже лежит папка.
                            modifier = Modifier.graphicsLayer {
                                val progress = lockExit.value
                                alpha = 1f - progress
                                scaleX = 1f + 0.12f * progress
                                scaleY = 1f + 0.12f * progress
                            },
                        )
                    }
                }
            }
        }

        // Контур кромки поверх слоя: пока тянут, видно, где она проходит.
        Canvas(Modifier.fillMaxSize()) {
            val edge = host.edge
            if (edge <= 0.5f || edge >= size.width - 1f) return@Canvas
            val strength = (edge / (size.width * SecretPullGeometry.MAX_STRETCH_FRACTION)).coerceIn(0f, 1f)
            drawPath(
                bulgePath(host.touchY, edge, size.width, size.height),
                palette.accent.copy(alpha = 0.85f * strength),
                style = Stroke(width = 2.dp.toPx()),
            )
        }
    }
}

// ——— Экран 1: замок ———

@Composable
private fun SecretLockScreen(
    palette: SecretPalette,
    ru: Boolean,
    touched: Boolean,
    unlocked: Boolean,
    message: String?,
    running: Boolean,
    onAuthenticate: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 32.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        SecretLock(
            touched = touched,
            unlocked = unlocked,
            dark = palette.background.luminance() < 0.5f,
            enabled = !running && !unlocked,
            description = if (ru) "Открыть секретную папку" else "Open the secret folder",
            onClick = onAuthenticate,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = if (ru) "Секретная папка" else "Secret folder",
            style = MaterialTheme.typography.headlineMedium.copy(fontFamily = SnProFamily, fontWeight = FontWeight.Black),
            color = palette.ink,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp.step()))
        Text(
            text = message ?: if (ru) "Подтвердите отпечатком пальца или лицом, чтобы открыть замок" else "Confirm with your fingerprint or face to open the lock",
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = SnProFamily),
            color = palette.muted,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(28.dp.step()))
        // Сканер вызывается сам, поэтому кнопка нужна только после отмены или ошибки.
        // Место под ней занято всегда, чтобы замок не прыгал.
        val retry = message != null && !running && !unlocked
        Box(
            Modifier
                .alpha(if (retry) 1f else 0f)
                .clip(CircleShape)
                .background(palette.accent)
                .clickable(enabled = retry, onClick = onAuthenticate)
                .padding(horizontal = 32.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (ru) "Подтвердить" else "Confirm",
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = SnProFamily, fontWeight = FontWeight.Bold),
                color = palette.onAccent,
            )
        }
        Spacer(Modifier.height(12.dp.step()))
        Text(
            text = if (ru) "Закрыть" else "Close",
            style = MaterialTheme.typography.labelLarge.copy(fontFamily = SnProFamily),
            color = palette.muted,
            modifier = Modifier
                .clip(CircleShape)
                .clickable(onClick = onClose)
                .padding(horizontal = 20.dp, vertical = 10.dp),
        )
    }
}

// ——— Экраны 2 и 3: основной и пустое состояние ———

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun SecretContent(
    viewModel: SecretFolderViewModel,
    palette: SecretPalette,
    language: AppLanguage,
    navController: NavController,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onClose: () -> Unit,
) {
    val titles by viewModel.titles.collectAsStateWithLifecycle()
    val ru = language == AppLanguage.RU
    val view = LocalView.current
    val genreRepository: GenreRepository = koinInject()
    val strings = getStrings(language)

    Column(Modifier.fillMaxSize().background(palette.background)) {
        SecretHeader(palette, ru, titles.size, onClose)
        if (titles.isEmpty()) {
            SecretEmptyState(palette, ru, Modifier.weight(1f))
        } else {
            LazyColumn(
                flingBehavior = com.example.myapplication.ui.shared.theme.IosScroll.flingBehavior(),
                // Нижняя карточка не должна уходить под системную панель навигации.
                modifier = Modifier.weight(1f).navigationBarsPadding(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
                verticalArrangement = spacedBy(16.dp),
            ) {
                items(titles, key = { it.id }, contentType = { "secret_title" }) { anime ->
                    val typeLabel = when (anime.mediaType) {
                        MediaType.ANIME -> strings.typeAnime
                        MediaType.MANGA -> strings.typeManga
                        MediaType.MOVIE -> strings.typeMovie
                        MediaType.SERIES -> strings.typeSeries
                        MediaType.GAME -> if (language == AppLanguage.RU) "Игра" else "Game"
                    }
                    val state = remember(anime, language) {
                        secretCardState(anime, language, genreRepository, typeLabel, viewModel.imagePath(anime.imageFileName))
                    }
                    with(sharedTransitionScope) {
                        OneUiAnimeCard(
                            state = state,
                            animatedVisibilityScope = animatedVisibilityScope,
                            onClick = {
                                performHaptic(view, Haptic.Light)
                                navController.navigateToDetails(anime.id)
                            },
                            onEditClick = {
                                performHaptic(view, Haptic.Light)
                                navController.navigateToAddEdit(anime.id)
                            },
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun secretCardState(
    anime: Anime,
    language: AppLanguage,
    genreRepository: GenreRepository,
    mediaTypeLabel: String,
    imagePath: String?,
): AnimeCardState {
    val title = when (language) {
        AppLanguage.EN -> anime.titleEn?.takeIf { it.isNotBlank() } ?: anime.title
        AppLanguage.RU -> anime.titleRu?.takeIf { it.isNotBlank() } ?: anime.title
    }
    return AnimeCardState(
        id = anime.id,
        title = title,
        rating = anime.rating,
        genres = persistentListOf(
            *anime.tags.take(3)
                .mapNotNull { genreRepository.getLabel(it, language).takeIf { name -> name.isNotBlank() } }
                .toTypedArray(),
        ),
        episodesLabel = when (anime.mediaType) {
            MediaType.MANGA -> "${anime.episodes} ch."
            MediaType.GAME -> anime.releaseYear?.takeIf { it > 0 }?.toString().orEmpty()
            else -> "${anime.episodes} eps."
        },
        imagePath = imagePath,
        mediaTypeLabel = mediaTypeLabel,
        mediaType = anime.mediaType,
        isFavorite = anime.isFavorite,
        language = language,
    )
}

@Composable
private fun SecretHeader(palette: SecretPalette, ru: Boolean, count: Int, onClose: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 24.dp)
            .padding(top = 20.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = if (ru) "Секретная папка" else "Secret folder",
                maxLines = 1,
                style = MaterialTheme.typography.displaySmall.copy(
                    fontWeight = FontWeight.Black,
                    fontFamily = SnProFamily,
                    letterSpacing = (-0.5).sp,
                ),
                color = palette.ink,
            )
            Spacer(Modifier.height(2.dp.step()))
            Text(
                text = titlesCountLabel(count, ru),
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = SnProFamily),
                color = palette.accent,
            )
        }
        Spacer(Modifier.width(12.dp.step()))
        Box(
            Modifier
                .size(44.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = touchOnly,
                    onClick = onClose,
                )
                .clip(CircleShape)
                .background(palette.surface),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Close, contentDescription = if (ru) "Закрыть" else "Close", tint = palette.ink)
        }
    }
}

private fun titlesCountLabel(count: Int, ru: Boolean): String {
    if (!ru) return if (count == 1) "1 title" else "$count titles"
    val lastTwo = count % 100
    val last = count % 10
    val word = when {
        lastTwo in 11..14 -> "тайтлов"
        last == 1 -> "тайтл"
        last in 2..4 -> "тайтла"
        else -> "тайтлов"
    }
    return "$count $word"
}

/** Пустая папка: засыпающая папка покачивается, над ней всплывают «z». */
@Composable
private fun SecretEmptyState(palette: SecretPalette, ru: Boolean, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        MascotEmptyState(
            scene = MascotScene.Empty,
            title = if (ru) "Здесь пока пусто" else "Nothing here yet",
            subtitle = if (ru) "Добавьте тайтл через меню «⋯» на его странице — в ленте он больше не появится" else "Add a title from the “⋯” menu on its page — it will no longer appear in your feed",
            titleColor = palette.ink,
            subtitleColor = palette.muted,
            isDark = palette.background.luminance() < 0.5f,
        )
    }
}
