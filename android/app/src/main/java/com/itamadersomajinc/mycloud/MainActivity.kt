package com.itamadersomajinc.mycloud

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.fragment.app.FragmentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import com.itamadersomajinc.mycloud.ui.AppRoot
import com.itamadersomajinc.mycloud.ui.AppViewModel
import com.itamadersomajinc.mycloud.ui.LibraryViewModel
import com.itamadersomajinc.mycloud.ui.SettingsViewModel
import com.itamadersomajinc.mycloud.ui.VaultViewModel
import com.itamadersomajinc.mycloud.ui.theme.TeleVaultTheme

class MainActivity : FragmentActivity() {

    private val container by lazy { (application as TeleVaultApp).container }

    private val factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T = when {
            modelClass.isAssignableFrom(AppViewModel::class.java) -> AppViewModel(container) as T
            modelClass.isAssignableFrom(LibraryViewModel::class.java) -> LibraryViewModel(container) as T
            modelClass.isAssignableFrom(VaultViewModel::class.java) -> VaultViewModel(container) as T
            modelClass.isAssignableFrom(SettingsViewModel::class.java) -> SettingsViewModel(container) as T
            else -> error("Unknown ViewModel ${modelClass.name}")
        }
    }

    private val appViewModel: AppViewModel by viewModels { factory }

    private var onPermissionResult: (() -> Unit)? = null

    private val mediaPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { onPermissionResult?.invoke() }

    private fun requestMediaPermissions() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val needed = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.READ_MEDIA_IMAGES)
                add(Manifest.permission.READ_MEDIA_VIDEO)
                add(Manifest.permission.READ_MEDIA_AUDIO)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                }
            } else {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.filter {
            ContextCompat.checkSelfPermission(this, it) != android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (needed.isNotEmpty()) mediaPermissionLauncher.launch(needed.toTypedArray())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TeleVaultTheme {
                AppRoot(
                    appViewModel = appViewModel,
                    container = container,
                    requestPermissions = ::requestMediaPermissions
                )
            }
        }
    }
}
