@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package moe.twicestans.anigui.android.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.twicestans.anigui.android.R
import moe.twicestans.anigui.android.data.*

@Composable
internal fun CatalogScreen(
    journal: WatchJournal, onPlay: (List<Episode>, Int) -> Unit, hasBridge: Boolean, onLibrary: () -> Unit,
    onTv: () -> Unit, trending: List<DiscoveryAnime>, trendingBusy: Boolean,
    onDiscovery: (DiscoveryAnime) -> Unit, onSearch: () -> Unit, onList: (WatchStatus?) -> Unit,
    onResume: (WatchTitle) -> Unit, onManage: (WatchTitle) -> Unit
) {
    val titles = journal.titles.values.toList()
    val active = titles.any { it.status == WatchStatus.Watching || it.status == WatchStatus.Paused }
    var bridgePick by rememberSaveable { mutableStateOf<String?>(null) }
    val dashboard: @Composable () -> Unit = {
        WatchDashboard(titles, onList, onSearch, onResume, onManage)
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item(key = "hero") {
            val pick = trending.firstOrNull()
            CatalogHero(pick?.titleForPortuguese()) {
                if (pick != null) onDiscovery(pick) else onSearch()
            }
        }
        item(key = "shortcuts") {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth >= 316.dp && LocalDensity.current.fontScale <= 1.3f) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CatalogShortcut("Acervo", "Meus arquivos", "01", Modifier.weight(1f), onLibrary)
                        CatalogShortcut("Estúdio de TV", "Transmitir por Wi-Fi", "02", Modifier.weight(1f), onTv)
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CatalogShortcut("Acervo", "Meus arquivos", "01", click = onLibrary)
                        CatalogShortcut("Estúdio de TV", "Transmitir por Wi-Fi", "02", click = onTv)
                    }
                }
            }
        }
        if (active) item(key = "diary") { dashboard() }
        item(key = "season") { DiscoveryShelf(trending, trendingBusy, onSearch, onDiscovery) }
        if (!active) item(key = "diary") { dashboard() }
        if (hasBridge) item {
            OptionMenu("Títulos da ponte Rust", catalog.map { it.id to it.title }) { bridgePick = it }
        }
    }
    val bridgeTitle = catalog.find { it.id == bridgePick }
    if (bridgeTitle != null && hasBridge) {
        AlertDialog(onDismissRequest = { bridgePick = null }, title = { Text(bridgeTitle.title) }, text = {
            LazyColumn(Modifier.heightIn(max = 440.dp)) {
                item {
                    if (journal.titles[bridgeTitle.id] == null)
                        TextButton(onClick = { journal.saveLegacy(bridgeTitle) }) { Text("+ Quero assistir") }
                }
                items(bridgeTitle.episodes) { index ->
                    TextButton(onClick = {
                        bridgePick = null
                        onPlay((1..bridgeTitle.episodes).map(bridgeTitle::episode), index)
                    }) { Text("Assistir episódio ${index + 1}") }
                }
            }
        }, confirmButton = { TextButton(onClick = { bridgePick = null }) { Text("Fechar") } })
    }
}

private val heroBase = Color(0xFF241B30)
private val heroAccent = Color(0xFFF7A18A)
private val heroInk = Color(0xFFFFF8F4)

@Composable
private fun CatalogHero(title: String?, onFeatured: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.extraLarge, color = heroBase, contentColor = heroInk) {
        Box(Modifier.fillMaxWidth()) {
            BoxWithConstraints(Modifier.matchParentSize()) {
                Image(
                    painterResource(R.drawable.ani_horizon), contentDescription = null,
                    modifier = Modifier.align(Alignment.CenterEnd).width(minOf(maxWidth, 470.dp)).fillMaxHeight(),
                    contentScale = ContentScale.Crop, alignment = Alignment.CenterEnd
                )
            }
            Box(Modifier.matchParentSize().background(Brush.horizontalGradient(
                0f to heroBase, .44f to heroBase.copy(alpha = .96f), 1f to heroBase.copy(alpha = .18f)
            )))
            Column(Modifier.padding(horizontal = 20.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("LUMETELA  /  PARA VOCÊ", color = heroAccent,
                    style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.5.sp), fontWeight = FontWeight.Bold)
                Text("Sua próxima\nsessão.", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Black)
                Text(if (title == null) "Encontre um anime ou retome a sua lista." else "Em destaque: $title", style = MaterialTheme.typography.bodyMedium)
                Button(
                    onFeatured, colors = ButtonDefaults.buttonColors(containerColor = heroAccent,
                        contentColor = Color(0xFF38202C))
                ) {
                    Icon(Icons.Filled.PlayArrow, null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (title == null) "Buscar anime" else "Ver destaque")
                }
            }
        }
    }
}

@Composable
private fun CatalogShortcut(title: String, subtitle: String, number: String, modifier: Modifier = Modifier, click: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    OutlinedCard(
        onClick = click, modifier = modifier.fillMaxWidth().lumePress(interaction), interactionSource = interaction,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 14.dp, bottomEnd = 26.dp, bottomStart = 14.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = .56f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("$number  /  ATALHO", Modifier.weight(1f), color = MaterialTheme.colorScheme.tertiary,
                    style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, Modifier.size(15.dp),
                    tint = MaterialTheme.colorScheme.tertiary)
            }
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

