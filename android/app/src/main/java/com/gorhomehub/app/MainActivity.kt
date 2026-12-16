package com.gorhomehub.app

import android.Manifest
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gorhomehub.app.ui.HubApp
import com.gorhomehub.app.ui.HubTheme

class MainActivity : ComponentActivity() {
    private val notifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onStart() {
        super.onStart()
        val app = application as GorHomeHubApp
        if (app.session.isLoggedIn) {
            runCatching { PresenceWatchService.start(app) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) {
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val app = application as GorHomeHubApp
        enableEdgeToEdge(
            statusBarStyle = barStyle(app.session.darkTheme),
            navigationBarStyle = barStyle(app.session.darkTheme),
        )
        setContent {
            val vm: HubViewModel = viewModel(factory = HubViewModel.factory(app))
            val dark = vm.state.darkTheme
            SideEffect {
                enableEdgeToEdge(
                    statusBarStyle = barStyle(dark),
                    navigationBarStyle = barStyle(dark),
                )
            }
            HubTheme(dark = dark) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    HubApp(vm)
                }
            }
        }
    }
}

private fun barStyle(dark: Boolean): SystemBarStyle {
    return if (dark) {
        SystemBarStyle.dark(Color.TRANSPARENT)
    } else {
        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
    }
}
