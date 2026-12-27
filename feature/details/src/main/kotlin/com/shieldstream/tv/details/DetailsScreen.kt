package com.shieldstream.tv.details

import com.shieldstream.tv.ui.theme.AppColors
import com.shieldstream.tv.ui.theme.AppShapes
import com.shieldstream.tv.strings.R as StringsR
import com.shieldstream.tv.strings.localizedStringResource
import com.shieldstream.tv.domain.TraktRatingTarget
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import com.shieldstream.tv.domain.NewEpisodes
import com.shieldstream.tv.model.CatalogDetails
import com.shieldstream.tv.model.CatalogItem
import com.shieldstream.tv.model.CastMember
import com.shieldstream.tv.model.Episode
import com.shieldstream.tv.model.Lang
import com.shieldstream.tv.strings.localizedCode
import com.shieldstream.tv.model.HdrType
import com.shieldstream.tv.model.Quality
import com.shieldstream.tv.model.StreamSource
import com.shieldstream.tv.model.WatchProgress
import com.shieldstream.tv.model.isMarkedBroken
import com.shieldstream.tv.ui.component.ActionDockCard
import com.shieldstream.tv.ui.component.ActionMenuDialog
import com.shieldstream.tv.ui.component.ActionMenuItem
import com.shieldstream.tv.ui.component.AppIcons
import com.shieldstream.tv.ui.component.BackdropScrim
import com.shieldstream.tv.ui.component.ScrimmedBackdropImage
import com.shieldstream.tv.ui.component.BottomActionDialog
import com.shieldstream.tv.ui.component.ImdbInlineRating
import com.shieldstream.tv.ui.component.LineIcons
import com.shieldstream.tv.ui.component.SourceMediaBadges
import com.shieldstream.tv.ui.component.ProvideMinimalScroll
import com.shieldstream.tv.ui.component.ProvidePivotScroll
import com.shieldstream.tv.ui.component.TvButton
import com.shieldstream.tv.ui.component.formatEpisodeDate
import com.shieldstream.tv.ui.component.onBackKey
import com.shieldstream.tv.ui.component.rememberCardFocusScale
import com.shieldstream.tv.ui.component.rememberImdbRating
import com.shieldstream.tv.ui.component.requestFocusWithRetry
import com.shieldstream.tv.ui.component.tvClickable
import com.shieldstream.tv.ui.theme.themedScreenBackground
import kotlinx.coroutines.launch
import java.util.Locale

private val DetailsScrims = listOf(
    BackdropScrim(horizontal = true, stops = listOf(0f to 1f, 0.40f to 0.85f, 0.75f to 0f), color = Color.Black),
    BackdropScrim(
        horizontal = false,
        stops = listOf(0.25f to 0f, 0.55f to 0.90f, 0.70f to 1f, 1f to 1f),
        color = Color.Black,
    ),
)
private val Grey = Color(0xFFB3B3B3)
private val WatchedCountColor = Color.White.copy(alpha = 0.75f)

/** Cached bolt on a focused (white) row: a darker green keeps contrast. */
private val CachedFocused = Color(0xFF0A8F3C)

internal enum class DetailsBackAction {
    DISMISS_RATING,
    DISMISS_ACTIONS,
    DISMISS_EPISODE_MENU,
    DISMISS_OVERVIEW,
    DISMISS_SOURCES,
    EXIT_DETAILS,
}

internal fun detailsBackAction(
    actionsOpen: Boolean,
    panelOpen: Boolean,
    ratingOpen: Boolean = false,
    episodeMenuOpen: Boolean = false,
    overviewOpen: Boolean = false,
): DetailsBackAction = when {
    ratingOpen -> DetailsBackAction.DISMISS_RATING
    actionsOpen -> DetailsBackAction.DISMISS_ACTIONS
    episodeMenuOpen -> DetailsBackAction.DISMISS_EPISODE_MENU
    overviewOpen -> DetailsBackAction.DISMISS_OVERVIEW
    panelOpen -> DetailsBackAction.DISMISS_SOURCES
    else -> DetailsBackAction.EXIT_DETAILS
}

private enum class DetailsFocusTarget { PLAY, OVERVIEW, SOURCES, MORE, EPISODE, CAST, SIMILAR }

internal fun detailsSourcesVisible(panelOpen: Boolean, actionsOpen: Boolean): Boolean = panelOpen && !actionsOpen

internal fun detailsMoreVisible(pendingPlay: Boolean): Boolean = !pendingPlay

internal fun detailsDiscoveryVisible(kidsProfile: Boolean): Boolean = !kidsProfile

internal fun shouldRestorePlayFocus(
    panelOpen: Boolean,
    actionsOpen: Boolean,
    episodeMenuOpen: Boolean,
    reopenSources: Boolean,
    skipPlayFocus: Boolean,
    overviewOpen: Boolean = false,
): Boolean = !panelOpen && !actionsOpen && !episodeMenuOpen && !overviewOpen && !reopenSources && !skipPlayFocus

/** Shows at most [max] language codes and summarises the rest, e.g. "EN/RU/IT +4". */
internal fun compactLanguages(languages: List<String>, max: Int = 3): String {
    if (languages.size <= max) return languages.joinToString("/")
    return languages.take(max).joinToString("/") + " +" + (languages.size - max)
}

internal fun upcomingEpisodeDate(airDate: String?, today: String): String? =
    airDate?.takeIf { it.isNotBlank() && it > today }

@Composable
fun DetailsScreen(
    onBack: () -> Unit,
    onPlay: () -> Unit,
    onOpenActor: (Int) -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    kidsProfile: Boolean = false,
    viewModel: DetailsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.events.collect { event ->
                when (event) {
                    DetailsEvent.OpenPlayer -> onPlay()
                }
            }
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.onScreenHidden() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onScreenResumed() }
    BackHandler(enabled = state !is DetailsUiState.Content, onBack = onBack)

    Box(Modifier.fillMaxSize().background(AppColors.Background)) {
        when (val s = state) {
            DetailsUiState.Loading -> CircularProgressIndicator(
                color = Color.White,
                modifier = Modifier.align(Alignment.Center),
            )
            is DetailsUiState.Error -> Text(
                text = s.message,
                color = Color.White,
                modifier = Modifier.align(Alignment.Center),
            )
            is DetailsUiState.Content -> DetailsContent(s, viewModel, onBack, onOpenActor, onOpenItem, kidsProfile)
        }
    }
}

