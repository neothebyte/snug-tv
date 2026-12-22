package tv.livingroom.watch

import android.content.Intent
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import android.speech.RecognizerIntent
import coil.request.ImageRequest
import coil.imageLoader
import tv.livingroom.ui.FocusScale
import tv.livingroom.ui.Motion
import tv.livingroom.ui.drawFocusGlow
import tv.livingroom.ui.rememberBlurHashPainter
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import kotlin.math.roundToInt
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager

private val ContentStart = SafeX

@Composable
fun WatchApp(vm: AppModel) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        vm.refresh()
    }
    val play: (String, Boolean) -> Unit = { id, fromStart ->
        // The artwork and name the player shows while it starts. Same picture as the backdrop
        // behind Home and the detail page, so it's usually already loaded.
        val item = vm.movieFor(id)
        launcher.launch(
            Intent(context, PlayerActivity::class.java)
                .putExtra(PlayerActivity.EXTRA_ID, id)
                .putExtra(PlayerActivity.EXTRA_FROM_START, fromStart)
                .putExtra(PlayerActivity.EXTRA_LIBRARY_EMPTY, vm.libraryEmpty)
                .putExtra(PlayerActivity.EXTRA_ART, item?.let { vm.api.backdropUrl(it, 1280) })
                .putExtra(PlayerActivity.EXTRA_HEADLINE, item?.name)
        )
    }
    val api = vm.api
    val screen = vm.screen
    val backdropMovie = when (screen) {
        // While browsing the rows Home sits on plain dark ink: a photo there meant decoding and
        // cross-fading a full-screen picture on every move, which the TV box's GPU can't keep up with.
        Screen.Home -> if (vm.homeInRows) null else vm.featured()
        is Screen.Detail -> vm.movieFor(screen.id)
        is Screen.Series -> vm.shows[screen.id]?.series
        else -> null
    }
    // 1280 wide is plenty under the dark gradients, and less than half the pixels of 1920 to decode and upload.
    val shot = backdropMovie?.let { api.backdropUrl(it, 1280) }
    // Pictures the viewer is likely to open next, fetched while they're still deciding.
    LaunchedEffect(vm.prefetchUrls) {
        vm.prefetchUrls.forEach { url -> context.imageLoader.enqueue(ImageRequest.Builder(context).data(url).build()) }
    }
    // No colour of its own: FullBackdrop already paints every pixel, and each extra full-screen
    // layer costs the TV box's graphics chip a whole screen of work every frame.
    Box(Modifier.fillMaxSize()) {
        FullBackdrop(shot, strong = screen is Screen.Detail || screen is Screen.Series || (screen == Screen.Home && vm.homeInRows), hash = backdropMovie?.backdropHash)
        if (screen is Screen.Login) {
            LoginScreen(vm)
            return@Box
        }
        BackHandler(enabled = vm.canBack) { vm.back() }
        if (vm.driveMode && !vm.driveStatus.access) DriveAccessDialog(vm)
        var railFocused by remember { mutableStateOf(false) }
        val scrim by animateFloatAsState(if (railFocused) 1f else 0f, Motion.fade(), label = "scrim")
        Box(
            Modifier
                .fillMaxSize()
                .padding(start = ContentStart, end = SafeX)
                .onFocusChanged { vm.contentFocused = it.hasFocus }
                .focusGroup()
        ) {
            when (screen) {
                Screen.Home -> HomeScreen(vm, play)
                Screen.Search -> SearchScreen(vm)
                Screen.Movies -> GridScreen(vm, "Movies", tools = true)
                Screen.Shows -> GridScreen(vm, "TV shows", tools = true, noun = "show")
                is Screen.Series -> SeriesScreen(vm, screen, play)
                is Screen.Genre -> GridScreen(vm, screen.name)
                is Screen.Person -> GridScreen(vm, screen.name, kicker = screen.role.ifBlank { "Credits" })
                Screen.Genres -> GenresScreen(vm)
                is Screen.Detail -> DetailScreen(vm, screen.id, play)
                Screen.Settings -> SettingsScreen(vm)
                Screen.Login -> Unit
            }
        }
        if (scrim > 0f) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = scrim }.background(Color(0x9E07080C)))
        }
        Rail(vm, onFocus = { railFocused = it })
        if (vm.message.isNotBlank() && screen !is Screen.Detail && screen !is Screen.Series) {
            Text(
                vm.message,
                style = TvType.body,
                color = Cream,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = SafeY)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Glass)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
        Screensaver(vm)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Rail(vm: AppModel, onFocus: (Boolean) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    // Closed, the menu takes no room and draws nothing: a thin, invisible strip at the left edge
    // that Left reaches from the content. Open, it is a dark panel over the page.
    val width by animateDpAsState(if (expanded) RailExpanded else RailCollapsed, Motion.slide(), label = "rail")
    val shown by animateFloatAsState(if (expanded) 1f else 0f, Motion.fade(), label = "railFade")
    val section = vm.section()
    // Back closes the open menu and nothing else, as Right does.
    val focusManager = LocalFocusManager.current
    BackHandler(enabled = expanded) { focusManager.moveFocus(FocusDirection.Right) }
    val entries = listOfNotNull(
        Triple(Screen.Search, "Search", R.drawable.ic_search),
        Triple(Screen.Home, "Home", R.drawable.ic_home),
        Triple(Screen.Movies, "Movies", R.drawable.ic_movies),
        // The drive only has films.
        if (vm.driveMode) null else Triple(Screen.Shows, "TV shows", R.drawable.ic_tv),
        Triple(Screen.Genres, "Genres", R.drawable.ic_genres),
        Triple(Screen.Settings, "Settings", R.drawable.ic_settings)
    )
    val requesters = remember(entries.size) { entries.map { FocusRequester() } }
    val selectedIndex = entries.indexOfFirst { it.first == section }.coerceAtLeast(1)
    Column(
        Modifier
            .padding(start = if (expanded) 16.dp else 0.dp, top = 16.dp, bottom = 16.dp)
            .width(width)
            .fillMaxHeight()
            .graphicsLayer { alpha = shown }
            .onFocusChanged {
                expanded = it.hasFocus
                onFocus(it.hasFocus)
            }
            .focusProperties { enter = { requesters[selectedIndex] } }
            .focusGroup()
            .clip(RoundedCornerShape(24.dp))
            // Solid, so the Home button underneath doesn't show through the menu's title.
            .background(Color(0xFF181A21))
            .border(1.dp, Line, RoundedCornerShape(24.dp))
            .padding(horizontal = if (expanded) 10.dp else 0.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (expanded) {
            Text(
                if (vm.driveMode) "Snug · Drive" else "Snug",
                style = TvType.kicker,
                modifier = Modifier.padding(start = 12.dp, bottom = 14.dp)
            )
        }
        entries.forEachIndexed { index, (target, label, icon) ->
            if (target == Screen.Settings) Spacer(Modifier.weight(1f))
            RailItem(label, icon, section == target, expanded, requesters[index]) {
                // Already there: nothing on the page would change, so close the menu instead of seeming stuck.
                if (vm.screen == target) focusManager.moveFocus(FocusDirection.Right) else vm.go(target)
            }
        }
    }
}

@Composable
private fun rememberRestore(vm: AppModel): String? {
    return remember(vm.screen.key) { vm.restoreKey.also { vm.restoreKey = null } }
}

@Composable
private fun DefaultFocus(vm: AppModel, restore: String?, requester: FocusRequester, ready: Boolean = true) {
    // Screens filled by the server wait for their first page before taking focus.
    LaunchedEffect(vm.screen.key, ready) {
        if (!ready) return@LaunchedEffect
        if (restore != null) {
            delay(400)
            if (vm.contentFocused) return@LaunchedEffect
        } else {
            delay(60)
        }
        runCatching { requester.requestFocus() }
    }
}

@Composable
private fun LoginScreen(vm: AppModel) {
    when (vm.loginStep) {
        LoginStep.Server -> ServerStep(vm)
        LoginStep.Profiles -> ProfileStep(vm)
    }
    QuickConnectDialog(vm)
}

@Composable
private fun ServerStep(vm: AppModel) {
    var askAddress by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    BackHandler(enabled = vm.store.server.isNotBlank()) { vm.keepServer() }
    LaunchedEffect(vm.searching, vm.servers.size) {
        delay(80)
        runCatching { first.requestFocus() }
    }
    Column(
        Modifier.fillMaxSize().padding(horizontal = SafeX + 24.dp, vertical = SafeY),
        verticalArrangement = Arrangement.Center
    ) {
        Kicker("Snug")
        Text("Choose your server", style = TvType.display)
        Spacer(Modifier.height(8.dp))
        Text(
            when {
                vm.searching -> "Looking for Jellyfin on your network…"
                vm.servers.isEmpty() && vm.searched -> "No servers found on this network. Enter the address instead."
                vm.servers.isEmpty() -> "Enter your Jellyfin server's address."
                else -> "Found on your network. Pick one, or enter an address."
            },
            style = TvType.body
        )
        Spacer(Modifier.height(24.dp))
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            contentPadding = PaddingValues(vertical = 10.dp, horizontal = 6.dp)
        ) {
            items(vm.servers, key = { it.id }) { server ->
                ProfileTile(
                    name = server.name,
                    imageUrl = null,
                    icon = R.drawable.ic_server,
                    note = server.address.substringAfter("://"),
                    width = 170.dp,
                    requester = if (server == vm.servers.first()) first else null
                ) { vm.chooseServer(server) }
            }
            item {
                ProfileTile(
                    name = "Enter address",
                    imageUrl = null,
                    icon = R.drawable.ic_keyboard,
                    width = 170.dp,
                    requester = if (vm.servers.isEmpty()) first else null
                ) { askAddress = true }
            }
            item {
                ProfileTile(
                    name = if (vm.searching) "Searching…" else "Search again",
                    imageUrl = null,
                    icon = R.drawable.ic_search,
                    width = 170.dp
                ) { vm.findServers() }
            }
            // Drive mode: no server, the films are on a drive plugged into this box.
            item {
                ProfileTile(
                    name = "USB drive",
                    imageUrl = null,
                    icon = R.drawable.ic_movies,
                    note = "No server needed",
                    width = 170.dp
                ) { vm.useDrive() }
            }
        }
        Spacer(Modifier.height(18.dp))
        if (vm.busy) {
            CircularProgressIndicator(color = Cream, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
        } else if (vm.message.isNotBlank()) {
            Text(vm.message, style = TvType.body, color = Cream)
        }
    }
    if (askAddress) {
        TextEntryDialog(
            "Server address",
            vm.store.server,
            "192.168.1.10:8096",
            password = false,
            note = "The address you open Jellyfin with in a browser. http:// and :8096 are added if you leave them out.",
            onDismiss = { askAddress = false }
        ) { typed ->
            askAddress = false
            vm.connectTo(typed)
        }
    }
}

@Composable
private fun ProfileStep(vm: AppModel) {
    var passwordFor by remember { mutableStateOf<Profile?>(null) }
    var askUser by remember { mutableStateOf(false) }
    var manualName by remember { mutableStateOf("") }
    val first = remember { FocusRequester() }
    LaunchedEffect(vm.profilesLoaded, vm.profiles.size) {
        if (vm.profilesLoaded) {
            delay(80)
            runCatching { first.requestFocus() }
        }
    }
    Column(
        Modifier.fillMaxSize().padding(horizontal = SafeX + 24.dp, vertical = SafeY),
        verticalArrangement = Arrangement.Center
    ) {
        Kicker("Snug")
        Text("Who's watching?", style = TvType.display)
        Spacer(Modifier.height(28.dp))
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            contentPadding = PaddingValues(vertical = 10.dp, horizontal = 6.dp)
        ) {
            items(vm.profiles, key = { it.id }) { profile ->
                ProfileTile(
                    name = profile.name,
                    imageUrl = if (profile.hasImage) vm.jellyfin.userImageUrl(profile.id) else null,
                    note = if (vm.store.hasSavedSession(profile.id)) "Signed in" else "",
                    requester = if (profile == vm.profiles.first()) first else null
                ) {
                    when {
                        vm.resumeProfile(profile) -> Unit
                        profile.hasPassword -> passwordFor = profile
                        else -> vm.signIn(profile.name, "")
                    }
                }
            }
            item {
                ProfileTile(
                    name = "Other user",
                    imageUrl = null,
                    icon = R.drawable.ic_add,
                    requester = if (vm.profiles.isEmpty()) first else null
                ) { askUser = true }
            }
            item {
                ProfileTile(name = "Quick Connect", imageUrl = null, icon = R.drawable.ic_phone) { vm.startQuickConnect() }
            }
        }
        Spacer(Modifier.height(18.dp))
        if (vm.busy) {
            CircularProgressIndicator(color = Cream, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
        } else if (vm.message.isNotBlank()) {
            Text(vm.message, style = TvType.body, color = Cream)
        }
        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val address = vm.store.server.substringAfter("://")
            Text(
                "Server  " + if (vm.store.serverName.isBlank()) address else "${vm.store.serverName} · $address",
                style = TvType.small
            )
            TvButton("Change server") { vm.changeServer() }
        }
    }
    passwordFor?.let { profile ->
        TextEntryDialog(
            title = profile.name,
            initial = "",
            hint = "Password",
            password = true,
            onDismiss = { passwordFor = null }
        ) { password ->
            passwordFor = null
            vm.signIn(profile.name, password)
        }
    }
    if (askUser) {
        TextEntryDialog("Username", manualName, "Username", password = false, onDismiss = { askUser = false }) { name ->
            askUser = false
            manualName = name.trim()
            if (manualName.isNotEmpty()) passwordFor = Profile("", manualName, hasPassword = true, hasImage = false)
        }
    }
}

