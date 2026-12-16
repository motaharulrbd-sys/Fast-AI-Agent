package ai.antigem.fastai

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import ai.antigem.fastai.data.local.AppSettings
import ai.antigem.fastai.data.voice.VoiceManager
import ai.antigem.fastai.ui.components.EntrySplash
import ai.antigem.fastai.ui.components.AppDrawerContent
import ai.antigem.fastai.ui.components.AppMenu
import ai.antigem.fastai.ui.components.BottomNavigationBar
import ai.antigem.fastai.ui.i18n.AppStrings
import ai.antigem.fastai.ui.screens.ApiManagementScreen
import ai.antigem.fastai.ui.screens.AuthScreen
import ai.antigem.fastai.ui.screens.CharacterSelectionScreen
import ai.antigem.fastai.ui.screens.ChatScreen
import ai.antigem.fastai.ui.screens.CodingScreen
import ai.antigem.fastai.ui.screens.DocumentScreen
import ai.antigem.fastai.ui.screens.HelpCenterScreen
import ai.antigem.fastai.ui.screens.HomeScreen
import ai.antigem.fastai.ui.screens.ImageStudioScreen
import ai.antigem.fastai.data.voice.VoiceSessionState
import ai.antigem.fastai.ui.screens.MemoryScreen
import ai.antigem.fastai.ui.screens.NotificationsScreen
import ai.antigem.fastai.ui.screens.SettingsScreen
import ai.antigem.fastai.ui.screens.ToolsScreen
import ai.antigem.fastai.ui.screens.WebsiteBuilderScreen
import ai.antigem.fastai.ui.screens.AboutScreen
import ai.antigem.fastai.ui.screens.CallHistoryScreen
import ai.antigem.fastai.ui.screens.HistoryScreen
import ai.antigem.fastai.ui.screens.ModelsScreen
import ai.antigem.fastai.ui.screens.OnboardingScreen
import ai.antigem.fastai.ui.screens.PrivacyScreen
import ai.antigem.fastai.ui.screens.ProfileScreen
import ai.antigem.fastai.ui.screens.ResearchScreen
import ai.antigem.fastai.ui.screens.WriterScreen
import ai.antigem.fastai.ui.theme.BackgroundDark
import ai.antigem.fastai.ui.theme.FastAiTheme
import ai.antigem.fastai.ui.theme.SurfaceDark
import ai.antigem.fastai.viewmodel.AdminConfigViewModel
import ai.antigem.fastai.viewmodel.AuthViewModel
import ai.antigem.fastai.viewmodel.ChatViewModel
import ai.antigem.fastai.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch

/** Process-wide gate: the entry splash plays once per cold start only. */
private object EntrySplashGate {
    var shown = false
}