@Composable
private fun DetailsContent(
    state: DetailsUiState.Content,
    viewModel: DetailsViewModel,
    onBack: () -> Unit,
    onOpenActor: (Int) -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    kidsProfile: Boolean,
) {
    var panelOpen by remember { mutableStateOf(false) }
    val reopenSources by viewModel.reopenSources.collectAsStateWithLifecycle()
    LaunchedEffect(reopenSources) {
        if (reopenSources) {
            panelOpen = true
            viewModel.sourcesReopened()
        }
    }
    var actionsOpen by remember { mutableStateOf(false) }
    var overviewOpen by remember { mutableStateOf(false) }
    var ratingTarget by remember { mutableStateOf<TraktRatingTarget?>(null) }
    var episodeMenu by remember { mutableStateOf<Episode?>(null) }
    val handleBack: () -> Unit = {
        when (
            detailsBackAction(
                actionsOpen = actionsOpen,
                panelOpen = panelOpen,
                ratingOpen = ratingTarget != null,
                episodeMenuOpen = episodeMenu != null,
                overviewOpen = overviewOpen,
            )
        ) {
            DetailsBackAction.DISMISS_RATING -> ratingTarget = null
            DetailsBackAction.DISMISS_ACTIONS -> {
                ratingTarget = null
                actionsOpen = false
            }
            DetailsBackAction.DISMISS_EPISODE_MENU -> episodeMenu = null
            DetailsBackAction.DISMISS_OVERVIEW -> overviewOpen = false
            DetailsBackAction.DISMISS_SOURCES -> panelOpen = false
            DetailsBackAction.EXIT_DETAILS -> onBack()
        }
    }
    BackHandler(enabled = true, onBack = handleBack)

    val playRequester = remember { FocusRequester() }
    val overviewRequester = remember { FocusRequester() }
    val sourcesButtonRequester = remember { FocusRequester() }
    val moreButtonRequester = remember { FocusRequester() }
    val episodeRequester = remember { FocusRequester() }
    val castRequester = remember { FocusRequester() }
    var focusReturn by rememberSaveable { mutableStateOf(DetailsFocusTarget.PLAY) }
    var lastEpisodeKey by rememberSaveable { mutableStateOf<String?>(null) }
    var lastActorId by rememberSaveable { mutableStateOf<Int?>(null) }
    var skipPlayFocus by remember { mutableStateOf(viewModel.consumeSimilarFocusRestore()) }
    var resumeTick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumeTick++ }
    LaunchedEffect(panelOpen, actionsOpen, episodeMenu, overviewOpen, reopenSources, resumeTick) {
        if (panelOpen || actionsOpen || episodeMenu != null || overviewOpen) {
            skipPlayFocus = false
        } else if (
            shouldRestorePlayFocus(
                panelOpen = panelOpen,
                actionsOpen = actionsOpen,
                episodeMenuOpen = episodeMenu != null,
                reopenSources = reopenSources,
                skipPlayFocus = skipPlayFocus,
                overviewOpen = overviewOpen,
            )
        ) {
            val restored = when (focusReturn) {
                DetailsFocusTarget.PLAY -> playRequester.requestFocusWithRetry()
                DetailsFocusTarget.OVERVIEW -> overviewRequester.requestFocusWithRetry()
                DetailsFocusTarget.SOURCES -> sourcesButtonRequester.requestFocusWithRetry()
                DetailsFocusTarget.MORE -> moreButtonRequester.requestFocusWithRetry()
                DetailsFocusTarget.EPISODE -> episodeRequester.requestFocusWithRetry()
                DetailsFocusTarget.CAST -> castRequester.requestFocusWithRetry()
                DetailsFocusTarget.SIMILAR -> true
            }
            if (!restored && focusReturn != DetailsFocusTarget.PLAY) {
                playRequester.requestFocusWithRetry()
            }
        }
    }

    val item = state.details.item
    val scrollState = rememberScrollState()
    val scrollScope = rememberCoroutineScope()
    val interactive = !panelOpen && !actionsOpen && episodeMenu == null && !overviewOpen

    Box(Modifier.fillMaxSize().themedScreenBackground().onBackKey(enabled = true, onBack = handleBack)) {
        // Scrims are baked into the bitmap. As two full-screen gradients over the image they cost
        // ~22 ms of GPU time per frame on the Nokia 8010 (median frame 48 ms vs 20 ms baked).
        (item.backdropUrl ?: item.posterUrl)?.let { url ->
            ScrimmedBackdropImage(url = url, scrims = DetailsScrims, modifier = Modifier.fillMaxSize())
        }

        ProvideMinimalScroll(margin = 72.dp) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(top = if (state.isSeries) 24.dp else 44.dp, bottom = 72.dp),
        ) {
            InfoBlock(
                details = state.details,
                state = state,
                interactive = interactive,
                playRequester = playRequester,
                overviewRequester = overviewRequester,
                sourcesButtonRequester = sourcesButtonRequester,
                moreButtonRequester = moreButtonRequester,
                onPlay = {
                    focusReturn = DetailsFocusTarget.PLAY
                    viewModel.play()
                },
                onPlayFromStart = {
                    focusReturn = DetailsFocusTarget.PLAY
                    viewModel.play(fromStart = true)
                },
                onOpenSources = {
                    focusReturn = DetailsFocusTarget.SOURCES
                    viewModel.ensureSources()
                    panelOpen = true
                },
                onOpenActions = {
                    focusReturn = DetailsFocusTarget.MORE
                    actionsOpen = true
                },
                onOpenOverview = {
                    focusReturn = DetailsFocusTarget.OVERVIEW
                    overviewOpen = true
                },
                onScrollToTop = { scrollScope.launch { scrollState.scrollTo(0) } },
                modifier = Modifier.padding(start = 56.dp, end = 56.dp),
            )

            if (state.isSeries) {
                Spacer(Modifier.height(12.dp))
                SeasonsAndEpisodes(
                    state = state,
                    interactive = interactive,
                    targetEpisodeKey = lastEpisodeKey,
                    episodeRequester = episodeRequester,
                    onSeason = { viewModel.selectSeason(it) },
                    onEpisode = {
                        focusReturn = DetailsFocusTarget.PLAY
                        viewModel.playEpisode(it)
                    },
                    onEpisodeLongPress = {
                        focusReturn = DetailsFocusTarget.EPISODE
                        lastEpisodeKey = "${it.season}_${it.number}"
                        episodeMenu = it
                    },
                )
            }

            if (detailsDiscoveryVisible(kidsProfile)) {
                Spacer(Modifier.height(20.dp))
                if (state.details.cast.isNotEmpty()) {
                    CastRow(
                        cast = state.details.cast,
                        interactive = interactive,
                        targetActorId = lastActorId,
                        castRequester = castRequester,
                        onOpenActor = { actorId ->
                            focusReturn = DetailsFocusTarget.CAST
                            lastActorId = actorId
                            onOpenActor(actorId)
                        },
                    )
                }
                Spacer(Modifier.height(20.dp))
                SimilarTitlesRow(
                    mediaType = item.type,
                    itemId = item.id,
                    enabled = interactive,
                    onOpenItem = { related ->
                        focusReturn = DetailsFocusTarget.SIMILAR
                        viewModel.rememberSimilarFocus(related.key)
                        onOpenItem(related)
                    },
                )
            }
        }
        }

        AnimatedVisibility(
            visible = detailsSourcesVisible(panelOpen, actionsOpen),
            enter = fadeIn() + slideInHorizontally { it / 3 },
            exit = fadeOut() + slideOutHorizontally { it / 3 },
            modifier = Modifier.zIndex(2f),
        ) {
            SourcesPanel(
                state = state,
                onPick = { source ->
                    panelOpen = false
                    viewModel.playSource(source)
                },
                isBlocked = viewModel::isBlocked,
                onMarkBroken = viewModel::markSourceBroken,
            )
        }
        if (actionsOpen) {
            val target = ratingTarget
            when {
                target != null -> RatingPickerDialog(
                    state = state,
                    target = target,
                    ratings = state.ratings,
                    onSave = { viewModel.setRating(target, it) },
                    onRetry = viewModel::loadRatings,
                    onDismiss = { ratingTarget = null },
                )
                else -> DetailsActions(
                    state = state,
                    onToggleSeasonWatched = {
                        viewModel.toggleSeasonWatched()
                        actionsOpen = false
                    },
                    onToggleMovieWatched = {
                        viewModel.toggleMovieWatched()
                        actionsOpen = false
                    },
                    onToggleEpisodeWatched = { episode ->
                        viewModel.toggleEpisodeWatched(episode)
                        actionsOpen = false
                    },
                    onToggleMyList = {
                        viewModel.toggleMyList()
                        actionsOpen = false
                    },
                    onToggleFollowing = {
                        viewModel.toggleFollowing()
                        actionsOpen = false
                    },
                    onRate = {
                        ratingTarget = it
                        viewModel.loadRatings()
                    },
                    onDismiss = { actionsOpen = false },
                )
            }
        }

        episodeMenu?.let { episode ->
            EpisodeActions(
                state = state,
                episode = episode,
                onPlay = {
                    episodeMenu = null
                    viewModel.playEpisode(episode)
                },
                onToggleWatched = {
                    viewModel.toggleEpisodeWatched(episode)
                    episodeMenu = null
                },
                onDismiss = { episodeMenu = null },
            )
        }

        if (overviewOpen) {
            OverviewDialog(
                title = item.title,
                tagline = state.details.tagline,
                overview = item.overview.ifBlank { state.details.tagline.orEmpty() },
                onDismiss = { overviewOpen = false },
            )
        }
    }

    state.message?.let { msg ->
        LaunchedEffect(msg) {
            kotlinx.coroutines.delay(3500)
            viewModel.consumeMessage()
        }
    }
}

