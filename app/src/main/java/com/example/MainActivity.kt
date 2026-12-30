package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.AppTab
import com.example.ui.MainViewModel
import com.example.ui.SmartCallRecorderRoot
import com.example.ui.theme.SmartCallRecorderTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleNavigationIntent(intent)

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            SmartCallRecorderTheme(themeMode = settings.themeMode) {
                SmartCallRecorderRoot(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleNavigationIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshCompatibility(runActiveProbe = false)
        viewModel.ensureCallMonitorRunningIfAllowed()
    }

    private fun handleNavigationIntent(intent: Intent?) {
        when (intent?.getStringExtra(EXTRA_NAV_TARGET)) {
            NAV_RECORD -> viewModel.selectTab(AppTab.RECORD)
            NAV_BACKUP -> viewModel.selectTab(AppTab.BACKUP)
            NAV_DEVICE -> viewModel.selectTab(AppTab.DEVICE)
        }
    }

    companion object {
        const val EXTRA_NAV_TARGET = "extra_nav_target"
        const val NAV_RECORD = "nav_record"
        const val NAV_BACKUP = "nav_backup"
        const val NAV_DEVICE = "nav_device"
    }
}
