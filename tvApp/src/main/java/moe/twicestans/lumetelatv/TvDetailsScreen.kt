package moe.twicestans.lumetelatv

import android.text.Html
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import moe.twicestans.lumetela.preview.Clip
import moe.twicestans.lumetela.preview.openClip
import androidx.compose.ui.platform.LocalContext

@Composable
private fun ScrollableDescription(text: String, modifier: Modifier = Modifier) {
    val scroll = rememberScrollState()
    LaunchedEffect(text) { scroll.scrollTo(0) }
    val scope = rememberCoroutineScope()
    var focused by remember { mutableStateOf(false) }
    Column(modifier.onFocusChanged { focused = it.isFocused }
        .border(2.dp, if (focused) MaterialTheme.colorScheme.secondary else Color.Transparent)
        .padding(4.dp).onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && (event.key == Key.DirectionDown || event.key == Key.DirectionUp)) {
            val delta = if (event.key == Key.DirectionDown) 100f else -100f
            if ((delta > 0 && scroll.value < scroll.maxValue) || (delta < 0 && scroll.value > 0)) {
                scope.launch { scroll.animateScrollTo((scroll.value + delta.toInt()).coerceIn(0, scroll.maxValue)) }
                true
            } else false
        } else false
    }.verticalScroll(scroll).focusable()) {
        Text(text, color = Color.White.copy(alpha = 0.88f), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
internal fun TvTitleDetailsScreen(item: StudioItem, details: StudioTitleDetails?, loading: Boolean, error: String?,
    busy: Boolean, origin: String, session: String, onBack: () -> Unit, onBrowse: () -> Unit) {
    val first = remember(item.id) { FocusRequester() }
    val context = LocalContext.current
    var themeIndex by remember(item.id) { mutableIntStateOf(0) }
    var themeEnabled by remember(item.id) { mutableStateOf(true) }
    val themes = details?.themes.orEmpty()
    val activeTheme = themes.getOrNull(themeIndex)
    val synopsis = remember(details?.description) {
        details?.description?.let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString() }.orEmpty()
    }
    var backgroundAudio by remember(item.id) { mutableStateOf(false) }
    val compatibility = activeTheme?.compatibilityId?.takeIf { origin.isNotBlank() && session.isNotBlank() }?.let { 
        moe.twicestans.lumetela.preview.ThemeCompatibility(origin, session, it)
    }
    val landscape = details?.background?.takeIf { it.isNotBlank() }
    var showArt by remember(item.id) { mutableStateOf(false) }
    var restoreArtFocus by remember(item.id) { mutableStateOf(false) }
    val artButton = remember(item.id) { FocusRequester() }
    if (showArt && landscape != null) {
        TvImmersiveBars()
        val artFocus = remember { FocusRequester() }
        BackHandler { showArt = false }
        LaunchedEffect(Unit) { withFrameNanos { }; artFocus.requestFocus() }
        Box(Modifier.fillMaxSize().background(Color.Black).focusRequester(artFocus)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp) showArt = false
                true
            }.focusable()) {
            TvPoster(landscape, Modifier.matchParentSize(), fit = true, showPlaceholder = false)
        }
        return
    }
    LaunchedEffect(item.id, loading, busy) {
        if (!busy) {
            withFrameNanos { }
            if (restoreArtFocus && landscape != null) artButton.requestFocus() else first.requestFocus()
            restoreArtFocus = false
        }
    }
    BackHandler(onBack = onBack)
    Box(Modifier.fillMaxSize()) {
    details?.background?.takeIf { it.isNotBlank() }?.let { TvPoster(it, Modifier.matchParentSize()) }
    if (themeEnabled && activeTheme != null) TvThemeBackdrop(activeTheme.url, activeTheme.audioUrl, compatibility, backgroundAudio, Modifier.matchParentSize())
    if (activeTheme != null || !details?.background.isNullOrBlank()) {
        val base = MaterialTheme.colorScheme.background
        Box(Modifier.matchParentSize().background(Brush.horizontalGradient(
            0f to base.copy(alpha = 0.96f), 0.60f to base.copy(alpha = 0.82f), 1f to base.copy(alpha = 0.44f))))
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            0f to Color.Transparent, 0.65f to Color.Transparent, 1f to base.copy(alpha = 0.9f))))
    }
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 22.dp)) {
            val posterWidth = minOf(maxWidth * .25f, maxHeight * .64f, 230.dp)
            val synopsisHeight = minOf(124.dp, maxHeight * 0.34f)
            val shape = RoundedCornerShape(16.dp)
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(26.dp),
                verticalAlignment = Alignment.CenterVertically) {
                TvPoster(details?.poster?.ifBlank { item.poster } ?: item.poster,
                    Modifier.width(posterWidth).height(posterWidth * 1.5f).shadow(14.dp, shape).clip(shape), fit = true)
                Column(Modifier.weight(1f).widthIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("FICHA DO TÍTULO", color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.labelMedium)
                    Text(details?.name?.ifBlank { item.name } ?: item.name, color = Color.White,
                        style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(listOf(if (item.kind == "acervo-title") "Acervo" else if (item.kind == "series" || item.detail == "Série") "Série" else "Filme",
                        details?.year?.ifBlank { item.year } ?: item.year).filter { it.isNotBlank() }.joinToString(" • "),
                        color = Color(0xFFC4D0DC), style = MaterialTheme.typography.labelLarge)
                    ScrollableDescription(when {
                        loading -> "Carregando ficha…"
                        synopsis.isNotBlank() -> synopsis
                        else -> "Sinopse indisponível para este título."
                    }, Modifier.widthIn(max = 510.dp).heightIn(max = synopsisHeight))
                    if (!error.isNullOrBlank()) Text(error, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall, maxLines = 2)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TvButton(if (loading) "Carregando…" else if (item.kind == "acervo-title") "Abrir pasta" else if (item.kind == "series" || item.detail == "Série") "Ver episódios" else "Ver versões",
                            if (!loading) Modifier.focusRequester(first) else Modifier, enabled = !busy && !loading, onClick = onBrowse)
                        details?.trailers.orEmpty().forEachIndexed { index, id ->
                            TvButton("Trailer ${index + 1}") { openClip(context, Clip.Trailer("Trailer ${index + 1}", id)) }
                        }
                        if (landscape != null) TvButton("Ver arte", Modifier.focusRequester(artButton)) { restoreArtFocus = true; showArt = true }
                        if (!loading && details?.trailers.isNullOrEmpty()) Text("Trailer indisponível", modifier = Modifier.padding(8.dp), style = MaterialTheme.typography.bodySmall)
                        TvButton("Voltar", if (loading) Modifier.focusRequester(first) else Modifier, onClick = onBack)
                        if (activeTheme != null) {
                            TvButton(if (themeEnabled) "Desligar fundo" else activeTheme.label) { themeEnabled = !themeEnabled }
                            if (themeEnabled) TvButton(if (backgroundAudio) "Silenciar fundo" else "Ativar áudio de fundo") { backgroundAudio = !backgroundAudio }
                            TvButton("▶ ${activeTheme.label}") { openClip(context, Clip.Direct(activeTheme.label, activeTheme.url, activeTheme.audioUrl, compatibility)) }
                            if (themes.size > 1) TvButton("Trocar tema") { themeIndex = (themeIndex + 1) % themes.size; themeEnabled = true }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun TvSourceDetailsScreen(item: StudioItem, busy: Boolean, error: String?, onBack: () -> Unit, onOpen: () -> Unit) {
    val first = remember(item.id) { FocusRequester() }
    LaunchedEffect(item.id, busy) { if (!busy) { withFrameNanos { }; first.requestFocus() } }
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("DETALHES DA VERSÃO", color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.labelMedium)
        Text(item.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text("Tamanho: ${sourceSize(item) ?: "não informado"}", color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.titleMedium)
        Text("Descrição completa · ↑↓ para ler", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
        ScrollableDescription(item.detail.ifBlank { "Descrição indisponível para esta versão." }, Modifier.weight(1f).fillMaxWidth())
        if (!error.isNullOrBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, maxLines = 2)
        Text("Abrir interrompe a conversão atual.", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TvButton("Abrir vídeo", Modifier.focusRequester(first), enabled = !busy, onClick = onOpen)
            TvButton("Voltar", onClick = onBack)
        }
    }
}
