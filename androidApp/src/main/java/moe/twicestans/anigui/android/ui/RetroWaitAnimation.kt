package moe.twicestans.anigui.android.ui

import android.content.res.AssetManager
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.TextButton
import androidx.compose.ui.input.pointer.pointerInput
import java.util.Calendar
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private const val JourneyDir = "retro_journey"
private const val ViewWidth = 308
private const val ViewHeight = 132
private const val PopDir = "pop_journey"
private const val FeaturedDir = "featured_journey"
private val SmokeDay = Color(0xFFDCE4E0)
private val SmokeNight = Color(0xFFAFA5BA)
private val Petal = Color(0xFFF1B3C3)
private val Leaf = Color(0xFFD5BD7D)

private data class JourneyScene(
    val name: String,
    val terrain: String,
    val water: Boolean,
    val train: Boolean,
    val companion: String?,
    val chimneys: List<IntOffset>,
)

private fun AssetManager.journeyCatalog(): List<JourneyScene> {
    val source = open("$JourneyDir/scenes.json").bufferedReader().use { it.readText() }
    val scenes = JSONObject(source).getJSONArray("scenes")
    check(scenes.length() == RetroOriginalSceneCount)
    val original = List(scenes.length()) { index ->
        val entry = scenes.getJSONObject(index)
        val chimneys = entry.getJSONArray("chimneys")
        JourneyScene(entry.getString("name"), entry.getString("terrain"),
            entry.getBoolean("water"), entry.getBoolean("train"),
            entry.optString("companion").takeUnless { it.isEmpty() || it == "null" },
            List(chimneys.length()) { point ->
                val xy = chimneys.getJSONArray(point)
                IntOffset(xy.getInt(0), xy.getInt(1))
            })
    }
    val featured = JSONObject(open("$FeaturedDir/scenes.json").bufferedReader().use { it.readText() })
        .getJSONArray("scenes")
    check(featured.length() == RetroFeaturedSceneCount)
    val highlights = List(featured.length()) { index ->
        val entry = featured.getJSONObject(index)
        JourneyScene(entry.getString("name"), entry.getString("terrain"), entry.getBoolean("water"),
            false, null, emptyList())
    }
    val extra = JSONObject(open("$PopDir/scenes.json").bufferedReader().use { it.readText() })
        .getJSONArray("scenes")
    check(extra.length() == RetroSceneCount - RetroPopStart)
    return original + highlights + List(extra.length()) { index ->
        val entry = extra.getJSONObject(index)
        val terrain = entry.getString("terrain")
        val chimneys = entry.getJSONArray("chimneys")
        JourneyScene("${entry.getString("name")} · ${entry.getInt("variant")}", terrain,
            terrain in setOf("lake", "coast", "swamp"), false, null,
            List(chimneys.length()) { point ->
                val xy = chimneys.getJSONArray(point)
                IntOffset(xy.getInt(0), xy.getInt(1))
            })
    }
}

private fun AssetManager.journeyImage(name: String): ImageBitmap =
    open("$JourneyDir/$name.png").use { stream -> checkNotNull(BitmapFactory.decodeStream(stream)).asImageBitmap() }

private data class JourneyLayers(val far: ImageBitmap, val middle: ImageBitmap, val foreground: ImageBitmap)

private fun AssetManager.journeyLayers(index: Int, suffix: String): JourneyLayers {
    if (index >= RetroOriginalSceneCount) {
        val featured = index < RetroPopStart
        val dir = if (featured) FeaturedDir else PopDir
        val prefix = if (featured) (index - RetroOriginalSceneCount).toString()
            else (index - RetroPopStart).toString().padStart(4, '0')
        fun image(part: String) = open("$dir/${prefix}_$part.png").use { stream ->
            checkNotNull(BitmapFactory.decodeStream(stream)).asImageBitmap()
        }
        return JourneyLayers(image("far"), image("mid"), image("front"))
    }
    val prefix = "${index.toString().padStart(2, '0')}_$suffix"
    return JourneyLayers(journeyImage("${prefix}_far"), journeyImage("${prefix}_mid"), journeyImage("${prefix}_front"))
}

