package com.example.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.ui.screens.DecomposerScreen
import com.example.ui.screens.EditorScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ObjectRemoverScreen
import com.example.ui.screens.TemplatesScreen
import com.example.ui.viewmodel.StudioViewModel

object Routes {
    const val HOME = "home"
    const val TEMPLATES = "templates"
    const val EDITOR = "editor"
    const val DECOMPOSER = "decomposer"
    const val REMOVER = "remover"
}

@Composable
fun PixelCraftNavHost(
    viewModel: StudioViewModel,
    editorMode: com.example.model.EditorMode,
    darkTheme: Boolean,
    savedProjects: List<com.example.data.local.ProjectSummary>
) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = Routes.HOME
    ) {
        composable(Routes.HOME) {
            HomeScreen(
                editorMode = editorMode,
                darkTheme = darkTheme,
                savedProjects = savedProjects,
                renderer = viewModel.renderer,
                onToggleMode = { viewModel.toggleEditorMode() },
                onToggleTheme = { viewModel.toggleDarkTheme() },
                onNewProject = { templateKey ->
                    viewModel.startNewProject(templateKey) {
                        navController.navigate(Routes.EDITOR)
                    }
                },
                onOpenTemplates = {
                    navController.navigate(Routes.TEMPLATES)
                },
                onOpenDecomposer = {
                    navController.navigate(Routes.DECOMPOSER)
                },
                onOpenRemover = {
                    navController.navigate(Routes.REMOVER)
                },
                onImportPhotoToEditor = { uri ->
                    viewModel.startProjectWithImportedPhoto(uri) {
                        navController.navigate(Routes.EDITOR)
                    }
                },
                onImportPhotoToShape = { uri ->
                    viewModel.startProjectWithImportedPhoto(uri, openShapeStudio = true) {
                        navController.navigate(Routes.EDITOR)
                    }
                },
                onImportPlpFile = { uri ->
                    viewModel.importPlpProject(uri) {
                        navController.navigate(Routes.EDITOR)
                    }
                },
                onOpenSavedProject = { id ->
                    viewModel.openSavedProject(id) {
                        navController.navigate(Routes.EDITOR)
                    }
                },
                onDeleteSavedProject = { id ->
                    viewModel.deleteSavedProject(id)
                }
            )
        }

        composable(Routes.TEMPLATES) {
            TemplatesScreen(
                renderer = viewModel.renderer,
                onNavigateBack = { navController.popBackStack() },
                onSelectTemplate = { templateId ->
                    viewModel.startNewProject(templateId) {
                        navController.navigate(Routes.EDITOR)
                    }
                }
            )
        }

        composable(Routes.EDITOR) {
            EditorScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onOpenDecomposerForLayer = { layer ->
                    viewModel.loadDecomposerFromEditorLayer(layer)
                    navController.navigate(Routes.DECOMPOSER)
                },
                onOpenRemoverForLayer = { layer ->
                    viewModel.loadRemoverFromEditorLayer(layer)
                    navController.navigate(Routes.REMOVER)
                }
            )
        }

        composable(Routes.DECOMPOSER) {
            DecomposerScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onOpenInEditor = {
                    navController.navigate(Routes.EDITOR) {
                        popUpTo(Routes.HOME)
                    }
                }
            )
        }

        composable(Routes.REMOVER) {
            ObjectRemoverScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onAppliedToEditor = {
                    if (navController.previousBackStackEntry?.destination?.route == Routes.EDITOR) {
                        navController.popBackStack()
                    } else {
                        navController.navigate(Routes.EDITOR) {
                            popUpTo(Routes.HOME)
                        }
                    }
                }
            )
        }
    }
}
