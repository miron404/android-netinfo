package dev.ipv6info.netinfo

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import dev.ipv6info.netinfo.ui.App
import dev.ipv6info.netinfo.ui.AppViewModel
import dev.ipv6info.netinfo.ui.theme.Ipv6InfoTheme

class MainActivity : ComponentActivity() {

    // Same instance the composition gets from viewModel(), since both resolve against this
    // activity's ViewModelStore.
    private val viewModel: AppViewModel by viewModels()

    /**
     * Location is optional and only unlocks the SSID/BSSID; the phone permission unlocks the
     * per-SIM details. The app is fully usable without either, so they are asked for once and
     * never insisted on — but the first capture happens before the dialog is answered, so the
     * result has to trigger a re-read or the SIM data stays missing until a manual refresh.
     */
    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
            if (granted.values.any { it }) viewModel.refresh()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            Ipv6InfoTheme {
                App(viewModel)
            }
        }
        maybeAskForOptionalPermissions()
    }

    override fun onResume() {
        super.onResume()
        // Coming back from Settings after switching the data SIM should show the new state.
        viewModel.refresh()
    }

    private fun maybeAskForOptionalPermissions() {
        val prefs = getSharedPreferences("ipv6-info", MODE_PRIVATE)
        if (prefs.getBoolean("asked_optional_permissions", false)) return
        prefs.edit().putBoolean("asked_optional_permissions", true).apply()
        val wanted = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(Manifest.permission.READ_PHONE_STATE)
            }
        }
        permissionLauncher.launch(wanted.toTypedArray())
    }
}