private fun DrawScope.tiled(image: ImageBitmap, shift: Float, alpha: Float = 1f, filter: ColorFilter? = null) {
    if (alpha <= 0f) return
    val mirrored = image.width == RetroTileWidth / 2
    val width = if (mirrored) image.width * 2 else image.width
    val left = -(shift % width).roundToInt()
    for (x in listOf(left, left + width)) {
        sprite(image, x, 0, alpha, filter)
        if (mirrored) {
            scale(scaleX = -1f, scaleY = 1f, pivot = Offset((x + image.width).toFloat(), 0f)) {
                sprite(image, x, 0, alpha, filter)
            }
        }
    }
}

private fun DrawScope.sprite(image: ImageBitmap, x: Int, y: Int, alpha: Float = 1f, filter: ColorFilter? = null) {
    drawImage(image, srcSize = IntSize(image.width, image.height), dstOffset = IntOffset(x, y),
        dstSize = IntSize(image.width, image.height), alpha = alpha, colorFilter = filter,
        filterQuality = FilterQuality.None)
}

private fun DrawScope.pixel(x: Int, y: Int, w: Int, h: Int, color: Color) =
    drawRect(color, Offset(x.toFloat(), y.toFloat()), Size(w.toFloat(), h.toFloat()))

private fun DrawScope.shadow(x: Int, width: Int, dark: Boolean) =
    drawOval(Color.Black.copy(alpha = if (dark) .34f else .22f),
        Offset(x.toFloat(), RetroGroundY.toFloat()), Size(width.toFloat(), 4f))

private fun DrawScope.ambient(scene: JourneyScene, time: Long, alpha: Float, dark: Boolean, middleShift: Float) {
    if (alpha <= 0f) return
    for ((index, origin) in scene.chimneys.withIndex()) {
        // The second half of the tile is mirrored, including chimney positions.
        for (worldX in listOf(origin.x, RetroTileWidth - 1 - origin.x)) {
            val chimneyX = ((worldX - middleShift % RetroTileWidth + RetroTileWidth) % RetroTileWidth).roundToInt()
            for (tileX in listOf(chimneyX, chimneyX - RetroTileWidth)) {
                if (tileX < -40 || tileX > ViewWidth + 20) continue
                for (i in 0..4) {
                    val age = ((time + i * 960 + index * 240) % 4_800L).toFloat() / 4_800
                    val x = tileX + (age * 18 + sin(age * 6f) * 3).roundToInt()
                    val y = origin.y - (age * 27).roundToInt()
                    val size = 2 + (age * 5).roundToInt()
                    val smoke = (if (dark) SmokeNight else SmokeDay).copy(alpha = (1f - age) * .65f * alpha)
                    pixel(x, y, size, 2, smoke)
                    pixel(x + 1, y - 1, (size - 1).coerceAtLeast(1), 1, smoke)
                }
            }
        }
    }
    if (scene.water) {
        for (i in 0..9) {
            val phase = ((time + i * 720) % 4_800L).toFloat() / 4_800
            val shimmer = sin(phase * PI).toFloat()
            pixel((i * 37 + (phase * 11).toInt()) % ViewWidth, 84 + i * 7 % 24,
                2 + (shimmer * 8).toInt(), 1,
                Color(0xFFFBE5B7).copy(alpha = shimmer * .58f * alpha))
        }
    }
    if (scene.terrain == "forest" || scene.terrain == "meadow" || scene.terrain == "snow" || scene.terrain == "lake") {
        val color = when (scene.terrain) {
            "snow" -> Color(0xFFF2F0E4)
            "forest" -> Leaf
            else -> Petal
        }
        for (i in 0..7) {
            val age = ((time + i * 960) % 8_000L).toFloat() / 8_000
            val x = (i * 49 + (age * 45 + sin(age * 11f) * 8).roundToInt() + ViewWidth) % ViewWidth
            val y = 12 + (age * 100).roundToInt()
            val opacity = sin(age * PI).toFloat() * alpha
            pixel(x, y, if ((time / 200 + i) % 2 == 0L) 2 else 1, 1,
                color.copy(alpha = opacity))
        }
    }
}

