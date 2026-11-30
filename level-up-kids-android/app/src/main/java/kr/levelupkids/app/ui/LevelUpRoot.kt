package kr.levelupkids.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kr.levelupkids.app.ui.components.PinDialog
import kr.levelupkids.app.ui.components.StarBurst
import kr.levelupkids.app.ui.screens.AllowanceScreen
import kr.levelupkids.app.ui.screens.ApprovalsScreen
import kr.levelupkids.app.ui.screens.BackupScreen
import kr.levelupkids.app.ui.screens.GameTimeScreen
import kr.levelupkids.app.ui.screens.GrowthScreen
import kr.levelupkids.app.ui.screens.HistoryScreen
import kr.levelupkids.app.ui.screens.HomeScreen
import kr.levelupkids.app.ui.screens.MissionEditScreen
import kr.levelupkids.app.ui.screens.MissionManageScreen
import kr.levelupkids.app.ui.screens.MissionsScreen
import kr.levelupkids.app.ui.screens.OnboardingScreen
import kr.levelupkids.app.ui.screens.ParentHomeScreen
import kr.levelupkids.app.ui.screens.ParentLockedScreen
import kr.levelupkids.app.ui.screens.SettingsScreen
import kr.levelupkids.app.ui.screens.SettlementScreen

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("home", "홈", Icons.Filled.Home),
    Tab("missions", "미션", Icons.Filled.CheckCircle),
    Tab("game", "게임시간", Icons.Filled.PlayArrow),
    Tab("money", "용돈", Icons.Filled.ShoppingCart),
    Tab("growth", "성장기록", Icons.Filled.Star),
)

private val titles = mapOf(
    "parent" to "부모 모드", "parent/approvals" to "승인 대기", "parent/settlement" to "이번 주 정산",
    "parent/missions" to "미션 관리", "parent/mission/{id}" to "미션 편집", "parent/settings" to "부모 설정",
    "parent/backup" to "백업 및 복원", "parent/history" to "변경 이력",
)

@Composable
fun LevelUpRoot(vm: AppViewModel, requestNotificationPermission: () -> Unit) {
    val phase by vm.phase.collectAsStateWithLifecycle()
    when (phase) {
        AppPhase.LOADING -> Box(Modifier.fillMaxSize()) { CircularProgressIndicator(Modifier.padding(64.dp)) }
        AppPhase.ONBOARDING -> OnboardingScreen(onDone = { name, pin -> vm.completeOnboarding(name, pin); requestNotificationPermission() })
        AppPhase.READY -> MainScaffold(vm, requestNotificationPermission)
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScaffold(vm: AppViewModel, requestNotificationPermission: () -> Unit, nav: NavHostController = rememberNavController()) {
    val snackbar = remember { SnackbarHostState() }
    val unlocked by vm.parentUnlocked.collectAsStateWithLifecycle()
    val celebrate by vm.celebrate.collectAsStateWithLifecycle()
    var pinFor by rememberSaveable { mutableStateOf<String?>(null) }
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route ?: "home"
    val isTab = tabs.any { it.route == route }

    LaunchedEffect(Unit) { vm.messages.collect { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(it) } }

    fun goParent(target: String = "parent") {
        if (unlocked) nav.navigate(target) { launchSingleTop = true } else pinFor = target
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            if (isTab) "LEVEL UP KIDS" else titles[route] ?: "",
                            fontWeight = FontWeight.Black,
                            color = if (isTab) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                        )
                    },
                    navigationIcon = {
                        if (!isTab) IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로") }
                    },
                    actions = {
                        if (isTab) {
                            FilledTonalButton(onClick = { goParent() }, modifier = Modifier.testTag("parentButton")) {
                                Icon(Icons.Filled.Lock, null)
                                Text(if (unlocked) " 부모 모드" else " 부모")
                            }
                        } else if (unlocked) {
                            FilledTonalButton(onClick = { vm.lockParent(); nav.popBackStack("home", false) }) { Text("잠그기") }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
            },
            bottomBar = {
                if (isTab) NavigationBar {
                    tabs.forEach { t ->
                        NavigationBarItem(
                            selected = route == t.route,
                            onClick = {
                                nav.navigate(t.route) {
                                    popUpTo("home") { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(t.icon, null) },
                            label = { Text(t.label) },
                            modifier = Modifier.testTag("tab_${t.route}"),
                        )
                    }
                }
            },
            containerColor = MaterialTheme.colorScheme.background,
        ) { padding ->
            NavHost(nav, startDestination = "home", modifier = Modifier.padding(padding)) {
                composable("home") {
                    HomeScreen(vm, onGoMissions = { nav.navigate("missions") }, onGoGame = { nav.navigate("game") }, onGoApprovals = { goParent("parent/approvals") })
                }
                composable("missions") { MissionsScreen(vm) }
                composable("game") { GameTimeScreen(vm, requestNotificationPermission) }
                composable("money") { AllowanceScreen(vm, onUnlock = { pinFor = "money" }) }
                composable("growth") { GrowthScreen(vm, onUnlock = { pinFor = "growth" }) }

                fun guarded(r: String, content: @Composable () -> Unit) = composable(r) {
                    if (unlocked) content() else ParentLockedScreen { pinFor = r }
                }
                guarded("parent") { ParentHomeScreen(vm, onNavigate = { nav.navigate(it) }) }
                guarded("parent/approvals") { ApprovalsScreen(vm) }
                guarded("parent/settlement") { SettlementScreen(vm, onDone = { nav.popBackStack() }) }
                guarded("parent/missions") { MissionManageScreen(vm, onEdit = { nav.navigate("parent/mission/$it") }) }
                composable("parent/mission/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
                    val id = e.arguments?.getLong("id") ?: 0L
                    if (unlocked) MissionEditScreen(vm, id, onDone = { nav.popBackStack() }) else ParentLockedScreen { pinFor = "parent/missions" }
                }
                guarded("parent/settings") { SettingsScreen(vm) }
                guarded("parent/backup") { BackupScreen(vm) }
                guarded("parent/history") { HistoryScreen(vm) }
            }
        }
        StarBurst(celebrate)
    }

    pinFor?.let { target ->
        PinDialog(
            title = "부모 모드",
            verify = vm::verifyPin,
            onDismiss = { pinFor = null },
            onSuccess = {
                vm.unlockParent()
                pinFor = null
                if (target.startsWith("parent") && route != target) nav.navigate(target) { launchSingleTop = true }
            },
        )
    }
}