@Composable
private fun CastRow(
    cast: List<CastMember>,
    interactive: Boolean,
    targetActorId: Int?,
    castRequester: FocusRequester,
    onOpenActor: (Int) -> Unit,
) {
    Text(
        text = localizedStringResource(StringsR.string.details_cast),
        color = Color.White,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        modifier = Modifier.padding(start = 56.dp),
    )
    LazyRow(
        contentPadding = PaddingValues(horizontal = 56.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(cast, key = { it.id }) { actor ->
            ActorCard(
                actor = actor,
                enabled = interactive,
                onClick = { onOpenActor(actor.id) },
                modifier = if (actor.id == targetActorId) Modifier.focusRequester(castRequester) else Modifier,
            )
        }
    }
}

@Composable
private fun ActorCard(
    actor: CastMember,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val scale = rememberCardFocusScale(focused)
    val foreground = if (focused) Color.Black else Color.White
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .zIndex(if (focused) 1f else 0f)
            .width(120.dp)
            .focusProperties { canFocus = enabled }
            .onFocusChanged { focused = it.isFocused }
            .tvClickable(enabled = enabled, onClick = onClick)
            .graphicsLayer {
                val s = scale.value
                scaleX = s
                scaleY = s
            }
            .background(if (focused) Color.White else Color.White.copy(alpha = 0.06f), AppShapes.Control)
            .padding(8.dp),
    ) {
        AsyncImage(
            model = actor.profileUrl,
            contentDescription = actor.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(84.dp)
                .clip(CircleShape)
                .background(AppColors.Placeholder),
        )
        Spacer(Modifier.height(7.dp))
        Text(
            text = actor.name,
            color = foreground,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = actor.character,
            color = foreground.copy(alpha = 0.65f),
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun InfoBlock(
    details: CatalogDetails,
    state: DetailsUiState.Content,
    interactive: Boolean,
    playRequester: FocusRequester,
    overviewRequester: FocusRequester,
    sourcesButtonRequester: FocusRequester,
    moreButtonRequester: FocusRequester,
    onPlay: () -> Unit,
    onPlayFromStart: () -> Unit,
    onOpenSources: () -> Unit,
    onOpenActions: () -> Unit,
    onOpenOverview: () -> Unit,
    onScrollToTop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val item = details.item
    val overview = item.overview.ifBlank { details.tagline.orEmpty() }
    val previewMaxLines = if (state.isSeries) 3 else 4
    var truncated by remember(overview, previewMaxLines) { mutableStateOf(false) }
    var overviewFocused by remember { mutableStateOf(false) }
    Column(
        modifier.widthIn(max = 600.dp),
    ) {
        if (details.logoUrl != null) {
            AsyncImage(
                model = details.logoUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Fit,
                alignment = Alignment.CenterStart,
                modifier = Modifier.heightIn(max = if (state.isSeries) 80.dp else 110.dp).widthIn(max = 420.dp),
            )
        } else {
            Text(
                text = item.title,
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(14.dp))

        MetaRow(details, state)
        if (details.genres.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(details.genres.take(3).joinToString("  ·  "), color = Grey, style = MaterialTheme.typography.bodyMedium)
        }
        details.nextEpisode?.let { next ->
            val nextCode = next.localizedCode()
            val release = remember(next, nextCode) {
                listOf(nextCode, next.title, formatEpisodeDate(next.airDate, includeYear = true))
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = localizedStringResource(StringsR.string.details_coming_soon, release),
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (overview.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            val overviewModifier = if (truncated) {
                Modifier
                    .focusRequester(overviewRequester)
                    .onFocusChanged {
                        overviewFocused = it.isFocused
                        if (it.isFocused) onScrollToTop()
                    }
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                            onScrollToTop()
                            true
                        } else {
                            false
                        }
                    }
                    .focusProperties { down = playRequester }
                    .clip(AppShapes.Control)
                    .background(if (overviewFocused) Color.White.copy(alpha = 0.12f) else Color.Transparent)
                    .border(
                        width = 1.5.dp,
                        color = if (overviewFocused) Color.White.copy(alpha = 0.85f) else Color.Transparent,
                        shape = AppShapes.Control,
                    )
                    .tvClickable(enabled = interactive, onClick = onOpenOverview)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            } else {
                Modifier
            }
            Column(overviewModifier) {
                Text(
                    text = overview,
                    color = Color.White.copy(alpha = 0.9f),
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = previewMaxLines,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { truncated = it.hasVisualOverflow },
                )
                if (truncated) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = localizedStringResource(StringsR.string.details_read_more),
                        color = if (overviewFocused) Color.White else Grey,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    )
                }
            }
        }
        Spacer(Modifier.height(20.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .then(
                    if (truncated) {
                        Modifier.focusProperties { up = overviewRequester }
                    } else {
                        Modifier.onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                                onScrollToTop()
                                true
                            } else {
                                false
                            }
                        }
                    },
                ),
        ) {
            val progress = state.mainProgress
            val resumable = progress?.isResumable == true
            val episodeCode = state.selectedEpisode?.takeIf { state.isSeries }?.let { " ${it.localizedCode()}" }.orEmpty()
            val playLabel = when {
                state.pendingPlay -> localizedStringResource(StringsR.string.details_preparing)
                resumable -> localizedStringResource(StringsR.string.details_resume_episode, episodeCode)
                else -> localizedStringResource(StringsR.string.details_play_episode, episodeCode)
            }
            TvButton(
                text = playLabel,
                icon = AppIcons.Play,
                onClick = onPlay,
                enabled = interactive,
                modifier = Modifier.focusRequester(playRequester),
            )
            if (resumable && !state.pendingPlay) {
                TvButton(
                    text = localizedStringResource(StringsR.string.details_from_the_beginning),
                    onClick = onPlayFromStart,
                    enabled = interactive,
                )
            }
            TvButton(
                text = localizedStringResource(StringsR.string.details_sources),
                icon = AppIcons.List,
                onClick = onOpenSources,
                enabled = interactive,
                modifier = Modifier.focusRequester(sourcesButtonRequester),
            )
            if (detailsMoreVisible(state.pendingPlay)) {
                TvButton(
                    text = localizedStringResource(StringsR.string.details_more),
                    onClick = onOpenActions,
                    enabled = interactive,
                    modifier = Modifier.focusRequester(moreButtonRequester),
                )
            }
        }
        state.mainProgress?.takeIf { it.isResumable }?.let { p ->
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                WatchBar(fraction = p.fraction, modifier = Modifier.width(240.dp))
                Spacer(Modifier.width(12.dp))
                Text(
                    text = buildString {
                        state.selectedEpisode?.takeIf { state.isSeries }?.let { append(it.localizedCode()).append(" · ") }
                        val left = formatRuntime(((p.remainingMs + 59_999) / 60_000).toInt())
                        append(localizedStringResource(StringsR.string.details_remaining, left))
                    },
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        SourcesStatus(state)
    }
}

@Composable
private fun OverviewDialog(
    title: String,
    tagline: String?,
    overview: String,
    onDismiss: () -> Unit,
) {
    val closeRequester = remember { FocusRequester() }
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        closeRequester.requestFocusWithRetry()
    }
    BackHandler(enabled = true, onBack = onDismiss)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(3f)
            .background(Color.Black.copy(alpha = 0.88f))
            .onBackKey(enabled = true, onBack = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .heightIn(max = 460.dp)
                .clip(AppShapes.Control)
                .background(AppColors.BackgroundRaised)
                .border(1.dp, Color.White.copy(alpha = 0.14f), AppShapes.Control)
                .padding(28.dp)
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup(),
        ) {
            Text(
                text = title,
                color = Color.White,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!tagline.isNullOrBlank() && tagline != overview) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = tagline,
                    color = Grey,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Spacer(Modifier.height(14.dp))
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(scrollState),
            ) {
                Text(
                    text = overview,
                    color = Color.White.copy(alpha = 0.92f),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            Spacer(Modifier.height(20.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                TvButton(
                    text = localizedStringResource(StringsR.string.details_close),
                    onClick = onDismiss,
                    modifier = Modifier
                        .focusRequester(closeRequester)
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionUp -> {
                                    scope.launch { scrollState.animateScrollBy(-120f) }
                                    true
                                }
                                Key.DirectionDown -> {
                                    scope.launch { scrollState.animateScrollBy(120f) }
                                    true
                                }
                                Key.DirectionLeft, Key.DirectionRight -> true
                                else -> false
                            }
                        },
                )
                if (scrollState.canScrollForward || scrollState.canScrollBackward) {
                    Text(
                        text = localizedStringResource(StringsR.string.details_overview_scroll_hint),
                        color = Grey,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailsActions(
    state: DetailsUiState.Content,
    onToggleSeasonWatched: () -> Unit,
    onToggleMovieWatched: () -> Unit,
    onToggleEpisodeWatched: (Episode) -> Unit,
    onToggleMyList: () -> Unit,
    onToggleFollowing: () -> Unit,
    onRate: (TraktRatingTarget) -> Unit,
    onDismiss: () -> Unit,
) {
    val requester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { requester.requestFocus() }
    }
    BottomActionDialog(
        title = state.details.item.title,
        onDismiss = onDismiss,
    ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val episodeAction = episodeWatchedAction(state)
                val seasonLabel = if (state.isSeries) seasonWatchedLabel(state) else null
                // Exactly one card owns the requester: a FocusRequester attached to two nodes throws.
                val primary = Modifier.focusRequester(requester)
                val watchedCardShown = !state.isSeries || episodeAction != null || seasonLabel != null
                if (state.isSeries) {
                    if (episodeAction != null) {
                        DetailsActionCard(
                            text = episodeWatchedLabel(episodeAction.episode, episodeAction.watched),
                            icon = if (episodeAction.watched) AppIcons.Check else LineIcons.Eye,
                            onClick = { onToggleEpisodeWatched(episodeAction.episode) },
                            modifier = primary,
                        )
                    }
                    if (seasonLabel != null) {
                        DetailsActionCard(
                            text = seasonLabel,
                            icon = if (seasonAllWatched(state)) AppIcons.Check else LineIcons.Eye,
                            onClick = onToggleSeasonWatched,
                            modifier = if (episodeAction == null) primary else Modifier,
                        )
                    }
                } else {
                    val watched = state.mainProgress?.isWatched == true
                    DetailsActionCard(
                        text = localizedStringResource(if (watched) StringsR.string.details_watched else StringsR.string.details_mark_watched),
                        icon = if (watched) AppIcons.Check else LineIcons.Eye,
                        onClick = onToggleMovieWatched,
                        modifier = primary,
                    )
                }
                DetailsActionCard(
                    text = if (state.inMyList) localizedStringResource(StringsR.string.details_in_my_list) else localizedStringResource(StringsR.string.details_my_list),
                    icon = if (state.inMyList) AppIcons.Check else AppIcons.Add,
                    onClick = onToggleMyList,
                    modifier = if (watchedCardShown) Modifier else primary,
                )
                if (state.isSeries) {
                    DetailsActionCard(
                        text = if (state.following) localizedStringResource(StringsR.string.details_following) else localizedStringResource(StringsR.string.details_follow),
                        icon = if (state.following) AppIcons.Check else LineIcons.Bookmark,
                        onClick = onToggleFollowing,
                    )
                }
                val item = state.details.item
                val ratings = state.ratings as? TraktRatingsState.Ready
                val overallTarget = if (state.isSeries) {
                    TraktRatingTarget.Show(item.id)
                } else {
                    TraktRatingTarget.Movie(item.id)
                }
                DetailsActionCard(
                    text = ratingTargetLabel(state, overallTarget) + ratingSuffix(ratings?.overallRating),
                    icon = LineIcons.Star,
                    onClick = { onRate(overallTarget) },
                )
                state.selectedEpisode?.takeIf { state.isSeries }?.let { episode ->
                    val target = TraktRatingTarget.Episode(item.id, episode.season, episode.number)
                    DetailsActionCard(
                        text = ratingTargetLabel(state, target) + ratingSuffix(ratings?.episodeRating),
                        icon = LineIcons.Star,
                        onClick = { onRate(target) },
                    )
                }
            }
    }
}

@Composable
private fun DetailsActionCard(
    text: String,
    icon: ImageVector?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) = ActionDockCard(text = text, icon = icon, onClick = onClick, modifier = modifier)

/**
 * Long-press on an episode card opens this modal instead of silently toggling the watched flag: the
 * gesture had no feedback, so an accidental hold could mark or unmark an episode with no way to tell.
 */
@Composable
private fun EpisodeActions(
    state: DetailsUiState.Content,
    episode: Episode,
    onPlay: () -> Unit,
    onToggleWatched: () -> Unit,
    onDismiss: () -> Unit,
) {
    val watched = state.progressOf(episode)?.isWatched == true
    ActionMenuDialog(
        title = listOf(episode.localizedCode(), episode.title).filter { it.isNotBlank() }.joinToString(" · "),
        onDismiss = onDismiss,
        scrimAlpha = 0.88f,
        consumeOpeningKeyRelease = true,
        actions = listOf(
            ActionMenuItem(localizedStringResource(StringsR.string.details_cancel), LineIcons.Close, onDismiss),
            ActionMenuItem(localizedStringResource(StringsR.string.details_episode_play), AppIcons.Play, onPlay),
            ActionMenuItem(
                text = localizedStringResource(
                    if (episodeMenuTogglesToWatched(state, episode)) {
                        StringsR.string.details_episode_mark_watched
                    } else {
                        StringsR.string.details_episode_mark_unwatched
                    },
                ),
                icon = if (watched) AppIcons.Check else LineIcons.Eye,
                onClick = onToggleWatched,
            ),
        ),
    )
}

@Composable
private fun RatingPickerDialog(
    state: DetailsUiState.Content,
    target: TraktRatingTarget,
    ratings: TraktRatingsState,
    onSave: (Int?) -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    val ready = ratings as? TraktRatingsState.Ready
    val currentRating = when (target) {
        is TraktRatingTarget.Episode -> ready?.episodeRating
        else -> ready?.overallRating
    }
    var selected by remember(target) { mutableIntStateOf(currentRating ?: 8) }
    LaunchedEffect(target, currentRating) { selected = currentRating ?: 8 }
    val requester = remember { FocusRequester() }
    LaunchedEffect(ratings) {
        withFrameNanos { }
        runCatching { requester.requestFocus() }
    }
    RatingsDialog(title = ratingTargetLabel(state, target), onDismiss = onDismiss) {
        when (ratings) {
            TraktRatingsState.Idle, TraktRatingsState.Loading -> {
                CircularProgressIndicator(
                    color = AppColors.Accent,
                    modifier = Modifier.align(Alignment.CenterHorizontally).size(36.dp),
                )
            }
            TraktRatingsState.NotConnected -> {
                Text(
                    text = localizedStringResource(StringsR.string.details_trakt_connect_to_rate),
                    color = Grey,
                    style = MaterialTheme.typography.bodyLarge,
                )
                TvButton(
                    text = localizedStringResource(StringsR.string.details_cancel),
                    onClick = onDismiss,
                    modifier = Modifier.focusRequester(requester).align(Alignment.CenterHorizontally),
                )
            }
            is TraktRatingsState.Error -> {
                Text(ratings.message, color = AppColors.Error, style = MaterialTheme.typography.bodyLarge)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) {
                    TvButton(
                        text = localizedStringResource(StringsR.string.details_retry),
                        onClick = onRetry,
                        modifier = Modifier.focusRequester(requester),
                    )
                    TvButton(text = localizedStringResource(StringsR.string.details_cancel), onClick = onDismiss)
                }
            }
            is TraktRatingsState.Ready -> {
                Text(
                    text = localizedStringResource(StringsR.string.details_rating_picker_help),
                    color = Grey,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
                RatingStarsControl(
                    value = selected,
                    enabled = !ratings.saving,
                    onChange = { selected = it },
                    onSave = { onSave(selected) },
                    modifier = Modifier.align(Alignment.CenterHorizontally).focusRequester(requester),
                )
                ratings.error?.let { Text(it, color = AppColors.Error, style = MaterialTheme.typography.bodyMedium) }
                if (ratings.saving) {
                    Text(
                        text = localizedStringResource(StringsR.string.details_rating_saving),
                        color = Grey,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) {
                    if (currentRating != null) {
                        TvButton(
                            text = localizedStringResource(StringsR.string.details_remove_rating),
                            onClick = { onSave(null) },
                            enabled = !ratings.saving,
                        )
                    }
                    TvButton(
                        text = localizedStringResource(StringsR.string.details_cancel),
                        onClick = onDismiss,
                        enabled = !ratings.saving,
                    )
                }
            }
        }
    }
}

@Composable
private fun RatingsDialog(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) = BottomActionDialog(
    title = title,
    onDismiss = onDismiss,
    scrimAlpha = 0.94f,
    content = content,
)

@Composable
private fun RatingStarsControl(
    value: Int,
    enabled: Boolean,
    onChange: (Int) -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                if (!enabled || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> { onChange((value - 1).coerceAtLeast(1)); true }
                    Key.DirectionRight -> { onChange((value + 1).coerceAtMost(10)); true }
                    else -> false
                }
            }
            .clip(AppShapes.Control)
            .background(if (focused) Color.White.copy(alpha = 0.08f) else Color.Transparent)
            .border(1.dp, if (focused) Color.White.copy(alpha = 0.65f) else Color.Transparent, AppShapes.Control)
            .tvClickable(enabled = enabled, onClick = onSave)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (star in 1..10) {
                Icon(
                    imageVector = AppIcons.Star,
                    contentDescription = null,
                    tint = if (star <= value) AppColors.Accent else Color.White.copy(alpha = 0.20f),
                    modifier = Modifier.size(32.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = localizedStringResource(StringsR.string.details_rating_value, value),
            color = if (focused) Color.White else Grey,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        )
    }
}

@Composable
private fun ratingTargetLabel(state: DetailsUiState.Content, target: TraktRatingTarget): String = when (target) {
    is TraktRatingTarget.Movie -> localizedStringResource(StringsR.string.details_rate_movie)
    is TraktRatingTarget.Show -> localizedStringResource(StringsR.string.details_rate_show)
    is TraktRatingTarget.Episode -> {
        val code = state.selectedEpisode
            ?.takeIf { it.season == target.season && it.number == target.episode }
            ?.localizedCode() ?: "S${target.season}E${target.episode}"
        localizedStringResource(StringsR.string.details_rate_episode, code)
    }
}

private fun ratingSuffix(rating: Int?): String = rating?.let { " · $it/10" }.orEmpty()

internal data class EpisodeWatchedAction(val episode: Episode, val watched: Boolean)

/**
 * The episode the dock can mark watched: the one currently selected. [EpisodeWatchedAction.watched] mirrors
 * [WatchProgress.isWatched] so the action reads "watched" or "mark watched" for that single episode.
 */
internal fun episodeWatchedAction(state: DetailsUiState.Content): EpisodeWatchedAction? {
    if (!state.isSeries) return null
    val episode = state.selectedEpisode ?: return null
    return EpisodeWatchedAction(episode, state.progressOf(episode)?.isWatched == true)
}

internal fun seasonAllWatched(state: DetailsUiState.Content): Boolean {
    val episodes = (state.episodes as? EpisodesState.Ready)?.episodes.orEmpty()
    return episodes.isNotEmpty() && episodes.all { state.progressOf(it)?.isWatched == true }
}

/** What the long-press modal's toggle will do: unwatched episodes get marked, watched ones unmarked. */
internal fun episodeMenuTogglesToWatched(state: DetailsUiState.Content, episode: Episode): Boolean =
    state.progressOf(episode)?.isWatched != true

@Composable
private fun episodeWatchedLabel(episode: Episode, watched: Boolean): String = localizedStringResource(
    if (watched) StringsR.string.details_episode_watched else StringsR.string.details_mark_episode_watched,
    episode.localizedCode(),
)

@Composable
private fun seasonWatchedLabel(state: DetailsUiState.Content): String? {
    val season = state.selectedSeason ?: return null
    val episodes = (state.episodes as? EpisodesState.Ready)?.episodes.orEmpty()
    if (episodes.isEmpty()) return null
    return if (seasonAllWatched(state)) {
        localizedStringResource(StringsR.string.details_season_watched, season)
    } else {
        localizedStringResource(StringsR.string.details_mark_season_watched, season)
    }
}

@Composable
private fun MetaRow(details: CatalogDetails, state: DetailsUiState.Content) {
    val item = details.item
    val imdb = (details.imdbRating ?: rememberImdbRating(item, debounceMs = 0L))?.takeIf { it.score > 0f }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (imdb != null) {
            ImdbInlineRating(rating = imdb, showVotes = true)
            Spacer(Modifier.width(14.dp))
        } else {
            item.rating?.takeIf { it > 0f }?.let {
                Text(
                    text = localizedStringResource(StringsR.string.details_rating, (it * 10).toInt()),
                    color = AppColors.Success,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                )
                Spacer(Modifier.width(14.dp))
            }
        }
        item.year?.let {
            Text(it.toString(), color = Color.White, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.width(14.dp))
        }
        val duration = when {
            state.isSeries && details.seasons.isNotEmpty() ->
                if (details.seasons.size == 1) localizedStringResource(StringsR.string.details_1_season) else localizedStringResource(StringsR.string.details_season_count, details.seasons.size)
            else -> details.runtimeMinutes?.let { formatRuntime(it) }
        }
        duration?.let {
            Text(it, color = Color.White, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.width(14.dp))
        }
        details.minimumAge?.let { age ->
            Badge(
                if (age == 0) localizedStringResource(StringsR.string.details_age_all)
                else localizedStringResource(StringsR.string.details_age_minimum, age),
            )
            Spacer(Modifier.width(8.dp))
        }
        (state.sources as? SourcesState.Ready)?.sources?.firstOrNull {
            !state.sourceExclusions.excludes(it) && (!state.spanishOnly || it.advertisesSpanishAudio)
        }?.let { best ->
            Badge(best.quality.label)
            if (best.hdrType != HdrType.SDR) {
                Spacer(Modifier.width(8.dp))
                Badge(best.hdrType.label)
            }
            if (best.is3d) {
                Spacer(Modifier.width(8.dp))
                Badge("3D")
            }
        }
    }
}

@Composable
private fun Badge(text: String) {
    Text(
        text = text,
        color = Color.White,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        modifier = Modifier
            .border(1.dp, Color.White.copy(alpha = 0.6f), AppShapes.Badge)
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

@Composable
private fun SourcesStatus(state: DetailsUiState.Content) {
    state.message?.let {
        Text(it, color = Grey, style = MaterialTheme.typography.bodyMedium)
        return
    }
    if (state.ageBlocked) {
        Text(
            text = state.details.minimumAge
                ?.let { localizedStringResource(StringsR.string.details_age_blocked, it) }
                ?: localizedStringResource(StringsR.string.details_age_blocked_unrated),
            color = AppColors.Warning,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
        )
        return
    }
    when (val s = state.sources) {
        SourcesState.Idle -> Unit
        SourcesState.Loading -> Text(localizedStringResource(StringsR.string.details_finding_sources), color = Grey, style = MaterialTheme.typography.bodyMedium)
        is SourcesState.Error -> Text(s.message, color = Grey, style = MaterialTheme.typography.bodyMedium)
        is SourcesState.Ready -> {
            val sources = state.sourceExclusions.filter(s.sources)
                .filter { !state.spanishOnly || it.advertisesSpanishAudio }
                .distinctBy { it.infoHash.lowercase() }
            val scope = state.selectedEpisode?.takeIf { state.isSeries }?.let { localizedStringResource(StringsR.string.details_for_episode, it.localizedCode()) }.orEmpty()
            when {
                sources.isEmpty() && s.pending.isNotEmpty() -> Text(localizedStringResource(StringsR.string.details_finding_sources), color = Grey, style = MaterialTheme.typography.bodyMedium)
                sources.isEmpty() && state.spanishOnly -> Text(localizedStringResource(StringsR.string.details_no_spanish_sources_available_for_this_profile), color = Grey, style = MaterialTheme.typography.bodyMedium)
                sources.isEmpty() && s.sources.isNotEmpty() && !state.sourceExclusions.isEmpty ->
                    Text(localizedStringResource(StringsR.string.details_no_sources_match_exclusions), color = Grey, style = MaterialTheme.typography.bodyMedium)
                sources.isEmpty() -> Text(localizedStringResource(StringsR.string.details_no_sources_for, scope), color = Grey, style = MaterialTheme.typography.bodyMedium)
                else -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        AppIcons.List,
                        contentDescription = localizedStringResource(StringsR.string.details_sources),
                        tint = Grey,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(sources.size.toString(), color = Grey, style = MaterialTheme.typography.bodyMedium)
                    val cached = sources.count { it.isCached }
                    if (cached > 0) {
                        Spacer(Modifier.width(14.dp))
                        Icon(
                            AppIcons.Bolt,
                            contentDescription = localizedStringResource(StringsR.string.details_cached),
                            tint = Grey,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(cached.toString(), color = Grey, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun SeasonsAndEpisodes(
    state: DetailsUiState.Content,
    interactive: Boolean,
    targetEpisodeKey: String?,
    episodeRequester: FocusRequester,
    onSeason: (Int) -> Unit,
    onEpisode: (Episode) -> Unit,
    onEpisodeLongPress: (Episode) -> Unit,
) {
    val seasons = state.details.seasons
    val loadedEpisodes = (state.episodes as? EpisodesState.Ready)?.episodes.orEmpty()
    val watched = loadedEpisodes.count { state.progressOf(it)?.isWatched == true }
    Column {
        if (seasons.size > 1) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 56.dp),
            ) {
                ProvidePivotScroll(leading = 0.dp) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        items(seasons, key = { it.number }) { season ->
                            SeasonChip(
                                label = localizedStringResource(StringsR.string.details_season_number, season.number),
                                selected = season.number == state.selectedSeason,
                                enabled = interactive,
                                onClick = { onSeason(season.number) },
                            )
                        }
                    }
                }
                if (loadedEpisodes.isNotEmpty()) {
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = localizedStringResource(StringsR.string.details_watched_count_short, watched, loadedEpisodes.size),
                        color = WatchedCountColor,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 56.dp, bottom = 10.dp),
            ) {
                Text(
                    text = localizedStringResource(StringsR.string.details_episodes),
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                )
                if (loadedEpisodes.isNotEmpty()) {
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = localizedStringResource(StringsR.string.details_watched_count_short, watched, loadedEpisodes.size),
                        color = WatchedCountColor,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
        if (loadedEpisodes.isNotEmpty()) {
            Text(
                text = localizedStringResource(StringsR.string.details_hold_ok_for_episode_options),
                color = Color.White.copy(alpha = 0.38f),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(start = 56.dp),
            )
        }
        when (val eps = state.episodes) {
            EpisodesState.Loading -> Text(localizedStringResource(StringsR.string.details_loading_episodes), color = Grey, modifier = Modifier.padding(start = 56.dp))
            is EpisodesState.Error -> Text(eps.message, color = Grey, modifier = Modifier.padding(start = 56.dp))
            is EpisodesState.Ready -> ProvidePivotScroll(leading = 56.dp) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 56.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(eps.episodes, key = { "${it.season}_${it.number}" }) { ep ->
                        val epKey = "${ep.season}_${ep.number}"
                        EpisodeCard(
                            episode = ep,
                            progress = state.progressOf(ep),
                            selected = ep == state.selectedEpisode,
                            loading = ep == state.selectedEpisode && state.pendingPlay,
                            enabled = interactive,
                            onClick = { onEpisode(ep) },
                            onLongClick = { onEpisodeLongPress(ep) },
                            modifier = if (epKey == targetEpisodeKey) Modifier.focusRequester(episodeRequester) else Modifier,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SeasonChip(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    // Same filled style as the other chips: faint, brighter when selected, inverted on focus.
    val bg = when {
        focused -> Color.White
        selected -> Color.White.copy(alpha = 0.22f)
        else -> Color.White.copy(alpha = 0.08f)
    }
    Text(
        text = label,
        color = when {
            focused -> Color.Black
            selected -> Color.White
            else -> Color.White.copy(alpha = 0.75f)
        },
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
        modifier = Modifier
            .onFocusChanged { focused = it.isFocused }
            .clip(AppShapes.Pill)
            .background(bg)
            .tvClickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 7.dp),
    )
}

@Composable
private fun EpisodeCard(
    episode: Episode,
    progress: WatchProgress?,
    selected: Boolean,
    loading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val scale = rememberCardFocusScale(focused)
    val shape = AppShapes.Control
    Column(
        Modifier
            .width(200.dp)
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer {
                val s = scale.value
                scaleX = s
                scaleY = s
            },
    ) {
        Box(
            modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(shape)
                .background(AppColors.Placeholder)
                .then(if (focused) Modifier.border(2.dp, Color.White, shape) else Modifier)
                .focusProperties { canFocus = enabled }
                .onFocusChanged { focused = it.isFocused }
                .then(if (enabled) Modifier.tvClickable(onLongClick = onLongClick, onClick = onClick) else Modifier.tvClickable(enabled = false) {}),
        ) {
            if (episode.stillUrl != null) {
                AsyncImage(
                    model = episode.stillUrl,
                    contentDescription = episode.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.88f),
                        ),
                    )
                    .padding(start = 10.dp, end = 10.dp, top = 22.dp, bottom = 9.dp),
            ) {
                Text(
                    text = "${episode.number}. ${episode.title}",
                    color = if (selected || focused) Color.White else Color.White.copy(alpha = 0.92f),
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (progress?.isWatched == true) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(26.dp)
                        .clip(AppShapes.Pill)
                        .background(Color.Black.copy(alpha = 0.75f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("✓", color = AppColors.Success, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                }
            } else if (progress != null && progress.fraction > 0.01f) {
                WatchBar(
                    fraction = progress.fraction,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                )
            }
            if (focused || loading) {
                Box(
                    Modifier.align(Alignment.Center).size(44.dp).clip(AppShapes.Pill)
                        .background(Color.Black.copy(alpha = 0.6f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (loading) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                    } else {
                        Icon(AppIcons.Play, contentDescription = null, tint = Color.White)
                    }
                }
            }
        }
        val today = remember { NewEpisodes.dateWindow(System.currentTimeMillis()).second }
        val releaseDate = remember(episode.airDate, today, Lang.current) {
            formatEpisodeDate(upcomingEpisodeDate(episode.airDate, today), includeYear = true)
        }
        val remainingMinutes = progress?.takeIf { it.isResumable }?.let { ((it.remainingMs + 59_999) / 60_000).toInt() }
        val remainingLabel = remainingMinutes?.let {
            localizedStringResource(StringsR.string.details_remaining, formatRuntime(it))
        }
        val metadata = remember(remainingLabel, episode.runtimeMinutes, releaseDate) {
            listOfNotNull(
                remainingLabel ?: episode.runtimeMinutes?.let { "$it min" },
                releaseDate.ifBlank { null },
            ).joinToString(" · ")
        }
        if (metadata.isNotEmpty()) {
            Text(metadata, color = Grey, style = MaterialTheme.typography.bodySmall)
        }
    }
}

internal enum class SourceSortOrder(val labelRes: Int) {
    RECOMMENDED(StringsR.string.details_sort_recommended),
    QUALITY_DESC(StringsR.string.details_sort_quality_desc),
    LANGUAGE_ES(StringsR.string.details_sort_language_es),
    SIZE_DESC(StringsR.string.details_sort_size_desc),
    SIZE_ASC(StringsR.string.details_sort_size_asc),
    SEEDS_DESC(StringsR.string.details_sort_seeds);

    fun next(): SourceSortOrder = entries[(ordinal + 1) % entries.size]
}

internal enum class SourceQualityFilter(val quality: Quality?) {
    ALL(null),
    UHD_2160(Quality.UHD_2160),
    QHD_1440(Quality.QHD_1440),
    FHD_1080(Quality.FHD_1080),
    HD_720(Quality.HD_720),
    SD(Quality.SD),
}

internal enum class SourceLanguageFilter {
    ALL,
    SPANISH,
    MULTI,
}

internal fun List<StreamSource>.filterForPanel(
    quality: SourceQualityFilter,
    language: SourceLanguageFilter,
): List<StreamSource> = filter { source ->
    val qualityMatch = quality.quality == null || source.quality == quality.quality
    val languageMatch = when (language) {
        SourceLanguageFilter.ALL -> true
        SourceLanguageFilter.SPANISH -> source.advertisesSpanishAudio || "ES" in source.languages
        SourceLanguageFilter.MULTI -> source.spanishAudioScore == 4 ||
            "MULTI" in source.languages ||
            source.languages.size >= 2 ||
            source.title.contains("dual", ignoreCase = true) ||
            source.title.contains("multi", ignoreCase = true)
    }
    qualityMatch && languageMatch
}

internal fun List<StreamSource>.sortedForPanel(order: SourceSortOrder): List<StreamSource> = when (order) {
    SourceSortOrder.RECOMMENDED -> this
    SourceSortOrder.QUALITY_DESC -> sortedWith(
        compareByDescending<StreamSource> { it.quality.rank }
            .thenByDescending { it.hdrType.rank }
            .thenByDescending { it.sizeBytes },
    )
    SourceSortOrder.LANGUAGE_ES -> sortedWith(
        compareByDescending<StreamSource> { it.spanishAudioScore }
            .thenByDescending { it.quality.rank }
            .thenByDescending { it.sizeBytes },
    )
    SourceSortOrder.SIZE_DESC -> sortedByDescending { it.sizeBytes }
    SourceSortOrder.SIZE_ASC -> sortedWith(compareBy<StreamSource> { it.sizeBytes <= 0L }.thenBy { it.sizeBytes })
    SourceSortOrder.SEEDS_DESC -> sortedWith(
        compareByDescending<StreamSource> { it.seeders ?: -1 }.thenByDescending { it.sizeBytes },
    )
}

@Composable
private fun SourcesPanel(
    state: DetailsUiState.Content,
    onPick: (StreamSource) -> Unit,
    isBlocked: (StreamSource) -> Boolean,
    onMarkBroken: (StreamSource) -> Unit,
) {
    val firstRequester = remember { FocusRequester() }
    val fallbackRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val allSources = (state.sources as? SourcesState.Ready)?.sources.orEmpty()
        .filterNot { it.isMarkedBroken(state.brokenSources) }
    var brokenCandidate by remember { mutableStateOf<StreamSource?>(null) }
    var showAll by remember { mutableStateOf(false) }
    val spanishOnly = state.spanishOnly
    val pending = (state.sources as? SourcesState.Ready)?.pending.orEmpty()
    val unavailable = (state.sources as? SourcesState.Ready)?.unavailable.orEmpty() +
        pending.associateWith { localizedStringResource(StringsR.string.details_searching) }
    val hasHiddenSources = remember(allSources, state.sourceExclusions, spanishOnly) {
        allSources.any { state.sourceExclusions.excludes(it) || (spanishOnly && !it.advertisesSpanishAudio) }
    }
    val eligibleSources = if (showAll) {
        allSources
    } else {
        state.sourceExclusions.filter(allSources).filter { !spanishOnly || it.advertisesSpanishAudio }
    }
    val providers = (eligibleSources.map { it.provider }.filter { it.isNotBlank() } + unavailable.keys).distinct()
    val availableQualities = remember(eligibleSources) {
        listOf(
            SourceQualityFilter.UHD_2160,
            SourceQualityFilter.QHD_1440,
            SourceQualityFilter.FHD_1080,
            SourceQualityFilter.HD_720,
            SourceQualityFilter.SD,
        ).filter { qf -> eligibleSources.any { it.quality == qf.quality } }
    }
    val hasSpanishSources = remember(eligibleSources) {
        eligibleSources.any { it.advertisesSpanishAudio || "ES" in it.languages }
    }
    val hasMultiSources = remember(eligibleSources) {
        eligibleSources.any {
            it.spanishAudioScore == 4 ||
                "MULTI" in it.languages ||
                it.languages.size >= 2 ||
                it.title.contains("dual", ignoreCase = true) ||
                it.title.contains("multi", ignoreCase = true)
        }
    }
    var selectedProvider by remember { mutableStateOf<String?>(null) }
    var qualityFilter by remember { mutableStateOf(SourceQualityFilter.ALL) }
    var languageFilter by remember { mutableStateOf(SourceLanguageFilter.ALL) }
    var sortOrder by remember { mutableStateOf(SourceSortOrder.RECOMMENDED) }
    val activeProvider = selectedProvider?.takeIf { it in providers }
    val activeQuality = qualityFilter.takeIf { it == SourceQualityFilter.ALL || it in availableQualities } ?: SourceQualityFilter.ALL
    val activeLanguage = when (languageFilter) {
        SourceLanguageFilter.SPANISH -> if (hasSpanishSources) SourceLanguageFilter.SPANISH else SourceLanguageFilter.ALL
        SourceLanguageFilter.MULTI -> if (hasMultiSources) SourceLanguageFilter.MULTI else SourceLanguageFilter.ALL
        SourceLanguageFilter.ALL -> SourceLanguageFilter.ALL
    }
    val sources = eligibleSources
        .filter { activeProvider == null || it.provider == activeProvider }
        .filterForPanel(activeQuality, activeLanguage)
    val displayedSources = remember(sources, sortOrder) { sources.sortedForPanel(sortOrder) }
    val visibleUnavailable = unavailable.filterKeys { activeProvider == null || it == activeProvider }
    var initialFocused by remember(activeProvider, activeQuality, activeLanguage, sortOrder) { mutableStateOf(false) }
    LaunchedEffect(providers) {
        if (selectedProvider != null && selectedProvider !in providers) selectedProvider = null
    }
    LaunchedEffect(availableQualities) {
        if (qualityFilter != SourceQualityFilter.ALL && qualityFilter !in availableQualities) {
            qualityFilter = SourceQualityFilter.ALL
        }
    }
    LaunchedEffect(hasSpanishSources, hasMultiSources) {
        if (languageFilter == SourceLanguageFilter.SPANISH && !hasSpanishSources) {
            languageFilter = SourceLanguageFilter.ALL
        } else if (languageFilter == SourceLanguageFilter.MULTI && !hasMultiSources) {
            languageFilter = SourceLanguageFilter.ALL
        }
    }
    LaunchedEffect(activeProvider, activeQuality, activeLanguage, sortOrder, displayedSources.isNotEmpty()) {
        if (displayedSources.isNotEmpty()) {
            if (!initialFocused) {
                initialFocused = true
                listState.scrollToItem(0)
                firstRequester.requestFocusWithRetry()
            }
        } else {
            fallbackRequester.requestFocusWithRetry()
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))) {
        Column(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(520.dp)
                .background(AppColors.BackgroundRaised.copy(alpha = 0.95f))
                .padding(top = 32.dp, start = 24.dp, end = 24.dp)
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = localizedStringResource(StringsR.string.details_choose_a_source),
                    color = Color.White,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.weight(1f),
                )
            }
            state.selectedEpisode?.takeIf { state.isSeries }?.let {
                Text("${it.localizedCode()} · ${it.title}", color = Grey, style = MaterialTheme.typography.bodyMedium)
            }
            if (state.sources is SourcesState.Ready) {
                if (providers.size > 1) {
                    Spacer(Modifier.height(12.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item(key = "all-providers") {
                            SourcePanelChip(
                                text = localizedStringResource(StringsR.string.details_all_providers),
                                highlighted = activeProvider == null,
                                onClick = { selectedProvider = null },
                            )
                        }
                        items(providers, key = { it }) { provider ->
                            SourcePanelChip(
                                text = provider,
                                highlighted = activeProvider == provider,
                                onClick = { selectedProvider = provider },
                            )
                        }
                    }
                }
                if (availableQualities.size > 1 || hasSpanishSources || hasMultiSources) {
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (availableQualities.size > 1) {
                            item(key = "filter-quality-all") {
                                SourcePanelChip(
                                    text = localizedStringResource(StringsR.string.details_filter_all),
                                    highlighted = activeQuality == SourceQualityFilter.ALL,
                                    onClick = { qualityFilter = SourceQualityFilter.ALL },
                                )
                            }
                            items(availableQualities, key = { "filter-quality:${it.name}" }) { qf ->
                                SourcePanelChip(
                                    text = qf.quality?.label.orEmpty(),
                                    highlighted = activeQuality == qf,
                                    onClick = {
                                        qualityFilter = if (activeQuality == qf) SourceQualityFilter.ALL else qf
                                    },
                                )
                            }
                        }
                        if (hasSpanishSources) {
                            item(key = "filter-lang-es") {
                                SourcePanelChip(
                                    text = localizedStringResource(StringsR.string.details_filter_spanish),
                                    highlighted = activeLanguage == SourceLanguageFilter.SPANISH,
                                    onClick = {
                                        languageFilter = if (activeLanguage == SourceLanguageFilter.SPANISH) {
                                            SourceLanguageFilter.ALL
                                        } else {
                                            SourceLanguageFilter.SPANISH
                                        }
                                    },
                                )
                            }
                        }
                        if (hasMultiSources) {
                            item(key = "filter-lang-multi") {
                                SourcePanelChip(
                                    text = localizedStringResource(StringsR.string.details_filter_multi),
                                    highlighted = activeLanguage == SourceLanguageFilter.MULTI,
                                    onClick = {
                                        languageFilter = if (activeLanguage == SourceLanguageFilter.MULTI) {
                                            SourceLanguageFilter.ALL
                                        } else {
                                            SourceLanguageFilter.MULTI
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = localizedStringResource(StringsR.string.details_hold_ok_to_mark_source_broken),
                    color = Grey.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = localizedStringResource(
                            StringsR.string.details_sources_filtered_count,
                            displayedSources.size,
                            allSources.size,
                        ),
                        color = Grey,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    SourcePanelChip(
                        text = localizedStringResource(sortOrder.labelRes),
                        highlighted = sortOrder != SourceSortOrder.RECOMMENDED,
                        onClick = { sortOrder = sortOrder.next() },
                    )
                    if (showAll || hasHiddenSources) {
                        Spacer(Modifier.width(8.dp))
                        ShowAllChip(showAll = showAll, onClick = { showAll = !showAll })
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            when (val s = state.sources) {
                SourcesState.Idle -> Box(
                    Modifier
                        .focusRequester(fallbackRequester)
                        .focusable(),
                ) {
                    Text(localizedStringResource(StringsR.string.details_pick_an_episode_first), color = Grey)
                }
                SourcesState.Loading -> Box(
                    Modifier
                        .focusRequester(fallbackRequester)
                        .focusable(),
                ) {
                    Text(localizedStringResource(StringsR.string.details_finding_sources), color = Grey)
                }
                is SourcesState.Error -> Box(
                    Modifier
                        .focusRequester(fallbackRequester)
                        .focusable(),
                ) {
                    Text(s.message, color = Grey)
                }
                is SourcesState.Ready -> if (displayedSources.isEmpty() && visibleUnavailable.isEmpty()) {
                    Box(
                        Modifier
                            .focusRequester(fallbackRequester)
                            .focusable(),
                    ) {
                        Text(
                            when {
                                spanishOnly -> localizedStringResource(StringsR.string.details_no_spanish_sources_available_for_this_profile)
                                !showAll && allSources.isNotEmpty() && displayedSources.isEmpty() ->
                                    localizedStringResource(StringsR.string.details_no_sources_match_exclusions)
                                else -> localizedStringResource(StringsR.string.details_no_sources)
                            },
                            color = Grey,
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(bottom = 32.dp),
                    ) {
                        itemsIndexed(displayedSources, key = { _, source -> "${source.provider}:${source.id}" }) { index, source ->
                            SourceRow(
                                source = source,
                                blocked = isBlocked(source),
                                onClick = { onPick(source) },
                                onLongClick = { brokenCandidate = source },
                                modifier = if (index == 0) Modifier.focusRequester(firstRequester) else Modifier,
                            )
                        }
                        if (visibleUnavailable.isNotEmpty()) {
                            item(key = "provider-status") {
                                Column(Modifier.padding(top = 8.dp)) {
                                    visibleUnavailable.forEach { (provider, note) ->
                                        Text(
                                            text = "$provider · $note",
                                            color = Grey,
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.padding(vertical = 4.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    brokenCandidate?.let { source ->
        ActionMenuDialog(
            title = source.title,
            onDismiss = { brokenCandidate = null },
            scrimAlpha = 0.88f,
            consumeOpeningKeyRelease = true,
            actions = listOf(
                ActionMenuItem(
                    text = localizedStringResource(StringsR.string.details_cancel),
                    icon = LineIcons.Close,
                    onClick = { brokenCandidate = null },
                ),
                ActionMenuItem(
                    text = localizedStringResource(StringsR.string.details_mark_source_broken),
                    icon = LineIcons.Close,
                    onClick = {
                        onMarkBroken(source)
                        brokenCandidate = null
                    },
                ),
            ),
        )
    }
}

@Composable
private fun ShowAllChip(showAll: Boolean, onClick: () -> Unit) {
    SourcePanelChip(
        text = localizedStringResource(
            if (showAll) StringsR.string.details_hide_excluded else StringsR.string.details_show_all,
        ),
        highlighted = showAll,
        onClick = onClick,
    )
}

@Composable
private fun SourcePanelChip(text: String, highlighted: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Text(
        text = text,
        color = if (focused) Color.Black else Color.White,
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
        modifier = Modifier
            .background(
                when {
                    focused -> Color.White
                    highlighted -> Color.White.copy(alpha = 0.22f)
                    else -> Color.White.copy(alpha = 0.08f)
                },
                AppShapes.Pill,
            )
            .onFocusChanged { focused = it.isFocused }
            .tvClickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    )
}

@Composable
private fun SourceRow(
    source: StreamSource,
    blocked: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .clip(AppShapes.Control)
            .background(if (focused) Color.White else Color.White.copy(alpha = 0.06f))
            .tvClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fg = when {
            focused -> Color.Black
            blocked -> Color.White.copy(alpha = 0.4f)
            else -> Color.White
        }
        val sub = if (focused) Color.Black.copy(alpha = 0.65f) else Color.White.copy(alpha = if (blocked) 0.3f else 0.55f)
        Box(Modifier.width(26.dp)) {
            if (source.isCached) Icon(AppIcons.Bolt, contentDescription = localizedStringResource(StringsR.string.details_in_your_real_debrid), tint = if (focused) CachedFocused else AppColors.Success)
        }
        Column(Modifier.weight(1f)) {
            // Primary line: what the viewer chooses by (format, size, languages).
            // Secondary line: torrent health and the raw release name.
            Row(verticalAlignment = Alignment.CenterVertically) {
                SourceMediaBadges(source, onLightSurface = focused)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = buildString {
                        if (source.sizeBytes > 0) append(formatSize(source.sizeBytes))
                        if (source.languages.isNotEmpty()) {
                            if (isNotEmpty()) append(" · ")
                            append(compactLanguages(source.languages))
                        }
                        if (blocked) {
                            if (isNotEmpty()) append(" · ")
                            append(localizedStringResource(StringsR.string.details_blocked_by_real_debrid))
                        }
                    },
                    color = fg,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = source.seeders?.let { "$it seeds · ${source.title}" } ?: source.title,
                color = sub,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = if (focused) TextOverflow.Clip else TextOverflow.Ellipsis,
                modifier = if (focused) {
                    Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 700, repeatDelayMillis = 1500)
                } else {
                    Modifier
                },
            )
        }
        if (source.provider.isNotBlank()) {
            Text(
                text = source.provider,
                color = sub,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 8.dp).widthIn(max = 110.dp),
            )
        }
    }
}

@Composable
private fun WatchBar(fraction: Float, modifier: Modifier = Modifier) {
    Box(
        modifier
            .height(4.dp)
            .clip(AppShapes.Pill)
            .background(Color.White.copy(alpha = 0.3f)),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .background(AppColors.Accent),
        )
    }
}

private fun formatRuntime(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h == 0 -> "$m min"
        m == 0 -> "$h h"
        else -> "$h h $m min"
    }
}

private fun formatSize(bytes: Long): String {
    val gb = bytes / (1024.0 * 1024.0 * 1024.0)
    return if (gb >= 1) String.format(Locale.US, "%.1f GB", gb) else String.format(Locale.US, "%.0f MB", gb * 1024)
}