private fun sceneLight(terrain: String, dark: Boolean): Color = when (terrain) {
    "city" -> if (dark) Color(0x555B405F) else Color(0x3382A8BD)
    "lake", "coast" -> Color(0x2D3D90A8)
    "forest", "meadow" -> Color(0x2289AB72)
    "desert" -> Color(0x3AD79870)
    else -> Color(0x208796AF)
}

private fun DrawScope.drawChunkLayer(image: ImageBitmap, chunk: JourneyChunk, top: Float, filter: ColorFilter?) {
    val left = chunk.x.roundToInt()
    val right = (chunk.x + chunk.width).roundToInt()
    if (left >= ViewWidth || right <= 0) return
    clipRect(left = left.toFloat(), right = right.toFloat()) {
        translate(left = left.toFloat(), top = top) {
            val mirrored = image.width == RetroTileWidth / 2
            val copyWidth = if (mirrored) RetroTileWidth else image.width
            var x = ((-left).coerceAtLeast(0) / copyWidth) * copyWidth
            while (left + x < minOf(right, ViewWidth)) {
                sprite(image, x, 0, filter = filter)
                if (mirrored) scale(-1f, 1f, pivot = Offset((x + image.width).toFloat(), 0f)) {
                    sprite(image, x, 0, filter = filter)
                }
                x += copyWidth
            }
        }
    }
}

/** Common paving and guide posts span 60 logical pixels on each side. */
private fun DrawScope.stitchGround(edge: Float, dark: Boolean) {
    if (edge !in -JourneyStitchWidth..(ViewWidth + JourneyStitchWidth)) return
    val base = if (dark) Color(0xFF4F465B) else Color(0xFF9B7A68)
    val top = if (dark) Color(0xFFB6A08A) else Color(0xFFE2C29A)
    val x = edge.roundToInt()
    for (i in -60 until 60 step 2) {
        val coverage = (1f - kotlin.math.abs(i) / JourneyStitchWidth).coerceIn(0f, 1f)
        pixel(x + i, RetroGroundY, 2, 6, base.copy(alpha = coverage))
        if (i % 7 != 0) pixel(x + i, RetroGroundY, 2, 1, top.copy(alpha = coverage))
        if (i % 9 == 0) pixel(x + i, 129, 2, 1, top.copy(alpha = coverage * .65f))
    }
    for (post in listOf(x - 19, x + 19)) {
        pixel(post, 117, 2, 10, base)
        pixel(post - 1, 116, 4, 2, top)
    }
}

