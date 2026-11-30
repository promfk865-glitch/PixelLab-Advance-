package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.navigation.PixelCraftNavHost
import com.example.ui.theme.PixelCraftTheme
import com.example.ui.viewmodel.StudioViewModel

class MainActivity : ComponentActivity() {
    private var studioViewModelRef: StudioViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before UI or ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        // STEP 2: Render Compose UI
        setContent {
            val studioViewModel: StudioViewModel = viewModel()
            studioViewModelRef = studioViewModel
            val editorMode by studioViewModel.editorMode.collectAsStateWithLifecycle()
            val darkTheme by studioViewModel.darkTheme.collectAsStateWithLifecycle()
            val savedProjects by studioViewModel.savedProjects.collectAsStateWithLifecycle()

            PixelCraftTheme(darkTheme = darkTheme) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    PixelCraftNavHost(
                        viewModel = studioViewModel,
                        editorMode = editorMode,
                        darkTheme = darkTheme,
                        savedProjects = savedProjects
                    )
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        studioViewModelRef?.onAppBackgrounded()
    }
}