@Composable
private fun QuickConnectDialog(vm: AppModel) {
    val state = vm.quick
    if (state == QuickState.Closed) return
    Dialog(onDismissRequest = { vm.closeQuickConnect() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val action = remember { FocusRequester() }
        LaunchedEffect(state::class) {
            delay(60)
            runCatching { action.requestFocus() }
        }
        Column(
            Modifier
                .width(520.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xF2181A21))
                .border(1.dp, Line, RoundedCornerShape(22.dp))
                .padding(28.dp)
        ) {
            Text("Quick Connect", style = TvType.headline)
            Spacer(Modifier.height(12.dp))
            when (state) {
                QuickState.Starting -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(color = Cream, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    Text("Getting a code…", style = TvType.body)
                }
                is QuickState.Waiting -> {
                    Text(
                        "On your phone or computer, open Jellyfin while signed in, go to your profile, choose Quick Connect and enter this code.",
                        style = TvType.body
                    )
                    Spacer(Modifier.height(18.dp))
                    Text(
                        state.code.chunked(3).joinToString(" "),
                        style = TvType.display.copy(fontSize = 56.sp, lineHeight = 64.sp, letterSpacing = 6.sp),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(color = Muted, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                        Text("Waiting for you to approve it. This TV signs in by itself.", style = TvType.small)
                    }
                }
                QuickState.Off -> Text(
                    "Quick Connect is switched off on this server. Someone with an admin account can turn it on in Jellyfin under Dashboard, General. Until then, sign in with a password.",
                    style = TvType.body
                )
                is QuickState.Failed -> Text("${state.note} Try again for a new code, or sign in with a password.", style = TvType.body)
                QuickState.Closed -> Unit
            }
            Spacer(Modifier.height(22.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state is QuickState.Failed) {
                    TvButton("Try again", primary = true, focusRequester = action) { vm.startQuickConnect() }
                }
                TvButton(
                    if (state == QuickState.Off) "OK" else "Cancel",
                    focusRequester = if (state is QuickState.Failed) null else action
                ) { vm.closeQuickConnect() }
            }
        }
    }
}

@Composable
private fun ProfileTile(
    name: String,
    imageUrl: String?,
    icon: Int? = null,
    note: String = "",
    width: Dp = 120.dp,
    requester: FocusRequester? = null,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val size by animateDpAsState(if (focused) 108.dp else 96.dp, label = "profile")
    Column(
        Modifier
            .width(width)
            .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
            .clickable(interaction, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.1f))
                    .border(if (focused) 3.dp else 1.dp, if (focused) Color.White else Line, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                when {
                    imageUrl != null -> AsyncImage(
                        model = imageUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clip(CircleShape)
                    )
                    icon != null -> Image(painterResource(icon), null, colorFilter = ColorFilter.tint(Cream), modifier = Modifier.size(32.dp))
                    else -> Text(name.take(1).uppercase(), style = TvType.display)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(name, style = TvType.title, color = if (focused) Cream else Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (note.isNotBlank()) {
            Text(note, style = TvType.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
private fun HomeScreen(vm: AppModel, play: (String, Boolean) -> Unit) {
    val feed = vm.home
    val hero = feed?.hero
    if (feed == null || hero == null) {
        EmptyLibrary(vm)
        return
    }
    val restore = rememberRestore(vm)
    val playFocus = remember { FocusRequester() }
    DefaultFocus(vm, restore, playFocus)
    // The big picture at the top pages through a few films: what you're watching, then new ones.
    val pages = remember(feed) { heroPages(feed, hero) }
    var page by remember(feed) { mutableIntStateOf(0) }
    val current = pages.getOrElse(page) { hero }
    var heroFocused by remember { mutableStateOf(restore == null || restore == "actions") }
    LaunchedEffect(heroFocused, current.id) {
        vm.homeInRows = !heroFocused
        if (heroFocused) vm.featuredId = current.id
    }
    // The big picture always has the first row under it, also when focus came back by way of the menu
    // or a row was added above the ones already there.
    val rows = vm.listState("home")
    LaunchedEffect(heroFocused, feed) {
        if (heroFocused) rows.scrollToItem(0)
    }
    var playFocused by remember { mutableStateOf(false) }
    // Moves on by itself only while Play has focus, and only after a full quiet spell since the last
    // key press, so the film never changes under someone who is about to press something.
    LaunchedEffect(page, playFocused, pages.size) {
        if (!playFocused || pages.size < 2) return@LaunchedEffect
        val shownAt = SystemClock.uptimeMillis()
        while (true) {
            val quiet = SystemClock.uptimeMillis() - maxOf(shownAt, vm.lastInput)
            if (quiet >= HERO_PAGE_MS) break
            delay(HERO_PAGE_MS - quiet)
        }
        page = (page + 1) % pages.size
    }
    val focusManager = LocalFocusManager.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val heroHeight = maxHeight * HERO_SHARE - RowsTop
        // Read only while measuring, so folding the picture away re-measures this box each frame
        // instead of recomposing the whole of Home.
        val height = animateDpAsState(if (heroFocused) heroHeight else 0.dp, Motion.slide(), label = "hero")
        Column(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .layout { measurable, constraints ->
                        val h = height.value.roundToPx().coerceAtLeast(0)
                        val placeable = measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
                        layout(placeable.width, h) { placeable.place(0, 0) }
                    }
                    // Clipped only above and below, where it folds. At the sides the focused Play button grows
                    // a few pixels past the edge, and a plain clip cut its left end off.
                    .drawWithContent {
                        val spill = 24.dp.toPx()
                        clipRect(left = -spill, right = size.width + spill) { this@drawWithContent.drawContent() }
                    }
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .requiredHeight(heroHeight)
                        .align(Alignment.BottomStart)
                        // From the rows or the menu, focus comes to Play, not to the menu button above it.
                        .focusProperties { enter = { playFocus } }
                        .focusGroup()
                ) {
                    HeroInfo(
                        vm,
                        current,
                        resume = current.positionTicks > 0,
                        playFocus = playFocus,
                        onFocus = { heroFocused = true },
                        onPlayFocus = { playFocused = it },
                        onNext = { if (pages.size > 1) page = (page + 1) % pages.size },
                        play = play
                    )
                    // Part of the big picture, so it folds away with it when the rows are browsed.
                    MenuButton(
                        Modifier.align(Alignment.TopStart).padding(top = SafeY),
                        onFocus = { heroFocused = true }
                    ) { focusManager.moveFocus(FocusDirection.Left) }
                    if (pages.size > 1) {
                        Row(
                            Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            pages.indices.forEach { index ->
                                Box(
                                    Modifier
                                        .height(5.dp)
                                        .width(if (index == page) 18.dp else 5.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(if (index == page) Cream else Faint)
                                )
                            }
                        }
                    }
                }
            }
            val rowSpec = LocalBringIntoViewSpec.current
            // Above a focused card: the gap at the top of the screen, the row's name (21sp and 2dp) and the row's own 10dp.
            val headroom = with(LocalDensity.current) { (RowsTop + 12.dp).toPx() + TvType.title.lineHeight.toPx() }
            val shelfSpec = remember(headroom) { ShelfTop(headroom) }
            CompositionLocalProvider(LocalBringIntoViewSpec provides shelfSpec) {
                LazyColumn(
                    state = rows,
                    contentPadding = PaddingValues(top = RowsTop, bottom = 48.dp),
                    // With the row's own 8dp, a little more than RowsTop, so the row above is fully off the screen.
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        // Up from the first row goes back to the big picture, even while it's folded away.
                        .onKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown || event.key != Key.DirectionUp) return@onKeyEvent false
                            if (focusManager.moveFocus(FocusDirection.Up)) return@onKeyEvent true
                            runCatching { playFocus.requestFocus() }
                            true
                        }
                ) {
                    items(feed.shelves, key = { it.title }) { shelf ->
                        val wide = shelf.title == "Continue watching"
                        Column {
                            Text(
                                if (shelf.genre != null) "${shelf.title}  ›" else shelf.title,
                                style = TvType.title,
                                modifier = Modifier.padding(start = 2.dp, bottom = 2.dp)
                            )
                            CompositionLocalProvider(LocalBringIntoViewSpec provides rowSpec) {
                                LazyRow(
                                    state = vm.listState("home/row:${shelf.title}"),
                                    horizontalArrangement = Arrangement.spacedBy(if (wide) 18.dp else 16.dp),
                                    contentPadding = PaddingValues(start = RowSpill + 2.dp, end = 40.dp, top = 10.dp, bottom = 8.dp),
                                    modifier = Modifier.spillStart().focusRestorer().focusGroup()
                                ) {
                                    itemsIndexed(shelf.movies, key = { _, movie -> movie.id }) { index, movie ->
                                        val key = "home/${shelf.title}/${movie.id}"
                                        val onFocus: () -> Unit = {
                                            heroFocused = false
                                            vm.hover(vm.screenFor(movie))
                                            vm.prefetchAround(shelf.movies, index, ahead = 5, backdrop = false)
                                        }
                                        val open: () -> Unit = {
                                            vm.rememberFocus(key)
                                            vm.openItem(movie)
                                        }
                                        if (wide) {
                                            StillCard(
                                                movie,
                                                vm.api.backdropUrl(movie, 480) ?: vm.api.posterUrl(movie),
                                                autoFocus = restore == key,
                                                onFocus = onFocus,
                                                onClick = open
                                            )
                                        } else {
                                            PosterCard(
                                                movie,
                                                vm.api.posterUrl(movie),
                                                autoFocus = restore == key,
                                                onFocus = onFocus,
                                                onClick = open
                                            )
                                        }
                                    }
                                    if (shelf.genre != null) {
                                        item(key = "more") {
                                            val key = "home/${shelf.title}/more"
                                            TvButton("See all", Modifier.padding(top = 60.dp), autoFocus = restore == key, onFocus = { heroFocused = false }) {
                                                vm.rememberFocus(key)
                                                vm.seedGenre(shelf.genre, shelf.movies)
                                                vm.open(Screen.Genre(shelf.genre))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val HERO_PAGE_MS = 9_000L

/** How much of the screen the big picture's words get before the first row peeks in. */
private const val HERO_SHARE = 0.76f
/** Space over the first row's name, so it's clear of the screen's edge once the big picture has folded away. */
private val RowsTop = 18.dp

/** The films the top of Home pages through: the main one, then others being watched or new, five at most. */
private fun heroPages(feed: HomeFeed, hero: Movie): List<Movie> {
    val pool = feed.shelves.filter { it.title == "Continue watching" || it.title == "Recently added" || it.title == "Unwatched" }
        .flatMap { it.movies }
    return (listOf(hero) + pool).filter { !it.isEpisode || it.id == hero.id }.distinctBy { it.id }.take(5)
}

/** Shows that the hidden menu is to the left, and opens it when pressed, as Left does. */
@Composable
private fun MenuButton(modifier: Modifier = Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val content = if (focused) OnFocus else Cream
    Row(
        modifier
            .onFocusChanged { if (it.isFocused) onFocus() }
            .height(32.dp)
            .clip(CircleShape)
            .background(if (focused) Color.White else Glass)
            .border(1.dp, if (focused) Color.Transparent else Line, CircleShape)
            .clickable(interaction, indication = null, onClickLabel = "Open the menu", onClick = onClick)
            .padding(start = 11.dp, end = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("‹", style = TvType.button, color = if (focused) OnFocus else Muted)
        Image(painterResource(R.drawable.ic_home), null, colorFilter = ColorFilter.tint(content), modifier = Modifier.size(16.dp))
        Text("Home", style = TvType.button, color = content)
    }
}

/** The words and buttons over the big picture at the top of Home. */
@Composable
private fun HeroInfo(
    vm: AppModel,
    movie: Movie,
    resume: Boolean,
    playFocus: FocusRequester,
    onFocus: () -> Unit,
    onPlayFocus: (Boolean) -> Unit,
    onNext: () -> Unit,
    play: (String, Boolean) -> Unit
) {
    Column(
        Modifier.fillMaxWidth(0.56f).fillMaxHeight().padding(bottom = 34.dp),
        verticalArrangement = Arrangement.Bottom
    ) {
        Kicker(if (resume) "Continue watching" else movie.genres.take(2).joinToString("  ·  ").ifBlank { "Recently added" })
        TitleArt(vm, movie, maxLines = 2)
        if (movie.isEpisode) Text(movie.cardTitle, style = TvType.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            MetaLine(movie, showEnds = false)
            Badges(movie.formatBadges.take(3))
        }
        if (movie.overview.isNotBlank()) {
            Text(movie.overview, style = TvType.body, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        }
        Row(
            Modifier.padding(top = 16.dp).focusRestorer().focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TvButton(
                if (resume) "Resume" else "Play",
                Modifier.onFocusChanged { onPlayFocus(it.isFocused) },
                icon = R.drawable.ic_play,
                primary = true,
                large = true,
                focusRequester = playFocus,
                onFocus = onFocus
            ) { play(movie.id, false) }
            if (resume && movie.runtimeTicks > 0) {
                Column(Modifier.width(110.dp)) {
                    ProgressBar(movie.progress, track = PageTrack)
                    Text(
                        "${runtimeLabel((movie.runtimeTicks - movie.positionTicks).coerceAtLeast(0L))} left",
                        style = TvType.small,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
            CircleButton(R.drawable.ic_info, "Details", onFocus = onFocus) {
                vm.rememberFocus("actions")
                vm.openItem(movie)
            }
            CircleButton(
                R.drawable.ic_shuffle,
                "Surprise me",
                modifier = Modifier.onKeyEvent { event ->
                    // Right from the last button turns the page.
                    if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight) {
                        onNext()
                        true
                    } else false
                },
                onFocus = onFocus
            ) { vm.surprise(play) }
        }
    }
}

@Composable
private fun Blank(width: Dp, height: Dp, corner: Dp = 5.dp) {
    Box(Modifier.width(width).height(height).clip(RoundedCornerShape(corner)).background(PosterBlank))
}

@Composable
private fun EmptyLibrary(vm: AppModel) {
    Column(Modifier.fillMaxSize(), verticalArrangement = if (vm.busy) Arrangement.Top else Arrangement.Center) {
        if (vm.busy) {
            // The shape of Home, so nothing jumps when the library arrives. Only the very first start
            // shows this: after that the last Home is kept on disk and shows at once.
            Column(Modifier.fillMaxWidth().fillMaxHeight(HERO_SHARE).padding(bottom = 34.dp + RowsTop), verticalArrangement = Arrangement.Bottom) {
                Blank(320.dp, 34.dp)
                Spacer(Modifier.height(12.dp))
                Blank(220.dp, 14.dp)
                Spacer(Modifier.height(12.dp))
                Blank(440.dp, 14.dp)
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Blank(96.dp, 40.dp, 20.dp)
                    repeat(2) { Blank(40.dp, 40.dp, 20.dp) }
                }
            }
            Column(Modifier.padding(top = 6.dp, start = 2.dp)) {
                Blank(140.dp, 16.dp)
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    repeat(4) { Box(Modifier.width(200.dp).height(112.dp).clip(RoundedCornerShape(12.dp)).background(PosterBlank)) }
                }
            }
            return
        }
        Text("Nothing to watch yet", style = TvType.headline)
        val status = vm.driveStatus
        Text(
            vm.message.ifBlank {
                when {
                    !vm.driveMode -> "If the movie drive isn't mounted, plug it in and restart Jellyfin."
                    !status.access -> "Snug needs permission to read the USB drive."
                    !status.driveIn -> "Plug in the movie drive. The box only sees USB drives while USB and Wireless debugging are off."
                    !status.plugged -> "Snug didn't find a Movies folder on the drive. Choose yours in Settings → Movies folder."
                    else -> "No films were found in ${status.folder.substringAfterLast('/')} on the drive."
                }
            },
            style = TvType.body,
            modifier = Modifier.padding(top = 8.dp, bottom = 16.dp)
        )
        val retry = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { retry.requestFocus() } }
        TvButton("Try again", primary = true, focusRequester = retry) { vm.refresh() }
    }
}

@Composable
private fun GridScreen(vm: AppModel, title: String, kicker: String = "", tools: Boolean = false, noun: String = "movie") {
    val restore = rememberRestore(vm)
    val list = vm.listFor(vm.screen) ?: return
    val items = list.items
    LaunchedEffect(list) { if (!list.loaded) vm.loadMore(list) }
    val gridState = vm.gridState(vm.screen.key)
    // One watcher for the whole grid: ask for the next page while the last eight rows are still off screen.
    LaunchedEffect(list, gridState) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .distinctUntilChanged()
            .collect { last -> if (last >= list.items.size - 48) vm.loadMore(list) }
    }
    val first = remember { FocusRequester() }
    DefaultFocus(vm, restore, first, ready = items.isNotEmpty())
    val screenKey = vm.screen.key
    var pickLetter by remember { mutableStateOf(false) }
    // After a jump to a letter: scroll the first title starting with it into view; it takes focus as it appears.
    val jump = vm.jumpTarget
    LaunchedEffect(jump) {
        val target = jump ?: return@LaunchedEffect
        if (target.screenKey != screenKey) return@LaunchedEffect
        // +1 for the header, which is the grid's first item.
        runCatching { gridState.scrollToItem((target.index + 1).coerceAtMost(items.size)) }
    }
    if (pickLetter) {
        PickerDialog("Jump to", LETTERS, selected = -1, onDismiss = { pickLetter = false }) {
            pickLetter = false
            vm.jumpToLetter(list, screenKey, LETTERS[it])
        }
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(6),
        state = gridState,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(top = SafeY, bottom = 48.dp, start = 2.dp, end = 2.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "header") {
            Column(Modifier.padding(bottom = 10.dp)) {
                if (kicker.isNotBlank()) Kicker(kicker)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(title, style = TvType.headline, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (list.loaded) Text("   ${list.total} ${if (list.total == 1) noun else noun + "s"}", style = TvType.body)
                }
                if (tools) {
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val sortName = when (vm.sort) {
                            "year" -> "Newest"
                            "added" -> "Recently added"
                            else -> "A to Z"
                        }
                        TvButton("Sort: $sortName") { vm.cycleSort() }
                        TvButton("Unwatched only", selected = vm.unwatchedOnly) { vm.toggleUnwatched() }
                        // Big libraries: straight to a letter instead of holding the arrow for a minute.
                        if (vm.sort == "title" && list.total > 60) TvButton("Jump to letter") { pickLetter = true }
                    }
                }
            }
        }
        if (items.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "empty") {
                when {
                    list.failed -> Column {
                        Text("These ${noun}s didn't load.", style = TvType.title)
                        TvButton("Try again", Modifier.padding(top = 12.dp), autoFocus = true) { vm.retry(list) }
                    }
                    !list.loaded -> CircularProgressIndicator(color = Cream, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                    else -> Text(if (noun == "show") "No TV shows are in the library." else if (vm.libraryEmpty) "No movies are in the library." else "Nothing here.", style = TvType.title)
                }
            }
        }
        gridItemsIndexed(items, key = { _, movie -> movie.id }) { index, movie ->
            val key = "$screenKey/${movie.id}"
            PosterCard(
                movie,
                vm.api.posterUrl(movie),
                modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
                width = null,
                autoFocus = restore == key || (jump?.screenKey == screenKey && jump.index == index),
                onFocus = {
                    if (jump?.index == index) vm.jumpTarget = null
                    vm.hover(vm.screenFor(movie))
                    // The next two rows' posters, so a held arrow finds them already loaded.
                    vm.prefetchAround(items, index, ahead = 12, backdrop = false)
                }
            ) {
                vm.rememberFocus(key)
                vm.openItem(movie)
            }
        }
    }
}

private val LETTERS = listOf("#") + ('A'..'Z').map { it.toString() }

@Composable
private fun SearchScreen(vm: AppModel) {
    val restore = rememberRestore(vm)
    val firstKey = remember { FocusRequester() }
    val micKey = remember { FocusRequester() }
    val context = LocalContext.current
    // Speaking is far quicker than spelling with arrows. Most TV remotes have a microphone button,
    // and the box's own recogniser does the listening; nothing is sent anywhere by Snug.
    val canSpeak = remember {
        context.packageManager.queryIntentActivities(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH), 0).isNotEmpty()
    }
    val listen = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val heard = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!heard.isNullOrBlank()) vm.type(heard.trim())
    }
    val startListening = {
        runCatching {
            listen.launch(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a title, a person or a genre")
            )
        }
        Unit
    }
    // The remote's search or microphone key opened Search: start listening straight away.
    LaunchedEffect(vm.voiceRequest) {
        if (vm.voiceRequest > 0 && canSpeak) {
            vm.voiceRequest = 0
            startListening()
        }
    }
    DefaultFocus(vm, restore, if (canSpeak) micKey else firstKey)
    val results = vm.searchResults
    Row(Modifier.fillMaxSize().padding(top = SafeY)) {
        Column(Modifier.width(250.dp)) {
            Text("Search", style = TvType.headline)
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(1.dp, Line, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    if (vm.query.isEmpty()) "Titles, people, genres" else vm.query + "▏",
                    style = TvType.title,
                    color = if (vm.query.isEmpty()) Faint else Cream,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(14.dp))
            if (canSpeak) {
                TvButton("Search by voice", Modifier.fillMaxWidth(), icon = R.drawable.ic_mic, primary = true, focusRequester = micKey) { startListening() }
                Spacer(Modifier.height(10.dp))
            }
            Keyboard(firstKey) { key ->
                vm.type(when (key) {
                    "⌫" -> vm.query.dropLast(1)
                    "Clear" -> ""
                    "Space" -> if (vm.query.isEmpty() || vm.query.endsWith(" ")) vm.query else "${vm.query} "
                    else -> vm.query + key
                })
            }
        }
        Spacer(Modifier.width(28.dp))
        Box(Modifier.weight(1f)) {
            if (vm.query.isBlank()) {
                Column(Modifier.padding(top = 44.dp)) {
                    Text(
                        if (canSpeak) "Speak, or type with the remote. Results appear here." else "Type with the remote. Results appear here.",
                        style = TvType.body
                    )
                    if (vm.recentSearches.isNotEmpty()) {
                        Kicker("Recent searches", Modifier.padding(top = 24.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            vm.recentSearches.forEach { recent ->
                                TvButton(recent, icon = R.drawable.ic_search) {
                                    // This button goes away with the list, and focus would fall into the menu.
                                    runCatching { firstKey.requestFocus() }
                                    vm.type(recent)
                                }
                            }
                        }
                    }
                }
            } else if (results.isEmpty() && vm.searchPending) {
                Text("Searching…", style = TvType.body, modifier = Modifier.padding(top = 44.dp))
            } else if (results.isEmpty()) {
                Text("No matches for “${vm.query.trim()}”.", style = TvType.body, modifier = Modifier.padding(top = 44.dp))
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    state = vm.gridState("search"),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(top = 36.dp, bottom = 48.dp, start = 2.dp, end = 2.dp)
                ) {
                    gridItems(results, key = { it.id }) { movie ->
                        val key = "search/${movie.id}"
                        PosterCard(
                            movie,
                            vm.api.posterUrl(movie),
                            width = null,
                            autoFocus = restore == key,
                            onFocus = { vm.hover(vm.screenFor(movie)) }
                        ) {
                            vm.rememberSearch()
                            vm.rememberFocus(key)
                            vm.openItem(movie)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Keyboard(first: FocusRequester, onKey: (String) -> Unit) {
    val letters = ("abcdefghijklmnopqrstuvwxyz1234567890").map { it.toString() }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        letters.chunked(6).forEachIndexed { row, keys ->
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                keys.forEachIndexed { col, key ->
                    KeyCap(key, Modifier.width(37.dp), if (row == 0 && col == 0) first else null) { onKey(key) }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            KeyCap("Space", Modifier.width(79.dp)) { onKey("Space") }
            KeyCap("⌫", Modifier.width(79.dp)) { onKey("⌫") }
            KeyCap("Clear", Modifier.width(79.dp)) { onKey("Clear") }
        }
    }
}

@Composable
private fun KeyCap(label: String, modifier: Modifier, requester: FocusRequester? = null, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier
            .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (focused) Color.White else Color.White.copy(alpha = 0.08f))
            .clickable(interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, style = TvType.button, color = if (focused) OnFocus else Cream)
    }
}

@Composable
private fun GenresScreen(vm: AppModel) {
    val restore = rememberRestore(vm)
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { vm.loadGenres() }
    val groups = vm.genreStats.orEmpty()
    DefaultFocus(vm, restore, first, ready = groups.isNotEmpty())
    LazyVerticalGrid(
        columns = GridCells.Fixed(4),
        state = vm.gridState("genres"),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(top = SafeY, bottom = 48.dp, start = 2.dp, end = 2.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text("Genres", style = TvType.headline, modifier = Modifier.padding(bottom = 6.dp))
        }
        if (groups.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                if (vm.genreStats == null && !vm.genresFailed) {
                    CircularProgressIndicator(color = Cream, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                } else {
                    Column {
                        Text(if (vm.genreStats == null) "Genres didn't load." else "No genres yet.", style = TvType.title)
                        if (vm.genreStats == null) TvButton("Try again", Modifier.padding(top = 12.dp), autoFocus = true) { vm.loadGenres() }
                    }
                }
            }
        }
        gridItems(groups, key = { it.name }) { genre ->
            val cover = genre.cover
            val key = "genres/${genre.name}"
            GenreTile(
                genre.name,
                genre.count,
                cover?.let { vm.api.imageUrl(it.id, "Backdrop", it.backdropTag, 640) },
                requester = if (genre == groups.first()) first else null,
                autoFocus = restore == key,
                onFocus = { vm.hover(Screen.Genre(genre.name)) }
            ) {
                vm.rememberFocus(key)
                vm.open(Screen.Genre(genre.name))
            }
        }
    }
}

@Composable
private fun GenreTile(
    name: String,
    count: Int,
    imageUrl: String?,
    requester: FocusRequester?,
    autoFocus: Boolean,
    onFocus: () -> Unit,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val own = remember { FocusRequester() }
    val target = requester ?: own
    LaunchedEffect(autoFocus) { if (autoFocus) runCatching { target.requestFocus() } }
    val scale by animateFloatAsState(if (focused) FocusScale.Card else 1f, Motion.focus(), label = "genre")
    Box(
        Modifier
            .focusRequester(target)
            .onFocusChanged { if (it.isFocused) onFocus() }
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .drawBehind { if (focused) drawFocusGlow(12.dp) }
            .clip(RoundedCornerShape(12.dp))
            .background(PosterBlank)
            .border(if (focused) 2.dp else 0.5.dp, if (focused) Color.White else Line, RoundedCornerShape(12.dp))
            .clickable(interaction, indication = null, onClick = onClick)
    ) {
        if (imageUrl != null) {
            AsyncImage(model = imageUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x1A000000), Color(0xD9000000)))))
        Column(Modifier.align(Alignment.BottomStart).padding(10.dp)) {
            Text(name, style = TvType.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("$count movies", style = TvType.small)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DetailScreen(vm: AppModel, id: String, play: (String, Boolean) -> Unit) {
    val movie = vm.movieFor(id)
    if (movie == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Cream, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
        }
        return
    }
    val restore = rememberRestore(vm)
    val playFocus = remember { FocusRequester() }
    DefaultFocus(vm, restore, playFocus)
    val similar = vm.similar[movie.id].orEmpty()
    ThemeMusic(vm, movie.id)
    val crew = remember(movie) {
        movie.people.filter { it.type == "Director" } +
            movie.people.filter { it.type == "Actor" }.take(14) +
            movie.people.filter { it.type == "Writer" }.take(3)
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides rememberMinimalScroll()) {
        DetailBody(vm, movie, restore, playFocus, similar, crew, play)
    }
}

@OptIn(ExperimentalFoundationApi::class)
private class MinimalScroll(private val margin: Float, private val lead: Float = 0f) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val trailing = offset + size
        return when {
            size > containerSize || offset < lead -> offset - lead
            trailing + margin <= containerSize -> 0f
            // Clear of the edge, where a TV may cut the picture, but never past the item's own start.
            else -> minOf(trailing + margin - containerSize, offset - lead)
        }
    }
}

/**
 * For the buttons under a page's title: when they get focus the page goes back to its top, so the title
 * shows again. Not when the title and text are so tall that the buttons would end up off the screen.
 */
@Composable
private fun Modifier.showsPageTop(list: LazyListState): Modifier {
    val scope = rememberCoroutineScope()
    val bottom = remember { mutableIntStateOf(0) }
    val margin = with(LocalDensity.current) { 48.dp.roundToPx() }
    return onPlaced { bottom.intValue = (it.positionInParent().y + it.size.height).roundToInt() }
        .onFocusChanged { focus ->
            if (!focus.hasFocus) return@onFocusChanged
            val info = list.layoutInfo
            val fits = info.beforeContentPadding + bottom.intValue + margin <= info.viewportSize.height
            if (!fits || (list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0)) return@onFocusChanged
            scope.launch {
                // After the focus change has made its own, smaller scroll.
                withFrameNanos { }
                list.animateScrollToItem(0)
            }
        }
}

@Composable
private fun rememberMinimalScroll(): MinimalScroll {
    val margin = with(LocalDensity.current) { 48.dp.toPx() }
    return remember(margin) { MinimalScroll(margin) }
}

/** [rememberMinimalScroll] for a row with [spillStart]: the first card in view stops at the page's edge, not in the spill. */
@Composable
private fun rememberRowScroll(): MinimalScroll {
    val density = LocalDensity.current
    return remember(density) { with(density) { MinimalScroll(48.dp.toPx(), lead = (RowSpill + 2.dp).toPx()) } }
}

@OptIn(ExperimentalFoundationApi::class)
private class ShelfTop(private val headroom: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = offset - headroom
}

@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
private fun DetailBody(
    vm: AppModel,
    movie: Movie,
    restore: String?,
    playFocus: FocusRequester,
    similar: List<Movie>,
    crew: List<PersonCredit>,
    play: (String, Boolean) -> Unit
) {
    LazyColumn(
        state = vm.listState(vm.screen.key),
        contentPadding = PaddingValues(top = 72.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "head") {
            Column(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth(0.6f)) {
                    TitleArt(vm, movie, maxLines = 2)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (movie.genres.isNotEmpty()) Text(movie.genres.take(2).joinToString(", ") + "  ·", style = TvType.body, color = Cream)
                        MetaLine(movie, showEnds = false)
                    }
                    val badges = movie.formatBadges
                    if (badges.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Badges(badges)
                    }
                    if (movie.tagline.isNotBlank()) {
                        Text(movie.tagline, style = TvType.body.copy(fontStyle = FontStyle.Italic), color = Cream, modifier = Modifier.padding(top = 12.dp))
                    }
                    if (movie.overview.isNotBlank()) {
                        Text(movie.overview, style = TvType.body, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                    }
                    val stars = movie.people.filter { it.type == "Actor" }.take(3).joinToString(", ") { it.name }
                    val directors = movie.people.filter { it.type == "Director" }.take(2).joinToString(", ") { it.name }
                    if (stars.isNotBlank()) Text("Starring $stars", style = TvType.small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
                    if (directors.isNotBlank()) Text("Director $directors", style = TvType.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(18.dp))
                // One amber pill for the main thing, round buttons for the rest; the focused round
                // button's name shows under it, so they stay small without being a guessing game.
                Row(
                    Modifier.showsPageTop(vm.listState(vm.screen.key)).focusRestorer().focusGroup(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val resume = movie.positionTicks > 0
                    TvButton(
                        if (resume) "Resume from ${ticksToClock(movie.positionTicks)}" else "Play",
                        icon = R.drawable.ic_play,
                        primary = true,
                        large = true,
                        focusRequester = playFocus
                    ) { play(movie.id, false) }
                    if (resume) CircleButton(R.drawable.ic_restart, "Play from the start") { play(movie.id, true) }
                    val localTrailer = vm.trailers[movie.id]?.firstOrNull()
                    val remoteTrailer = movie.remoteTrailers.firstOrNull()
                    if (localTrailer != null || remoteTrailer != null) {
                        val context = LocalContext.current
                        CircleButton(R.drawable.ic_trailer, "Trailer") {
                            if (localTrailer != null) {
                                play(localTrailer.id, true)
                            } else if (remoteTrailer != null) {
                                // YouTube trailers open in the YouTube app, which plays them best.
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(remoteTrailer)))
                                }.onFailure { vm.message = "No app on this TV can play that trailer." }
                            }
                        }
                    }
                    val fav = if (movie.favorite) "In Favorites" else "Add to Favorites"
                    CircleButton(R.drawable.ic_heart, fav, selected = movie.favorite) { vm.toggleFavorite(movie) }
                    val seen = if (movie.played) "Watched" else "Mark as watched"
                    CircleButton(R.drawable.ic_check, seen, selected = movie.played) { vm.togglePlayed(movie) }
                }
                Spacer(Modifier.height(CircleLabelRoom))
                if (movie.progress > 0.02f) {
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        ProgressBar(movie.progress, Modifier.width(160.dp), track = PageTrack)
                        val left = (movie.runtimeTicks - movie.positionTicks).coerceAtLeast(0L)
                        Text("   ${runtimeLabel(left)} left  ·  ends at ${endsLabel(left)}", style = TvType.small)
                    }
                }
                if (vm.message.isNotBlank()) Text(vm.message, style = TvType.body, color = Cream, modifier = Modifier.padding(top = 10.dp))
            }
        }
        if (crew.isNotEmpty()) {
            item(key = "crew") {
                Column {
                    Text("Cast & crew", style = TvType.title, modifier = Modifier.padding(bottom = 10.dp))
                    CompositionLocalProvider(LocalBringIntoViewSpec provides rememberRowScroll()) {
                        LazyRow(
                            state = vm.listState(vm.screen.key + "/crew"),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            contentPadding = PaddingValues(start = RowSpill + 2.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
                            modifier = Modifier.spillStart().focusRestorer().focusGroup()
                        ) {
                            items(crew, key = { it.type + it.name }) { person ->
                                val key = "${vm.screen.key}/crew/${person.type}/${person.name}"
                                PersonCircle(
                                    person.name,
                                    if (person.type == "Actor") "" else person.type,
                                    imageUrl = vm.api.personUrl(person),
                                    autoFocus = restore == key,
                                    onFocus = { vm.hover(Screen.Person(person.name, person.type)) }
                                ) {
                                    vm.rememberFocus(key)
                                    vm.open(Screen.Person(person.name, person.type))
                                }
                            }
                        }
                    }
                }
            }
        }
        if (similar.isNotEmpty()) {
            item(key = "similar") {
                Column {
                    Text("More like this", style = TvType.title)
                    CompositionLocalProvider(LocalBringIntoViewSpec provides rememberRowScroll()) {
                        LazyRow(
                            state = vm.listState(vm.screen.key + "/similar"),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            contentPadding = PaddingValues(start = RowSpill + 2.dp, end = 40.dp, top = 10.dp, bottom = 8.dp),
                            modifier = Modifier.spillStart().focusRestorer().focusGroup()
                        ) {
                            items(similar, key = { it.id }) { other ->
                                val key = "${vm.screen.key}/similar/${other.id}"
                                PosterCard(
                                    other,
                                    vm.api.imageUrl(other.id, "Primary", other.primaryTag, 360),
                                    autoFocus = restore == key,
                                    onFocus = { vm.hover(Screen.Detail(other.id)) }
                                ) {
                                    vm.rememberFocus(key)
                                    vm.open(Screen.Detail(other.id))
                                }
                            }
                        }
                    }
                }
            }
        }
        val about = aboutCards(movie)
        if (about.isNotEmpty()) {
            item(key = "about") {
                Column {
                    Text("About", style = TvType.title, modifier = Modifier.padding(bottom = 10.dp))
                    Row(Modifier.focusRestorer().focusGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        about.forEach { (heading, lines) -> AboutCard(heading, lines, Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}


/** The cards at the bottom of a movie page: the facts, and what's in the file. */
private fun aboutCards(movie: Movie): List<Pair<String, List<String>>> = buildList {
    val info = buildList {
        movie.year?.let { add("Released $it") }
        runtimeLabel(movie.runtimeTicks).takeIf { it.isNotBlank() }?.let { add("Runtime $it") }
        if (movie.officialRating.isNotBlank()) add("Rated ${movie.officialRating}")
        movie.studios.firstOrNull()?.let { add(it) }
    }
    if (info.isNotEmpty()) add("Info" to info)
    val audio = movie.streams.filter { it.type == "Audio" }.map { it.label() }.distinct()
    if (audio.isNotEmpty()) add("Audio" to audio.take(4))
    val subs = subtitleLabels(movie.streams).values.distinct()
    if (subs.isNotEmpty()) add("Subtitles" to subs.take(4) + if (subs.size > 4) listOf("and ${subs.size - 4} more") else emptyList())
    movie.streams.firstOrNull { it.type == "Video" }?.let { video ->
        val lines = buildList {
            val size = when {
                video.width >= 3200 || video.height >= 1800 -> "4K"
                video.height >= 1000 || video.width >= 1800 -> "1080p"
                video.height >= 700 || video.width >= 1200 -> "720p"
                video.height > 0 -> "${video.height}p"
                else -> ""
            }
            add(listOf(size, video.codec.uppercase()).filter { it.isNotBlank() }.joinToString(" · "))
            if (video.videoRangeType.isNotBlank() && video.videoRangeType != "SDR") add(video.videoRangeType)
            if (video.frameRate > 0f) add("%.3f fps".format(java.util.Locale.US, video.frameRate).replace(".000", ""))
        }.filter { it.isNotBlank() }
        if (lines.isNotEmpty()) add("Video" to lines)
    }
}

/** One card of [aboutCards]: focusable, so the remote can scroll down to it. */
@Composable
private fun AboutCard(heading: String, lines: List<String>, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(
        modifier
            .heightIn(min = 120.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (focused) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.06f))
            .border(1.dp, if (focused) Color.White.copy(alpha = 0.7f) else Line, RoundedCornerShape(16.dp))
            .clickable(interaction, indication = null) {}
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Text(heading.uppercase(), style = TvType.kicker, modifier = Modifier.padding(bottom = 8.dp))
        lines.forEach { Text(it, style = TvType.body, color = Cream, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
private fun SeriesScreen(vm: AppModel, screen: Screen.Series, play: (String, Boolean) -> Unit) {
    val view = vm.shows[screen.id]
    if (view == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Cream, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
        }
        return
    }
    val restore = rememberRestore(vm)
    val playFocus = remember { FocusRequester() }
    // Opened from an episode (Continue watching, Next up): land on that episode rather than Play.
    val landing = screen.episodeId?.takeIf { restore == null }
    if (landing == null) DefaultFocus(vm, restore, playFocus)
    val series = view.series
    val episodes = view.selected?.let { view.episodes[it] }
    ThemeMusic(vm, series.id)
    CompositionLocalProvider(LocalBringIntoViewSpec provides rememberMinimalScroll()) {
        LazyColumn(
            state = vm.listState(screen.key),
            contentPadding = PaddingValues(top = 72.dp, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "head") {
                Column(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth(0.66f)) {
                        if (series.genres.isNotEmpty()) Kicker(series.genres.take(3).joinToString("  ·  "))
                        TitleArt(vm, series, maxLines = 2)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            val numbered = view.seasons.count { (it.season ?: 0) > 0 }.takeIf { it > 0 } ?: view.seasons.size
                            val bits = buildList {
                                seriesYears(series).takeIf { it.isNotBlank() }?.let { add(it) }
                                if (numbered > 0) add(if (numbered == 1) "1 season" else "$numbered seasons")
                                series.communityRating?.let { add("★ %.1f".format(it)) }
                            }
                            Text(bits.joinToString("  ·  "), style = TvType.body, color = Cream)
                            if (series.officialRating.isNotBlank()) Chip(series.officialRating)
                        }
                        if (series.overview.isNotBlank()) {
                            Text(series.overview, style = TvType.body, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    Row(
                        Modifier.showsPageTop(vm.listState(screen.key)).focusRestorer().focusGroup(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        view.next?.let { next ->
                            val resume = next.positionTicks > 0
                            val which = next.episodeCode.ifBlank { next.name }
                            TvButton(
                                if (resume) "Resume $which" else "Play $which",
                                icon = R.drawable.ic_play,
                                primary = true,
                                large = true,
                                focusRequester = playFocus
                            ) { play(next.id, false) }
                            if (resume) CircleButton(R.drawable.ic_restart, "Play from the start") { play(next.id, true) }
                        }
                        CircleButton(R.drawable.ic_heart, if (series.favorite) "In Favorites" else "Add to Favorites", selected = series.favorite) {
                            vm.toggleFavorite(series)
                        }
                        val hidden = series.id in vm.hiddenShows
                        if (hidden || vm.inContinue(series.id)) {
                            CircleButton(
                                R.drawable.ic_hide,
                                if (hidden) "Hidden from Continue watching" else "Hide from Continue watching",
                                selected = hidden
                            ) {
                                vm.toggleHidden(series.id)
                            }
                        }
                    }
                    Spacer(Modifier.height(CircleLabelRoom))
                    if (series.id in vm.hiddenShows) {
                        Text("Comes back to Continue watching when you next play an episode.", style = TvType.small, modifier = Modifier.padding(top = 8.dp))
                    }
                    if (vm.message.isNotBlank()) Text(vm.message, style = TvType.body, color = Cream, modifier = Modifier.padding(top = 10.dp))
                }
            }
            if (view.seasons.size > 1) {
                item(key = "seasons") {
                    CompositionLocalProvider(LocalBringIntoViewSpec provides rememberRowScroll()) {
                        LazyRow(
                            state = vm.listState(screen.key + "/seasons"),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(start = RowSpill + 2.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
                            modifier = Modifier.spillStart().focusRestorer().focusGroup()
                        ) {
                            items(view.seasons, key = { it.id }) { season ->
                                // Moving along the seasons shows each one's episodes, like tabs.
                                TvButton(
                                    season.name.ifBlank { "Season ${season.season ?: ""}" },
                                    selected = season.id == view.selected,
                                    onFocus = { vm.selectSeason(screen.id, season.id) }
                                ) { vm.selectSeason(screen.id, season.id) }
                            }
                        }
                    }
                }
            }
            when {
                episodes == null -> item(key = "loading") {
                    CircularProgressIndicator(color = Cream, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                }
                episodes.isEmpty() -> item(key = "none") {
                    Text("No episodes in this season yet.", style = TvType.title)
                }
                else -> items(episodes, key = { it.id }) { episode ->
                    val key = "${screen.key}/${episode.id}"
                    EpisodeRow(vm, episode, upNext = episode.id == view.next?.id && !episode.played, autoFocus = restore == key || episode.id == landing) {
                        vm.rememberFocus(key)
                        play(episode.id, false)
                    }
                }
            }
        }
    }
}

/**
 * The title in big type, or its logo when the library has one: a film's own lettering looks far
 * better than any font. Falls back to the text if the logo doesn't load.
 */
@Composable
private fun TitleArt(vm: AppModel, movie: Movie, maxLines: Int) {
    val logo = vm.api.logoUrl(movie)
    var failed by remember(logo) { mutableStateOf(false) }
    if (logo == null || failed) {
        Text(movie.headline, style = TvType.display, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
        return
    }
    AsyncImage(
        model = logo,
        contentDescription = movie.headline,
        contentScale = ContentScale.Fit,
        alignment = Alignment.CenterStart,
        onError = { failed = true },
        modifier = Modifier.padding(vertical = 4.dp).height(72.dp).fillMaxWidth(0.8f)
    )
}

private fun seriesYears(series: Movie): String {
    val start = series.year ?: return ""
    val end = series.endYear
    return when {
        series.status.equals("Continuing", ignoreCase = true) -> "$start – now"
        end != null && end != start -> "$start – $end"
        else -> start.toString()
    }
}

@Composable
private fun EpisodeRow(vm: AppModel, episode: Movie, upNext: Boolean, autoFocus: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val requester = remember { FocusRequester() }
    LaunchedEffect(autoFocus) {
        if (!autoFocus) return@LaunchedEffect
        delay(80)
        runCatching { requester.requestFocus() }
    }
    Row(
        Modifier
            .fillMaxWidth(0.82f)
            .focusRequester(requester)
            .clip(RoundedCornerShape(14.dp))
            .background(if (focused) Color.White.copy(alpha = 0.12f) else Color.Transparent)
            .border(if (focused) 2.dp else 0.5.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(14.dp))
            .clickable(interaction, indication = null, onClick = onClick)
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            Modifier
                .width(200.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
                .background(PosterBlank)
        ) {
            val still = vm.api.imageUrl(episode.id, "Primary", episode.primaryTag, 420)
            if (still != null) {
                val blur = rememberBlurHashPainter(episode.primaryHash, PosterBlankPainter, width = 32, height = 18)
                AsyncImage(model = still, contentDescription = null, contentScale = ContentScale.Crop, placeholder = blur, modifier = Modifier.fillMaxSize())
            }
            if (episode.progress > 0.02f) {
                ProgressBar(episode.progress, Modifier.align(Alignment.BottomCenter).padding(horizontal = 8.dp, vertical = 6.dp))
            }
            if (upNext) {
                Text(
                    "UP NEXT",
                    style = TvType.kicker,
                    color = OnFocus,
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp).clip(RoundedCornerShape(5.dp)).background(Accent).padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            if (episode.played) {
                Badge(R.drawable.ic_check, modifier = Modifier.align(Alignment.TopEnd).padding(5.dp))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                listOfNotNull(episode.episode?.let { "$it." }, episode.name).joinToString(" "),
                style = TvType.title,
                color = if (focused) Cream else Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val bits = buildList {
                runtimeLabel(episode.runtimeTicks).takeIf { it.isNotBlank() }?.let { add(it) }
                when {
                    episode.played -> add("Watched")
                    episode.progress > 0.02f -> add("${runtimeLabel((episode.runtimeTicks - episode.positionTicks).coerceAtLeast(0L))} left")
                }
            }
            if (bits.isNotEmpty()) Text(bits.joinToString("  ·  "), style = TvType.small, modifier = Modifier.padding(top = 2.dp))
            if (episode.overview.isNotBlank()) {
                Text(episode.overview, style = TvType.body, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable
private fun SettingsScreen(vm: AppModel) {
    val restore = rememberRestore(vm)
    val first = remember { FocusRequester() }
    DefaultFocus(vm, restore, first)
    var picker by remember { mutableStateOf("") }
    var askOsUser by remember { mutableStateOf(false) }
    var askOsPass by remember { mutableStateOf(false) }
    var pendingOsUser by remember { mutableStateOf("") }
    var askServer by remember { mutableStateOf(false) }
    var askSignOut by remember { mutableStateOf(false) }
    var askTmdb by remember { mutableStateOf(false) }
    var pickFolder by remember { mutableStateOf(false) }
    val cueNames = listOf(1f to "Small", 1.35f to "Medium", 1.7f to "Large", 2.1f to "Extra large")
    LazyColumn(
        contentPadding = PaddingValues(top = SafeY, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item { Text("Settings", style = TvType.headline, modifier = Modifier.padding(bottom = 8.dp)) }
        item { Kicker("Playback", Modifier.padding(top = 4.dp)) }
        item {
            SettingRow(
                "Hide controls after",
                "${vm.controlsSeconds} seconds",
                help = "How long the player's buttons stay up once you stop pressing the remote.",
                focusRequester = first
            ) {
                val options = listOf(2, 3, 5, 8)
                vm.setControls(options[(options.indexOf(vm.controlsSeconds) + 1) % options.size])
            }
        }
        item {
            SettingRow(
                "Match frame rate",
                if (vm.matchFrameRate) "On" else "Off",
                on = vm.matchFrameRate,
                help = "The TV switches to the film's own rate, so slow pans don't judder. The screen may go black for a second when a film starts."
            ) { vm.setFrameRateMatching(!vm.matchFrameRate) }
        }
        item {
            SettingRow(
                "Jump back when resuming",
                if (vm.resumeBackSeconds == 0) "Off" else "${vm.resumeBackSeconds} seconds",
                help = "Starts a little before where you stopped, so you can pick up the thread."
            ) {
                val options = listOf(0, 5, 10)
                vm.setResumeBack(options[(options.indexOf(vm.resumeBackSeconds) + 1) % options.size])
            }
        }
        item {
            SettingRow(
                "Ask if you're still watching",
                if (vm.stillWatchingAfter == 0) "Never" else "After ${vm.stillWatchingAfter} episodes",
                help = "When episodes keep playing by themselves and nobody touches the remote."
            ) {
                val options = listOf(2, 3, 5, 0)
                vm.setStillWatching(options[(options.indexOf(vm.stillWatchingAfter) + 1) % options.size])
            }
        }
        item { Kicker("Subtitles", Modifier.padding(top = 10.dp)) }
        item {
            val current = cueNames.minByOrNull { kotlin.math.abs(it.first - vm.cueScale) }?.second ?: "Medium"
            SettingRow("Size", current, help = "How big subtitles are drawn over the film.") {
                val at = cueNames.indexOfFirst { it.second == current }
                vm.setCue(cueNames[(at + 1) % cueNames.size].first)
            }
        }
        item {
            SettingRow(
                "Language",
                SUB_LANGS.find { it.code == vm.subtitleLanguage }?.label ?: "English",
                opens = true,
                help = "The language Snug picks first when a film has several."
            ) { picker = "lang" }
        }
        if (!vm.driveMode) item {
            SettingRow(
                "Find missing ones automatically",
                if (vm.autoSubtitles) "On" else "Off",
                on = vm.autoSubtitles,
                help = "Looks on OpenSubtitles when a film has none in your language."
            ) { vm.setAutoSubs(!vm.autoSubtitles) }
        }
        item { Kicker("Menus", Modifier.padding(top = 10.dp)) }
        item {
            SettingRow(
                "Screensaver",
                if (vm.screensaverMinutes == 0) "Off" else "After ${vm.screensaverMinutes} minutes",
                help = "Pictures from your library and the time, when the menus are left alone."
            ) {
                val options = listOf(2, 5, 10, 0)
                vm.setScreensaver(options[(options.indexOf(vm.screensaverMinutes) + 1) % options.size])
            }
        }
        item {
            SettingRow(
                "Theme music",
                if (vm.themeMusic) "On" else "Off",
                on = vm.themeMusic,
                help = "Plays a film's or show's theme softly on its page, when the library has one."
            ) { vm.toggleThemeMusic() }
        }
        if (vm.driveMode) {
            item { Kicker("USB drive", Modifier.padding(top = 10.dp)) }
            item {
                val status = vm.driveStatus
                SettingRow(
                    "Movie drive",
                    when {
                        !status.access -> "Not allowed yet"
                        !status.driveIn -> "Not plugged in"
                        !status.plugged -> "No movies folder"
                        status.matching > 0 -> "${status.films} films · finding ${status.matching}…"
                        else -> "${status.films} films"
                    },
                    help = "Snug only reads ${vm.driveStatus.folder.ifBlank { "the Movies folder" }} on the drive. Press OK to scan it again."
                ) { vm.rescanDrive() }
            }
            item {
                SettingRow("Movies folder", vm.driveStatus.folder.ifBlank { "Found by itself" }.substringAfterLast('/'), opens = true, help = "Where your films are on the drive. Snug looks for a Movies folder by itself until you choose one.") { pickFolder = true }
            }
            item {
                val status = vm.driveStatus
                SettingRow(
                    "TMDB key",
                    when {
                        !status.hasKey -> "Not set"
                        status.keyRejected -> "Not accepted"
                        else -> "Set"
                    },
                    opens = true,
                    help = "Posters, plots and cast come from themoviedb.org. A free API key from its Settings → API page goes here."
                ) { askTmdb = true }
            }
            item { SettingRow("Use Jellyfin instead", vm.store.server.substringAfter("://").ifBlank { "Choose a server" }, opens = true, help = "Plays from your Jellyfin server. The drive's library is kept for coming back.") { vm.leaveDrive() } }
            item { Text("Snug ${BuildConfig.VERSION_NAME} · ${BuildConfig.APPLICATION_ID}", style = TvType.small, modifier = Modifier.padding(top = 12.dp, start = 4.dp)) }
            return@LazyColumn
        }
        item { Kicker("OpenSubtitles", Modifier.padding(top = 10.dp)) }
        item {
            SettingRow("Account", vm.osUser.ifBlank { "Not set" }, opens = true) {
                pendingOsUser = vm.osUser
                askOsUser = true
            }
        }
        if (vm.osNote.isNotBlank()) item { Text(vm.osNote, style = TvType.small, modifier = Modifier.padding(start = 4.dp)) }
        item { Kicker("Account", Modifier.padding(top = 10.dp)) }
        // The address, not only the server's name, so it's clear which one Snug is talking to.
        item { SettingRow("Server", vm.store.server.substringAfter("://"), opens = true) { askServer = true } }
        if (vm.store.serverName.isNotBlank()) item {
            Text("Jellyfin calls this server \u201c${vm.store.serverName}\u201d.", style = TvType.small, modifier = Modifier.padding(start = 4.dp))
        }
        // Switching keeps this profile signed in on the TV, so coming back to it needs no password.
        item { SettingRow("Switch profile", vm.store.userName, opens = true) { vm.switchProfile() } }
        item { SettingRow("Sign out", "", opens = true) { askSignOut = true } }
        // Drive mode: films from a USB drive in this box. Jellyfin stays signed in for coming back.
        item { SettingRow("Play from a USB drive", "Drive mode", opens = true) { vm.useDrive() } }
        item { Text("Snug ${BuildConfig.VERSION_NAME} · ${BuildConfig.APPLICATION_ID}", style = TvType.small, modifier = Modifier.padding(top = 12.dp, start = 4.dp)) }
    }
    if (picker == "lang") {
        PickerDialog(
            "Subtitle language",
            SUB_LANGS.map { it.label },
            SUB_LANGS.indexOfFirst { it.code == vm.subtitleLanguage },
            onDismiss = { picker = "" }
        ) {
            vm.setLanguage(SUB_LANGS[it].code)
            picker = ""
        }
    }
    if (askOsUser) {
        TextEntryDialog("OpenSubtitles username", pendingOsUser, "Username", password = false, onDismiss = { askOsUser = false }) {
            pendingOsUser = it.trim()
            askOsUser = false
            askOsPass = true
        }
    }
    if (askOsPass) {
        TextEntryDialog("OpenSubtitles password", "", vm.osHint, password = true, onDismiss = { askOsPass = false }) {
            askOsPass = false
            vm.saveOpenSubtitles(pendingOsUser, it)
        }
    }
    if (askSignOut) {
        PickerDialog(
            "Sign ${vm.store.userName.ifBlank { "this profile" }} out?",
            // Cancel first, so it has the focus: a second press of OK must not sign anyone out.
            listOf("Cancel", "Sign out"),
            selected = -1,
            note = "Coming back needs the password. To let someone else watch, use Switch profile instead.",
            onDismiss = { askSignOut = false }
        ) {
            askSignOut = false
            if (it == 1) vm.signOut()
        }
    }
    if (pickFolder) FolderPicker(vm) { pickFolder = false }
    if (askTmdb) {
        TextEntryDialog(
            "TMDB API key",
            "",
            "API key",
            password = false,
            note = "The 32-letter \u201cAPI Key\u201d from themoviedb.org, under Settings → API.",
            onDismiss = { askTmdb = false }
        ) {
            askTmdb = false
            if (it.isNotBlank()) vm.setTmdbKey(it)
        }
    }
    if (askServer) {
        PickerDialog(
            "Change server?",
            listOf("Cancel", "Choose another server"),
            selected = -1,
            note = "You'll be signed out of this one.",
            onDismiss = { askServer = false }
        ) {
            askServer = false
            if (it == 1) vm.changeServer()
        }
    }

}

/**
 * Drive mode needs Android's permission to read the USB drive: "All files access" from Android 11 on.
 * Many TV boxes have no screen for granting it, so the one adb command that does is shown as well.
 */
@Composable
private fun DriveAccessDialog(vm: AppModel) {
    val context = LocalContext.current
    var note by remember { mutableStateOf("") }
    val askOld = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.checkDrive() }
    Dialog(onDismissRequest = {}, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val action = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            delay(60)
            runCatching { action.requestFocus() }
        }
        Column(
            Modifier
                .width(600.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xF2181A21))
                .border(1.dp, Line, RoundedCornerShape(22.dp))
                .padding(28.dp)
        ) {
            Text("Let Snug read the USB drive", style = TvType.headline)
            Spacer(Modifier.height(12.dp))
            Text(
                "Snug only opens your movies folder, but Android asks for access to the whole drive.",
                style = TvType.body
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "If no settings screen opens, run this once from a computer with adb:\nadb shell appops set --uid ${BuildConfig.APPLICATION_ID} MANAGE_EXTERNAL_STORAGE allow",
                style = TvType.small
            )
            if (note.isNotBlank()) Text(note, style = TvType.body, color = Cream, modifier = Modifier.padding(top = 10.dp))
            Spacer(Modifier.height(22.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvButton("Allow", primary = true, focusRequester = action) {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                        val own = Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, android.net.Uri.parse("package:${context.packageName}"))
                        val list = Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                        val opened = listOf(own, list).any { intent -> runCatching { context.startActivity(intent) }.isSuccess }
                        if (!opened) note = "This box has no screen for it. Use the adb command above, then press Check again."
                    } else {
                        askOld.launch(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                    }
                }
                TvButton("Check again") { vm.checkDrive() }
                TvButton("Use Jellyfin instead") { vm.leaveDrive() }
            }
        }
    }
}

/**
 * Chooses the movies folder on the drive: the plugged-in drives first, then the folders inside the one
 * opened. Only the folders someone opens here are listed.
 */
@Composable
private fun FolderPicker(vm: AppModel, onClose: () -> Unit) {
    var at by remember { mutableStateOf<java.io.File?>(null) }
    var rows by remember { mutableStateOf<List<Pair<String, java.io.File>>?>(null) }
    LaunchedEffect(at) {
        rows = null
        val here = at
        rows = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            if (here == null) vm.drive.drives() else vm.drive.subfolders(here).map { it.name to it }
        }
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val first = remember(at) { FocusRequester() }
        LaunchedEffect(at, rows) {
            if (rows == null) return@LaunchedEffect
            delay(60)
            runCatching { first.requestFocus() }
        }
        Column(
            Modifier
                .width(560.dp)
                .heightIn(max = 480.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xF2181A21))
                .border(1.dp, Line, RoundedCornerShape(22.dp))
                .padding(24.dp)
        ) {
            Text("Movies folder", style = TvType.headline)
            Text(
                at?.path?.let { path -> vm.drive.drives().firstOrNull { path.startsWith(it.second.path) }?.let { (name, top) -> name + path.removePrefix(top.path) } ?: path }
                    ?: "Pick the drive, then open folders until you reach the one with your films.",
                style = TvType.small,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp, bottom = 12.dp)
            )
            BackHandler(enabled = at != null) {
                val here = at
                val atTop = vm.drive.drives().any { it.second.path == here?.path }
                at = if (atTop) null else here?.parentFile
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val here = at
                if (here != null) {
                    item {
                        TvButton("Use this folder", Modifier.fillMaxWidth(), primary = true, grow = false, focusRequester = first) {
                            vm.chooseFolder(here)
                            onClose()
                        }
                    }
                } else {
                    item {
                        TvButton("Find it by itself (a Movies or Films folder at the top)", Modifier.fillMaxWidth(), selected = vm.drive.folder.isBlank(), grow = false, focusRequester = first) {
                            vm.chooseFolder(null)
                            onClose()
                        }
                    }
                }
                val list = rows
                when {
                    list == null -> item { Text("Looking…", style = TvType.body) }
                    list.isEmpty() -> item { Text(if (here == null) "No drive is plugged in." else "No folders in here.", style = TvType.body) }
                    else -> items(list, key = { it.second.path }) { (name, dir) ->
                        TvButton(name, Modifier.fillMaxWidth(), icon = R.drawable.ic_movies, grow = false) { at = dir }
                    }
                }
            }
        }
    }
}