/** Static backgrounds, independent sprites and frame effects; no media playback. */
@Composable
internal fun RetroWaitAnimation(
    animate: Boolean = true,
    elapsedState: MutableLongState? = null,
    modifier: Modifier = Modifier,
    showCaption: Boolean = true,
    randomize: Boolean = true,
    controller: RetroJourneyController? = null,
    downloadProgress: Float? = null,
    lighting: JourneyLighting = JourneyLighting.APP,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val assets = LocalContext.current.assets
    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    val dark = lighting.isDark(LocalAniDark.current)
    val scenes = remember(assets) { assets.journeyCatalog() }
    val walkerSheet = remember(assets) {
        assets.open("journey_cast/chihiro_actions.png").use { checkNotNull(BitmapFactory.decodeStream(it)).asImageBitmap() }
    }
    val gaitSheets = remember(assets) {
        JourneyGait.entries.associateWith { gait ->
            assets.open("journey_cast/chihiro_preview_${gait.name.lowercase()}.png").use {
                checkNotNull(BitmapFactory.decodeStream(it)).asImageBitmap()
            }
        }
    }
    val train = remember(assets) { assets.journeyImage("lume_retro_train") }
    val cast = remember(assets) { assets.journeyCast() }
    var resumed by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    val internalElapsed = remember { mutableLongStateOf(0L) }
    var elapsed by (elapsedState ?: internalElapsed)
    val order = remember(randomize) {
        if (randomize) {
            val random = Random(Random.nextInt())
            val highlights = (RetroOriginalSceneCount until RetroPopStart).shuffled(random)
            highlights + retroJourneyOrder(random.nextInt()).filter { it !in highlights }.take(500 - highlights.size)
        }
        else (0 until RetroSceneCount).toList()
    }
    val journey = controller ?: remember(order) {
        RetroJourneyController(Random.nextInt(), sceneCount = order.size).apply {
            if (hour in 17..19) requestWeather(JourneyWeather.SUNSET)
        }
    }
    val vehicleSprites = remember(assets) {
        fun load(name: String) = assets.open("journey_vehicles/$name.png").use {
            checkNotNull(BitmapFactory.decodeStream(it)).asImageBitmap()
        }
        JourneyVehicleSprites(load("bus"), load("car"), load("train"), load("shelter"),
            load("station"), load("catbus"), load("rival"))
    }
    var catbus by remember(journey) { mutableStateOf(false) }
    var touchAt by remember { mutableLongStateOf(-10_000) }
    var skyTouch by remember { mutableStateOf(false) }
    var radioEnabled by remember { mutableStateOf(false) }
    var frame by remember(journey) { mutableStateOf(journey.snapshot()) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ -> resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(resumed, animate, journey, order, dark, downloadProgress == 1f) {
        if (resumed && animate) {
            val clock = JourneyFrameClock()
            while (true) {
                val steps = withFrameNanos(clock::steps)
                if (steps == 0) continue
                if (elapsed != journey.worldMs) journey.seek(elapsed)
                var nextFrame = frame
                repeat(steps) {
                    val route = retroLandscape(journey.worldMs)
                    val scene = scenes[order[route.current]]
                    val previous = nextFrame.player.vehicle
                    nextFrame = journey.advance(JourneyFrameMs, scene.water && journeyChunkPosition(journey.worldMs) < .55f, arrived = downloadProgress == 1f)
                    if (nextFrame.player.vehicle != previous) {
                        catbus = nextFrame.player.vehicle == JourneyVehicle.BUS && dark &&
                            nextFrame.weather.rain > .15f && Random.nextBoolean()
                    }
                }
                frame = nextFrame
                elapsed = nextFrame.worldMs
            }
        }
    }
    val ctx = LocalContext.current
    JourneyRadio(ctx, radioEnabled && resumed && animate, { frame })
    val landscape by remember { derivedStateOf { retroLandscape(elapsed).current } }
    val currentIndex = order[landscape]
    val chunkIds = remember(landscape, order) { journeyChunkIds(landscape, order) }
    val next = chunkIds[2]
    val suffix = if (dark) "night" else "day"
    val sky = remember(assets, suffix) { assets.journeyImage("sky_$suffix") }
    val featuredSky = remember(assets) {
        assets.open("$FeaturedDir/sky.png").use { checkNotNull(BitmapFactory.decodeStream(it)).asImageBitmap() }
    }
    val activeChunks = chunkIds.map { index ->
        key(index, suffix) { remember(assets) { assets.journeyLayers(index, suffix) } }
    }
    val currentScene = scenes[currentIndex]
    val nextScene = scenes[next]

    Surface(
        modifier = modifier.fillMaxWidth().semantics {
            contentDescription = "Uma viajante percorre paisagens em pixel art."
        },
        shape = RoundedCornerShape(16.dp),
        color = if (dark) Color(0xFF252341) else Color(0xFFF1E1CA),
        contentColor = if (dark) Color(0xFFFFD1B7) else Color(0xFF573C47),
    ) {
        Column {
            Canvas(Modifier.fillMaxWidth().aspectRatio(ViewWidth.toFloat() / ViewHeight).clipToBounds()
                .pointerInput(animate) {
                    detectTapGestures { at ->
                        val x = at.x * ViewWidth / size.width
                        val y = at.y * ViewHeight / size.height
                        if (animate && (y < 85 || (x in (RetroWalkerX - 5f)..(RetroWalkerX + 22f) && y >= 96))) {
                            skyTouch = y < 85
                            touchAt = frame.weather.clockMs
                        }
                    }
                }) {
                val time = elapsed
                scale(size.width / ViewWidth, size.height / ViewHeight, pivot = Offset.Zero) {
                    val shake = if (frame.weather.lightning > 0f && frame.player.speed > 0.0)
                        if ((frame.weather.clockMs / 45) % 2 == 0L) 1f else -1f else 0f
                    translate(left = shake) {
                    val offsets = retroParallax(frame.scrollMs)
                    val chunks = journeyChunks(time, chunkIds)
                    val skyMix = journeyChunkPosition(time)
                    val currentFeatured = currentIndex in RetroOriginalSceneCount until RetroPopStart
                    val nextFeatured = next in RetroOriginalSceneCount until RetroPopStart
                    tiled(sky, offsets.sky)
                    val featureAmount = (if (currentFeatured) 1f - skyMix else 0f) + (if (nextFeatured) skyMix else 0f)
                    if (dark) tiled(featuredSky, offsets.sky, featureAmount * .55f, JourneyNightPalette)
                    val light = lerp(sceneLight(currentScene.terrain, dark), sceneLight(nextScene.terrain, dark), skyMix)
                    drawRect(light, size = Size(ViewWidth.toFloat(), ViewHeight.toFloat()))
                    for (index in chunks.indices) {
                        val sceneId = chunks[index].sceneId
                        drawChunkLayer(activeChunks[index].far, chunks[index].projected(JourneyFarDepth),
                            retroGroundOffset(sceneId), if (dark && sceneId >= RetroOriginalSceneCount) JourneyNightPalette else null)
                    }
                    for (index in chunks.indices) {
                        val layout = chunks[index].projected(JourneyMiddleDepth)
                        val sceneId = chunks[index].sceneId
                        val scene = scenes[sceneId]
                        val top = retroGroundOffset(sceneId)
                        drawChunkLayer(activeChunks[index].middle, layout, top,
                            if (dark && sceneId >= RetroOriginalSceneCount) JourneyNightPalette else null)
                        if (layout.x < ViewWidth && layout.x + layout.width > 0) {
                            clipRect(left = layout.x, right = layout.x + layout.width) {
                                translate(left = layout.x, top = top) {
                                    if (scene.train) sprite(train, retroTrainX(time).roundToInt(), 74)
                                    ambient(scene, frame.weather.clockMs, 1f, dark, 0f)
                                }
                            }
                        }
                    }
                    for (index in chunks.indices) {
                        val chunk = chunks[index]
                        val sceneId = chunk.sceneId
                        drawChunkLayer(activeChunks[index].foreground, chunk, retroGroundOffset(sceneId),
                            if (dark && sceneId >= RetroOriginalSceneCount) JourneyNightPalette else null)
                    }
                    chunks.drop(1).forEach { stitchGround(it.x, dark) }
                    for (chunk in chunks) {
                        val scene = scenes[chunk.sceneId]
                        drawLivingScenery(chunk, scene.terrain, scene.water, frame.weather.clockMs, frame.weather.rain, dark)
                    }
                    val arrived = downloadProgress == 1f
                    if (!arrived) {
                        drawTrainWater(frame, dark)
                        drawRideGroundMotion(frame, offsets.foreground)
                        drawJourneyVehicle(frame, vehicleSprites, catbus, cast, dark)
                    }
                    val bench = busBenchPose(frame.player)
                    val arriving = arrived
                    val touchAge = frame.weather.clockMs - touchAt
                    val hop = if (!skyTouch && touchAge in 0..500 && frame.player.walking)
                        (sin(touchAge / 500.0 * PI) * 5).roundToInt() else 0
                    if (arriving) sprite(vehicleSprites.station, RetroWalkerX - 12, 81)
                    val actor = journeyActorPose(frame.player, frame.walkPose)
                    val x = actor.x
                    if (frame.player.onFoot || arriving) {
                        if (!actor.seated) shadow(x + 2, 15, dark)
                        if (frame.player.phase == PlayerPhase.WALKING && !arriving) {
                            val pose = frame.gait.frame
                            drawImage(gaitSheets.getValue(frame.gait.gait),
                                srcOffset = IntOffset((pose % 16) * 35, (pose / 16) * 35),
                                srcSize = IntSize(35, 35),
                                dstOffset = IntOffset(RetroWalkerX - 15, 96 - hop),
                                dstSize = IntSize(35, 35), colorFilter = if (dark) JourneyNightActors else null, filterQuality = FilterQuality.None)
                        } else {
                            drawImage(walkerSheet,
                                srcOffset = IntOffset(actor.frame * JourneyActorWidth, actor.strip * JourneyActorHeight),
                                srcSize = IntSize(JourneyActorWidth, JourneyActorHeight),
                                dstOffset = IntOffset(x, RetroGroundY + 1 - JourneyActorHeight - hop),
                                dstSize = IntSize(JourneyActorWidth, JourneyActorHeight),
                                colorFilter = if (dark) JourneyNightActors else null, filterQuality = FilterQuality.None)
                        }
                        if (arriving) {
                            val arm = ((frame.weather.clockMs / 160) % 3).toInt()
                            pixel(x + 13, RetroWalkerY + 11 - arm, 3, 2, Color(0xFFF1BE97))
                            pixel(x + 15, RetroWalkerY + 9 - arm, 1, 3, Color(0xFFF1BE97))
                        }
                    }
                    if (frame.player.onFoot || arriving) drawJourneyParty(frame, cast, x, bench)
                    if (dark && currentScene.terrain == "forest") {
                        for (i in 0..5) {
                            val px = (235 + i * 12 - (offsets.middle.roundToInt() % 33))
                            val py = 104 + (i % 3) * 5
                            val bob = (frame.weather.clockMs / 240 + i).toInt() % 3
                            pixel(px, py - bob, 4, 4, Color(0xFFF3E9D9))
                            pixel(px + 1, py + 1 - bob, 1, 1, Color(0xFF41424E))
                        }
                    }
                    if (touchAge in 0..650) {
                        if (skyTouch) {
                            val px = 225 + (touchAge / 14).toInt()
                            val py = 20 + (touchAge / 30).toInt()
                            for (i in 0..7) pixel(px - i, py - i / 2, 1, 1,
                                Color(0xFFFFEABE).copy(alpha = 1f - i / 9f))
                        } else if (frame.player.onFoot) {
                            pixel(x - 30, 124, 3, 2, Color(0xFFFFD680))
                        }
                    }
                    if (!arriving) drawTrainForeground(frame, dark)
                    drawWeatherTint(frame.weather)
                    drawRain(frame.weather)
                    if (frame.player.onFoot) drawUmbrella(frame.weather.umbrella, x)
                    downloadProgress?.let { progress ->
                        // The path marker represents bytes, independently of scenic motion.
                        pixel(0, 130, ViewWidth, 2, Color(0xCC211C2D))
                        val traveled = (progress.coerceIn(0f, 1f) * ViewWidth).roundToInt()
                        pixel(0, 130, traveled, 2, Color(0xFFF5BD83))
                        drawImage(walkerSheet, srcOffset = IntOffset(frame.walkPose * JourneyActorWidth, 0),
                            srcSize = IntSize(JourneyActorWidth, JourneyActorHeight), dstOffset = IntOffset(traveled.coerceIn(0, ViewWidth - 6), 119),
                            dstSize = IntSize(6, 10), filterQuality = FilterQuality.None)
                    }
                    }
                }
            }
            if (showCaption) Row(Modifier.fillMaxWidth().padding(start = 12.dp), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                val progressLabel = downloadProgress?.let {
                    if (it == 1f) " · Download concluído" else " · ${(it * 100).toInt()}%"
                }.orEmpty()
                Text("LUME // ${currentScene.name}$progressLabel", Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold)
                TextButton(onClick = { radioEnabled = !radioEnabled }, enabled = animate) {
                    Text(if (radioEnabled) "♫ Rádio ligada" else "♫ Rádio")
                }
            }
        }
    }
}
