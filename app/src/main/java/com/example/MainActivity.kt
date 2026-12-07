package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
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
import com.example.notifications.BcpFirebaseMessagingService
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.CredentialManagerHelper
import com.example.ui.screens.AuthenticatedAppScaffold
import com.example.ui.theme.BcpArenaTheme
import com.example.ui.viewmodel.MainViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var deepLinkRouteState = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        deepLinkRouteState.value = intent?.getStringExtra(BcpFirebaseMessagingService.EXTRA_DEEP_LINK_ROUTE)

        val preferencesManager = PreferencesManager(applicationContext)
        val adMobManager = AdMobManager(applicationContext)
        val firestoreDbId = getString(R.string.firestore_database_id)
        val db = FirebaseFirestore.getInstance(firestoreDbId)
        val auth = Firebase.auth

        setContent {
            var currentUserId by remember { mutableStateOf(auth.currentUser?.uid) }
            val scope = rememberCoroutineScope()
            val credentialManager = remember(this) { CredentialManager.create(this) }

            DisposableEffect(auth) {
                val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
                    currentUserId = firebaseAuth.currentUser?.uid
                }
                auth.addAuthStateListener(listener)
                onDispose { auth.removeAuthStateListener(listener) }
            }

            val uid = currentUserId
            if (uid == null) {
                BcpArenaTheme(darkTheme = true) {
                    AuthScreen(
                        onAuthSuccess = {
                            currentUserId = auth.currentUser?.uid
                        }
                    )
                }
            } else {
                key(uid) {
                    val mainVm: MainViewModel = viewModel(
                        key = uid,
                        factory = object : ViewModelProvider.Factory {
                            @Suppress("UNCHECKED_CAST")
                            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                                return MainViewModel(
                                    db = db,
                                    auth = auth,
                                    currentUserId = uid,
                                    preferencesManager = preferencesManager
                                ) as T
                            }
                        }
                    )

                    AuthenticatedAppScaffold(
                        currentUserId = uid,
                        db = db,
                        auth = auth,
                        adMobManager = adMobManager,
                        mainViewModel = mainVm,
                        initialDeepLink = deepLinkRouteState.value,
                        onClearDeepLink = { deepLinkRouteState.value = null },
                        onSignOut = {
                            CredentialManagerHelper.signOut(credentialManager, scope) {
                                currentUserId = null
                            }
                        }
                    )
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
