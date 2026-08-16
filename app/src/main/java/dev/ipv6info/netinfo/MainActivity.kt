package dev.ipv6info.netinfo

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import dev.ipv6info.netinfo.ui.App
import dev.ipv6info.netinfo.ui.theme.Ipv6InfoTheme

class MainActivity : ComponentActivity() {

    /**
     * Location is optional and only unlocks the SSID/BSSID; the app is fully usable without it,
     * so it is asked for once and never insisted on.
     */
    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            Ipv6InfoTheme {
                App()
            }
        }
        maybeAskForOptionalPermissions()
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
