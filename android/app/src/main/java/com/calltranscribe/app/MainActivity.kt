package com.calltranscribe.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.calltranscribe.app.cellular.CellularCallManager
import com.calltranscribe.app.cellular.CellularCallState
import com.calltranscribe.app.telecom.DialerCallRegistry
import com.calltranscribe.app.ui.AppViewModel
import com.calltranscribe.app.ui.navigation.Screen
import com.calltranscribe.app.ui.screens.CallDetailScreen
import com.calltranscribe.app.ui.screens.ConsentScreen
import com.calltranscribe.app.ui.screens.HistoryScreen
import com.calltranscribe.app.ui.screens.HomeScreen
import com.calltranscribe.app.ui.screens.InCallScreen
import com.calltranscribe.app.ui.screens.SettingsScreen

class MainActivity : ComponentActivity() {

    private val openInCallState = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        openInCallState.value = intent?.getBooleanExtra(
            com.calltranscribe.app.cellular.CallMonitorService.EXTRA_OPEN_IN_CALL,
            false,
        ) == true

        handleDialIntent(intent)

        setContent {
            val openInCall by openInCallState
            MaterialTheme(colorScheme = darkColorScheme()) {
                CallTranscribeNavHost(openInCall = openInCall)
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(
                com.calltranscribe.app.cellular.CallMonitorService.EXTRA_OPEN_IN_CALL,
                false,
            )
        ) {
            openInCallState.value = true
        }
        handleDialIntent(intent)
    }

    private fun handleDialIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "tel") return
        val number = data.schemeSpecificPart ?: return
        com.calltranscribe.app.telecom.OutgoingCallHelper.placeCall(this, number)
    }
}

@Composable
fun CallTranscribeNavHost(openInCall: Boolean = false) {
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as CallTranscribeApp
    val viewModel: AppViewModel = viewModel(factory = AppViewModel.Factory(app))
    val navController = rememberNavController()

    val consentConfigured by viewModel.consentConfigured.collectAsState()
    val callState by viewModel.callState.collectAsState()
    val transcriptLines by viewModel.transcriptLines.collectAsState()
    val calls by viewModel.calls.collectAsState()
    val monitoringActive by viewModel.monitoringActive.collectAsState()
    val micBlocked by CellularCallManager.micBlocked.collectAsState()

    val startDestination = if (consentConfigured) Screen.Home.route else Screen.Consent.route

    LaunchedEffect(callState, openInCall) {
        when (val state = callState) {
            is CellularCallState.Active, is CellularCallState.Ringing -> {
                if (navController.currentDestination?.route != Screen.InCall.route) {
                    navController.navigate(Screen.InCall.route) {
                        launchSingleTop = true
                    }
                }
            }
            is CellularCallState.Ended -> {
                val callId = state.callId
                if (callId != null) {
                    navController.navigate(Screen.CallDetail.createRoute(callId)) {
                        launchSingleTop = true
                    }
                } else if (navController.currentDestination?.route == Screen.InCall.route) {
                    navController.popBackStack()
                }
            }
            is CellularCallState.Idle -> {
                if (navController.currentDestination?.route == Screen.InCall.route) {
                    navController.popBackStack()
                }
            }
        }
    }

    if (openInCall && callState is CellularCallState.Active) {
        LaunchedEffect(Unit) {
            navController.navigate(Screen.InCall.route) { launchSingleTop = true }
        }
    }

    NavHost(navController = navController, startDestination = startDestination) {
        composable(Screen.Consent.route) {
            ConsentScreen(onConsentConfigured = { mode ->
                viewModel.setConsentMode(mode)
                navController.navigate(Screen.Home.route) {
                    popUpTo(Screen.Consent.route) { inclusive = true }
                }
            })
        }

        composable(Screen.Home.route) {
            HomeScreen(
                recentCalls = calls,
                monitoringActive = monitoringActive,
                onPermissionsGranted = { viewModel.startMonitoring() },
                onNavigateHistory = { navController.navigate(Screen.History.route) },
                onNavigateSettings = { navController.navigate(Screen.Settings.route) },
            )
        }

        composable(Screen.InCall.route) {
            when (val state = callState) {
                is CellularCallState.Active -> {
                    InCallScreen(
                        remoteNumber = state.remoteNumber,
                        transcriptLines = transcriptLines,
                        isCellularMode = true,
                        micBlocked = micBlocked,
                        onEndCall = { DialerCallRegistry.disconnect() },
                    )
                }
                is CellularCallState.Ringing -> {
                    InCallScreen(
                        remoteNumber = CellularCallManager.pendingNumber ?: "Incoming call",
                        transcriptLines = transcriptLines,
                        isCellularMode = true,
                        micBlocked = micBlocked,
                        isIncomingRinging = true,
                        onAnswerCall = { DialerCallRegistry.answer() },
                        onRejectCall = { DialerCallRegistry.reject() },
                    )
                }
                else -> {
                    navController.popBackStack()
                }
            }
        }

        composable(Screen.History.route) {
            HistoryScreen(
                calls = calls,
                onCallClick = { callId ->
                    navController.navigate(Screen.CallDetail.createRoute(callId))
                },
                onBack = { navController.popBackStack() },
            )
        }

        composable(
            route = Screen.CallDetail.route,
            arguments = listOf(navArgument("callId") { type = NavType.StringType }),
        ) { backStackEntry ->
            val callId = backStackEntry.arguments?.getString("callId")
            val call = calls.find { it.id == callId }
            CallDetailScreen(
                call = call,
                loadTranscript = { id -> viewModel.getTranscriptForCall(id) },
                onBack = { navController.popBackStack() },
            )
        }

        composable(Screen.Settings.route) {
            SettingsScreen(
                consentMode = viewModel.getConsentMode(),
                retentionDays = viewModel.getRetentionDays(),
                onConsentModeChange = { viewModel.setConsentMode(it) },
                onRetentionChange = { viewModel.setRetentionDays(it) },
                onDeleteAllData = { viewModel.deleteAllData() },
                onBack = { navController.popBackStack() },
            )
        }
    }
}
