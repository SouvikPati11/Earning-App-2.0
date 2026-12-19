package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.AdMobManager
import com.example.core.PreferencesManager
import com.example.core.ThemePreference
import com.example.core.UnifiedAdsManager
import com.example.core.UserPreferences
import com.example.data.model.AppConfigPayload
import com.example.data.referral.InstallReferrerHelper
import com.example.data.repository.AdminRepository
import com.example.data.repository.AuthRepository
import com.example.notifications.BcpFirebaseMessagingService
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.CredentialManagerHelper
import com.example.ui.auth.LoginViewModel
import com.example.ui.auth.OnboardingScreen
import com.example.ui.screens.AuthenticatedAppScaffold
import com.example.ui.theme.AccentThemePreset
import com.example.ui.theme.BcpArenaTheme
import com.example.ui.viewmodel.MainViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var deepLinkRouteState = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        deepLinkRouteState.value = intent?.getStringExtra(BcpFirebaseMessagingService.EXTRA_DEEP_LINK_ROUTE)

        val bcpApp = application as? BcpArenaApplication
        val preferencesManager = bcpApp?.preferencesManager ?: PreferencesManager(applicationContext)
        InstallReferrerHelper.captureIfNeededAsync(applicationContext, preferencesManager)
        val analyticsRepo = bcpApp?.adAnalyticsRepository
        val adMobManager = bcpApp?.adMobManager ?: AdMobManager(applicationContext) { network, format, placement, eventType, unitId, errCode, errMsg ->
            analyticsRepo?.logEvent(
                network = network,
                format = format,
                placement = placement,
                eventType = eventType,
                unitId = unitId,
                errorCode = errCode,
                errorMessage = errMsg
            )
        }
        val unifiedAdsManager = bcpApp?.unifiedAdsManager ?: UnifiedAdsManager(applicationContext, adMobManager, analyticsRepo)
        val appOpenAdManager = bcpApp?.appOpenAdManager
        val firestoreDbId = getString(R.string.firestore_database_id)
        val db = FirebaseFirestore.getInstance(firestoreDbId)
        val auth = Firebase.auth
        val adminConfigRepo = AdminRepository(db, auth)

        setContent {
            var currentUserId by remember { mutableStateOf(auth.currentUser?.uid) }
            var showNewUserOnboarding by remember { mutableStateOf(false) }
            val scope = rememberCoroutineScope()
            val credentialManager = remember(this) { CredentialManager.create(this) }
            val prefs by preferencesManager.preferencesFlow.collectAsState(initial = UserPreferences())
            val appConfigFlow = remember(currentUserId) {
                if (currentUserId != null) {
                    adminConfigRepo.observeAppConfig().catch { emit(AppConfigPayload()) }
                } else {
                    flowOf(AppConfigPayload())
                }
            }
            val appConfig by appConfigFlow.collectAsState(initial = AppConfigPayload())
            val useDarkTheme = when (prefs.themePreference) {
                ThemePreference.SYSTEM -> isSystemInDarkTheme()
                ThemePreference.DARK -> true
                ThemePreference.LIGHT -> false
            }
            val accentPreset = remember(appConfig.accentThemePreset) {
                AccentThemePreset.fromId(appConfig.accentThemePreset)
            }

            DisposableEffect(auth) {
                val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
                    currentUserId = firebaseAuth.currentUser?.uid
                }
                auth.addAuthStateListener(listener)
                onDispose { auth.removeAuthStateListener(listener) }
            }

            BcpArenaTheme(
                darkTheme = useDarkTheme,
                accentPreset = accentPreset
            ) {
                val uid = currentUserId
                AnimatedContent(
                    targetState = Triple(uid, showNewUserOnboarding, prefs.onboardingCompleted),
                    label = "root_auth_transition"
                ) { (activeUid, pendingOnboarding, completedOnboarding) ->
                    when {
                        activeUid == null -> {
                            val loginVm: LoginViewModel = viewModel(
                                key = "login_vm",
                                factory = object : ViewModelProvider.Factory {
                                    @Suppress("UNCHECKED_CAST")
                                    override fun <T : ViewModel> create(modelClass: Class<T>): T {
                                        return LoginViewModel(
                                            authRepository = AuthRepository(db, auth),
                                            preferencesManager = preferencesManager
                                        ) as T
                                    }
                                }
                            )
                            AuthScreen(
                                loginViewModel = loginVm,
                                onAuthenticated = { isNewUser ->
                                    showNewUserOnboarding = isNewUser && !prefs.onboardingCompleted
                                    currentUserId = auth.currentUser?.uid
                                }
                            )
                        }

                        pendingOnboarding && !completedOnboarding -> {
                            OnboardingScreen(
                                onFinish = {
                                    showNewUserOnboarding = false
                                    scope.launch {
                                        preferencesManager.setOnboardingCompleted(true)
                                    }
                                }
                            )
                        }

                        else -> {
                            key(activeUid) {
                                val mainVm: MainViewModel = viewModel(
                                    key = activeUid,
                                    factory = object : ViewModelProvider.Factory {
                                        @Suppress("UNCHECKED_CAST")
                                        override fun <T : ViewModel> create(modelClass: Class<T>): T {
                                            return MainViewModel(
                                                db = db,
                                                auth = auth,
                                                currentUserId = activeUid,
                                                preferencesManager = preferencesManager
                                            ) as T
                                        }
                                    }
                                )

                                AuthenticatedAppScaffold(
                                    currentUserId = activeUid,
                                    db = db,
                                    auth = auth,
                                    adMobManager = adMobManager,
                                    unifiedAdsManager = unifiedAdsManager,
                                    preferencesManager = preferencesManager,
                                    appOpenAdManager = appOpenAdManager,
                                    mainViewModel = mainVm,
                                    initialDeepLink = deepLinkRouteState.value,
                                    onClearDeepLink = { deepLinkRouteState.value = null },
                                    onSignOut = {
                                        appOpenAdManager?.isUserSignedIn = false
                                        showNewUserOnboarding = false
                                        CredentialManagerHelper.signOut(credentialManager, scope) {
                                            currentUserId = null
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val route = intent.getStringExtra(BcpFirebaseMessagingService.EXTRA_DEEP_LINK_ROUTE)
        if (!route.isNullOrBlank()) {
            deepLinkRouteState.value = route
        }
    }
}
