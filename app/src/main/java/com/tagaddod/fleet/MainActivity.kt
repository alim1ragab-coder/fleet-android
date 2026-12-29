package com.tagaddod.fleet

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.tagaddod.fleet.data.Store
import com.tagaddod.fleet.ui.FleetTheme
import com.tagaddod.fleet.ui.AnalysisScreen
import com.tagaddod.fleet.ui.AdminScreen
import com.tagaddod.fleet.ui.BasculeScreen
import com.tagaddod.fleet.ui.ExtraDayScreen
import com.tagaddod.fleet.ui.NewTripScreen
import com.tagaddod.fleet.ui.RecordsScreen
import com.tagaddod.fleet.ui.RepAnalysesScreen
import com.tagaddod.fleet.ui.RepExitScreen
import com.tagaddod.fleet.ui.SettlementScreen
import com.tagaddod.fleet.ui.DailyClosingScreen
import com.tagaddod.fleet.ui.DispatchScreen
import com.tagaddod.fleet.ui.LocationsScreen
import com.tagaddod.fleet.ui.HomeScreen
import com.tagaddod.fleet.ui.LoginScreen

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = Store.get(this)
        setContent {
            FleetTheme {
                var signedIn by remember { mutableStateOf(store.token != null) }
                var screen by remember { mutableStateOf("home") }
                val askPermissions = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { }

                LaunchedEffect(Unit) {
                    val wanted = mutableListOf<String>()
                    if (!granted(Manifest.permission.ACCESS_FINE_LOCATION)) {
                        wanted += Manifest.permission.ACCESS_FINE_LOCATION
                        wanted += Manifest.permission.ACCESS_COARSE_LOCATION
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        !granted(Manifest.permission.POST_NOTIFICATIONS)
                    ) {
                        wanted += Manifest.permission.POST_NOTIFICATIONS
                    }
                    if (wanted.isNotEmpty()) askPermissions.launch(wanted.toTypedArray())
                }

                if (signedIn && screen == "admin") {
                    AdminScreen(store = store, onBack = { screen = "home" })
                } else if (signedIn && screen == "analyses") {
                    RepAnalysesScreen(store = store, onBack = { screen = "home" })
                } else if (signedIn && screen == "settlement") {
                    SettlementScreen(store = store, onBack = { screen = "home" })
                } else if (signedIn && screen == "records") {
                    RecordsScreen(store = store, onBack = { screen = "home" })
                } else if (signedIn && screen == "dispatch") {
                    DispatchScreen(store = store, onBack = { screen = "home" })
                } else if (signedIn && screen == "locations") {
                    LocationsScreen(store = store, onBack = { screen = "home" })
                } else if (signedIn && screen == "repexit") {
                    RepExitScreen(store = store, onBack = { screen = "home" })
                } else if (signedIn && screen == "extra") {
                    ExtraDayScreen(store = store, onBack = { screen = "home" })
                } else if (signedIn && screen == "trip") {
                    NewTripScreen(store = store, onBack = { screen = "home" })
                } else if (signedIn && screen == "bascule") {
                    BasculeScreen(store = store, onBack = { screen = "home" })
                } else if (signedIn && screen == "closing") {
                    DailyClosingScreen(store = store, onBack = { screen = "home" })
                } else if (signedIn && screen == "analysis") {
                    AnalysisScreen(store = store, onBack = { screen = "home" })
                } else if (signedIn) {
                    HomeScreen(
                        store = store,
                        onSignedOut = { signedIn = false },
                        onOpenAnalysis = { screen = "analysis" },
                        onOpenClosing = { screen = "closing" },
                        onOpenBascule = { screen = "bascule" },
                        onOpenTrip = { screen = "trip" },
                        onOpenExtra = { screen = "extra" },
                        onOpenRepExit = { screen = "repexit" },
                        onOpenRecords = { screen = "records" },
                        onOpenSettlement = { screen = "settlement" },
                        onOpenAnalyses = { screen = "analyses" },
                        onOpenAdmin = { screen = "admin" },
                        onOpenDispatch = { screen = "dispatch" },
                        onOpenLocations = { screen = "locations" }
                    )
                } else {
                    LoginScreen(onSignedIn = { signedIn = true })
                }
            }
        }
    }

    private fun granted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
}