@Composable
fun FastAiApp(
    // Terminal / Linux / Code Editor / AI Agents are the real FastCode systems, not
    // Fast AI placeholder screens: those routes hand over to the host activity,
    // which opens the matching FastCode screen (see FastAiActivity).
    onOpenFastCode: (String) -> Unit = {},
    navController: NavHostController = rememberNavController(),
    authViewModel: AuthViewModel = viewModel(),
    chatViewModel: ChatViewModel = viewModel(),
    settingsViewModel: SettingsViewModel = viewModel(),
    adminConfigViewModel: AdminConfigViewModel = viewModel()
) {
    // App preferences (character, theme, language, profile photo) — plain
    // persisted settings, readable from every screen and service.
    val appContext = LocalContext.current.applicationContext
    DisposableEffect(appContext) {
        AppSettings.init(appContext)
        onDispose { }
    }
    val themeMode by AppSettings.themeMode.collectAsState()
    val appLanguage by AppSettings.appLanguage.collectAsState()
    val appStrings = AppStrings.of(appLanguage)

    // Admin-panel remote config (announcement + feature flags). Defaults keep
    // everything working offline / before the panel is set up.
    val announcement by adminConfigViewModel.announcement.collectAsState()
    val featureFlags by adminConfigViewModel.features.collectAsState()
    val announcements by adminConfigViewModel.announcements.collectAsState()
    val updateState by adminConfigViewModel.update.collectAsState()
    val notifLastSeen by AppSettings.notificationsLastSeen.collectAsState()
    val unreadNotifications = announcements.count { it.timestamp > notifLastSeen }

    // Track foreground/background so the floating avatar overlay only takes
    // over while the app itself is not on screen.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> VoiceSessionState.setAppInForeground(true)
                Lifecycle.Event.ON_STOP -> VoiceSessionState.setAppInForeground(false)
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Ban enforcement: if the persisted session was revoked at startup
    // (account banned in the admin panel), leave whatever screen we are on
    // and land on the auth screen, which shows the suspended message.
    val authState by authViewModel.uiState.collectAsState()
    // v2.2.1: restore account-saved API keys on login/app start
    // (logout/reinstall/new phone + same Gmail -> keys come back).
    LaunchedEffect(authState.currentUser?.uid) {
        if (authState.currentUser != null) {
            ai.antigem.fastai.data.repository.KeyVaultSync.restoreOnLogin(
                ai.antigem.fastai.data.local.SecureStorage(appContext)
            )
        }
    }
    LaunchedEffect(authState.sessionRevoked) {
        if (authState.sessionRevoked) {
            chatViewModel.clearSession()
            navController.navigate("auth") {
                popUpTo(0) { inclusive = true }
            }
            authViewModel.consumeSessionRevoked()
        }
    }

    FastAiTheme(themeMode = themeMode) {
        // Entry animation on cold start only (tap-to-skip is handled
        // inside EntrySplash); rememberSaveable + the process gate keep
        // it from replaying on rotation or when returning to the app.
        var showEntrySplash by rememberSaveable {
            mutableStateOf(!EntrySplashGate.shown)
        }
        Box(modifier = Modifier.fillMaxSize()) {
        val navBackStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = navBackStackEntry?.destination?.route ?: "auth"

        // v2.0 chat-first: no bottom navigation clutter (big-app style).
        // Home/Tools/Settings live in the drawer; chat is the home screen.
        val showBottomBar = false

        // App-level navigation drawer (opened by the top-left hamburger via
        // AppMenu). Gestures are off: ChatScreen owns a swipe drawer of its
        // own for conversations, and the two must not fight.
        val appDrawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
        val appScope = rememberCoroutineScope()
        DisposableEffect(appDrawerState) {
            AppMenu.opener = { appScope.launch { appDrawerState.open() } }
            onDispose { AppMenu.opener = null }
        }
        val settingsStateForDrawer by settingsViewModel.uiState.collectAsState()

        ModalNavigationDrawer(
            drawerState = appDrawerState,
            gesturesEnabled = false,
            drawerContent = {
                ModalDrawerSheet(
                    drawerContainerColor = SurfaceDark,
                    modifier = Modifier.padding(0.dp)
                ) {
                    AppDrawerContent(
                        strings = appStrings,
                        displayName = settingsStateForDrawer.userProfile.displayName,
                        email = settingsStateForDrawer.userProfile.email,
                        currentRoute = currentRoute,
                        unreadNotifications = unreadNotifications,
                        onNavigate = { route ->
                            appScope.launch { appDrawerState.close() }
                            if (route != currentRoute) {
                                navController.navigate(route) {
                                    popUpTo("home") { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        }
                    )
                }
            }
        ) {
        Scaffold(
            bottomBar = {
                if (showBottomBar) {
                    BottomNavigationBar(
                        currentRoute = currentRoute,
                        onNavigate = { route ->
                            if (route != currentRoute) {
                                navController.navigate(route) {
                                    popUpTo("home") { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        },
                        onMicClick = {
                            // Centre mic button = voice session toggle. Go to
                            // Chat (where the permission flow lives) and ask
                            // ChatScreen to run its normal voice start/stop
                            // path — the same one the "🎙 Voice" pill uses.
                            // It must never send a chat message.
                            if (currentRoute != "chat") {
                                navController.navigate("chat") {
                                    popUpTo("home") { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                            VoiceSessionState.requestVoiceStart()
                        }
                    )
                }
            },
            containerColor = BackgroundDark,
            // Edge-to-edge (enableEdgeToEdge in MainActivity): the root
            // Scaffold owns the system-bar insets — content is padded below
            // the status bar, and above the system navigation bar whenever
            // the bottom bar is hidden. The custom BottomNavigationBar adds
            // its own navigationBarsPadding for when it is shown.
            contentWindowInsets = WindowInsets.systemBars,
            modifier = Modifier.fillMaxSize()
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(BackgroundDark)
            ) {
                NavHost(
                    navController = navController,
                    startDestination = when {
                        authViewModel.uiState.value.currentUser != null -> "chat"
                        !appContext.getSharedPreferences("fastai_ui", 0)
                            .getBoolean("onboarding_done", false) -> "onboarding"
                        else -> "auth"
                    }
                ) {
                    composable("onboarding") {
                        OnboardingScreen(onDone = {
                            appContext.getSharedPreferences("fastai_ui", 0)
                                .edit().putBoolean("onboarding_done", true).apply()
                            navController.navigate("auth") {
                                popUpTo("onboarding") { inclusive = true }
                            }
                        })
                    }

                    composable("auth") {
                        AuthScreen(
                            authViewModel = authViewModel,
                            onAuthSuccess = {
                                authViewModel.uiState.value.currentUser?.let { user ->
                                    chatViewModel.setUserId(user.uid)
                                }
                                settingsViewModel.loadData()
                                navController.navigate("chat") {
                                    popUpTo("auth") { inclusive = true }
                                }
                            }
                        )
                    }

                    composable("home") {
                        HomeScreen(
                            chatViewModel = chatViewModel,
                            settingsViewModel = settingsViewModel,
                            onNavigateToChat = { navController.navigate("chat") },
                            onNavigateToTools = { navController.navigate("tools") },
                            onNavigateToSettings = { navController.navigate("settings") },
                            onNavigateToApiManagement = { navController.navigate("api_management") },
                            onNavigateToCoding = { navController.navigate("coding") },
                            onNavigateToImageStudio = { navController.navigate("image_studio") },
                            onNavigateToDocument = { navController.navigate("document") },
                            onNavigateToMemory = { navController.navigate("memory") },
                            announcement = announcement,
                            onNavigateToWebsiteBuilder = { navController.navigate("website_builder") },
                            onNavigateToNotifications = { navController.navigate("notifications") },
                            unreadNotifications = unreadNotifications
                        )
                    }

                    composable("chat") {
                        ChatScreen(
                            chatViewModel = chatViewModel,
                            onNavigateToSettings = { navController.navigate("settings") },
                            onNavigateToApiManagement = { navController.navigate("api_management") },
                            voiceAvatarEnabled = featureFlags.floatingAvatar,
                            announcement = announcement,
                            onNavigateToNotifications = { navController.navigate("notifications") },
                            onNavigateToCharacters = { navController.navigate("characters") },
                            onNavigateToImageStudio = { navController.navigate("image_studio") },
                            onNavigateToTools = { navController.navigate("tools") },
                            unreadNotifications = unreadNotifications,
                            onNavigate = { route -> navController.navigate(route) }
                        )
                    }

                    composable("characters") {
                        CharacterSelectionScreen(
                            onBack = { navController.popBackStack() },
                            onSelect = { character ->
                                // Make it the active assistant, speak its
                                // welcome in its own voice, and go to the
                                // live conversation screen. If a voice
                                // session is already running it keeps
                                // running (no disconnect, context kept);
                                // otherwise start one so the character
                                // appears live.
                                AppSettings.setActiveCharacterId(character.id)
                                // No phone-TTS welcome (old voice): the
                                // Live session greets in the smooth
                                // Gemini Live voice after connecting.
                                navController.navigate("chat") {
                                    popUpTo("home") { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                                if (!VoiceSessionState.isSessionActive.value) {
                                    VoiceSessionState.requestVoiceStart()
                                }
                            }
                        )
                    }

                    composable("notifications") {
                        NotificationsScreen(
                            announcements = announcements,
                            onNavigateBack = { navController.popBackStack() }
                        )
                    }

                    composable("help_center") {
                        HelpCenterScreen(
                            onNavigateBack = { navController.popBackStack() }
                        )
                    }

                    composable("tools") {
                        ToolsScreen(
                            chatViewModel = chatViewModel,
                            onNavigateToChat = { navController.navigate("chat") },
                            onNavigateToSettings = { navController.navigate("settings") },
                            onNavigateToCoding = { navController.navigate("coding") },
                            onNavigateToImageStudio = { navController.navigate("image_studio") },
                            onNavigateToDocument = { navController.navigate("document") },
                            onNavigateToMemory = { navController.navigate("memory") },
                            onNavigateToWebsiteBuilder = { navController.navigate("website_builder") },
                            websiteBuilderEnabled = featureFlags.websiteBuilder,
                            onNavigate = { route -> navController.navigate(route) }
                        )
                    }

                    composable("website_builder") {
                        WebsiteBuilderScreen(
                            onNavigateBack = { navController.popBackStack() },
                            onNavigateToSettings = { navController.navigate("settings") },
                            onNavigateToApiHub = { navController.navigate("api_management") },
                            initialMode = ai.antigem.fastai.viewmodel.BuilderMode.WEBSITE
                        )
                    }

                    composable("app_builder") {
                        WebsiteBuilderScreen(
                            onNavigateBack = { navController.popBackStack() },
                            onNavigateToSettings = { navController.navigate("settings") },
                            onNavigateToApiHub = { navController.navigate("api_management") },
                            initialMode = ai.antigem.fastai.viewmodel.BuilderMode.ANDROID
                        )
                    }

                    composable("coding") {
                        CodingScreen(
                            chatViewModel = chatViewModel,
                            onNavigateBack = { navController.popBackStack() },
                            onNavigateToSettings = { navController.navigate("settings") }
                        )
                    }

                    composable("image_studio") {
                        ImageStudioScreen(
                            chatViewModel = chatViewModel,
                            onNavigateBack = { navController.popBackStack() },
                            onNavigateToSettings = { navController.navigate("settings") },
                            onNavigateToChat = { navController.navigate("chat") },
                            onNavigateToApiKeys = { navController.navigate("api_management") }
                        )
                    }

                    composable("document") {
                        DocumentScreen(
                            chatViewModel = chatViewModel,
                            onNavigateBack = { navController.popBackStack() },
                            onNavigateToSettings = { navController.navigate("settings") },
                            onNavigateToChat = { navController.navigate("chat") }
                        )
                    }

                    composable("memory") {
                        MemoryScreen(
                            chatViewModel = chatViewModel,
                            onNavigateBack = { navController.popBackStack() },
                            onNavigateToSettings = { navController.navigate("settings") }
                        )
                    }

                    composable("settings") {
                        SettingsScreen(
                            settingsViewModel = settingsViewModel,
                            onNavigateToApiManagement = { navController.navigate("api_management") },
                            onNavigateToMemory = { navController.navigate("memory") },
                            onNavigateToHelpCenter = { navController.navigate("help_center") },
                            onNavigateToNotifications = { navController.navigate("notifications") },
                            onNavigateToCharacters = { navController.navigate("characters") },
                            onNavigate = { route ->
                                if (route == "voice") {
                                    navController.navigate("chat")
                                    VoiceSessionState.requestVoiceStart()
                                } else {
                                    navController.navigate(route)
                                }
                            },
                            unreadNotifications = unreadNotifications,
                            onNavigateBack = { navController.popBackStack() },
                            onLoggedOut = {
                                authViewModel.checkSession()
                                chatViewModel.clearSession()
                                navController.navigate("auth") {
                                    popUpTo(0) { inclusive = true }
                                }
                            }
                        )
                    }

                    composable("writer") {
                        WriterScreen(
                            chatViewModel = chatViewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable("research") {
                        ResearchScreen(
                            chatViewModel = chatViewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable("models") {
                        ModelsScreen(
                            chatViewModel = chatViewModel,
                            onBack = { navController.popBackStack() },
                            onOpenApiHub = { navController.navigate("api_management") }
                        )
                    }
                    composable("history") {
                        HistoryScreen(
                            chatViewModel = chatViewModel,
                            onBack = { navController.popBackStack() },
                            onOpenChat = { navController.navigate("chat") }
                        )
                    }
                    composable("calls") {
                        CallHistoryScreen(onBack = { navController.popBackStack() })
                    }
                    composable("profile") {
                        ProfileScreen(
                            settingsViewModel = settingsViewModel,
                            chatViewModel = chatViewModel,
                            onBack = { navController.popBackStack() },
                            onEditProfile = { navController.navigate("settings") }
                        )
                    }
                    composable("privacy") {
                        PrivacyScreen(onBack = { navController.popBackStack() })
                    }
                    composable("about") {
                        AboutScreen(onBack = { navController.popBackStack() })
                    }
                    // The real systems live in FastCode (Linux download/setup, the agents
                    // installed inside it, terminal, editor): hand over, never a copy.
                    listOf("terminal", "linux_server", "code_editor", "ai_agents").forEach { route ->
                        composable(route) {
                            LaunchedEffect(route) { onOpenFastCode(route) }
                        }
                    }
                    composable("api_management") {
                        ApiManagementScreen(
                            settingsViewModel = settingsViewModel,
                            onNavigateBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
        }
        // Auto-update prompt (admin panel publishes config/update).
        ai.antigem.fastai.ui.components.UpdatePrompt(updateState)
        if (showEntrySplash) {
            EntrySplash(onDone = {
                EntrySplashGate.shown = true
                showEntrySplash = false
            })
        }
        }
    }
}
