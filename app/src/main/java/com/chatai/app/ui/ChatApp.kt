@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class
)

package com.chatai.app.ui

import com.chatai.app.util.tr
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.chatai.app.AppState
import com.chatai.app.data.ModelProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface AppPage {
    data object Home : AppPage
    data object Models : AppPage
    data class ModelEdit(val profile: ModelProfile, val isNew: Boolean) : AppPage
    data object Settings : AppPage
    data object Memory : AppPage
}

@Composable
fun ChatAppRoot(state: AppState) {
    var page by remember { mutableStateOf<AppPage>(AppPage.Home) }
    var editReturn by remember { mutableStateOf<AppPage>(AppPage.Models) }
    var memoryReturn by remember { mutableStateOf<AppPage>(AppPage.Home) }
    var drawerOpen by remember { mutableStateOf(false) }
    var modelPickerOpen by remember { mutableStateOf(false) }
    var quickOpen by remember { mutableStateOf(false) }
    var exportOpen by remember { mutableStateOf(false) }
    var deleteModelTarget by remember { mutableStateOf<ModelProfile?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    val dark = when (state.settings.themeMode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }

    LaunchedEffect(state.toastSeq) {
        val msg = state.toastMessage
        if (msg != null) {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
            state.consumeToast()
        }
    }

    BackHandler(
        enabled = page is AppPage.Models || page is AppPage.ModelEdit ||
            page is AppPage.Settings || page is AppPage.Memory
    ) {
        page = when (page) {
            is AppPage.ModelEdit -> editReturn
            is AppPage.Memory -> memoryReturn
            else -> AppPage.Home
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        BackgroundLayer(state = state, dark = dark)

        AnimatedContent(
            targetState = page,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                if (targetState is AppPage.Home) {
                    (slideInHorizontally(spring(dampingRatio = 0.86f, stiffness = 400f)) { -it / 7 } + fadeIn(tween(220))) togetherWith
                        (slideOutHorizontally(tween(220)) { it / 5 } + fadeOut(tween(150)))
                } else {
                    (slideInHorizontally(spring(dampingRatio = 0.86f, stiffness = 400f)) { it / 5 } + fadeIn(tween(220))) togetherWith
                        (slideOutHorizontally(tween(220)) { -it / 8 } + fadeOut(tween(150)))
                }
            },
            label = "appPages"
        ) { p ->
            when (p) {
                AppPage.Home -> HomeScreen(
                    state = state,
                    onOpenDrawer = { drawerOpen = true },
                    onOpenQuick = { quickOpen = true },
                    onOpenModelPicker = { modelPickerOpen = true },
                    onOpenAddModel = {
                        editReturn = AppPage.Home
                        page = AppPage.ModelEdit(ModelProfile(), true)
                    }
                )

                AppPage.Models -> ModelsPage(
                    state = state,
                    onBack = { page = AppPage.Home },
                    onAdd = {
                        editReturn = AppPage.Models
                        page = AppPage.ModelEdit(ModelProfile(), true)
                    },
                    onEdit = { model ->
                        editReturn = AppPage.Models
                        page = AppPage.ModelEdit(model, false)
                    }
                )

                is AppPage.ModelEdit -> key(p.profile.id, p.isNew) {
                    ModelEditPage(
                        state = state,
                        profile = p.profile,
                        isNew = p.isNew,
                        onBack = { page = editReturn },
                        onSaved = { page = editReturn },
                        onDelete = { deleteModelTarget = p.profile }
                    )
                }

                AppPage.Settings -> SettingsPage(
                    state = state,
                    onBack = { page = AppPage.Home },
                    onOpenMemory = {
                        memoryReturn = AppPage.Settings
                        page = AppPage.Memory
                    }
                )

                AppPage.Memory -> MemoryPage(
                    state = state,
                    onBack = { page = memoryReturn }
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .padding(bottom = if (page is AppPage.Home) 78.dp else 14.dp)
        )

        DrawerOverlay(
            state = state,
            open = drawerOpen,
            onClose = { drawerOpen = false },
            onOpenModelPicker = {
                drawerOpen = false
                modelPickerOpen = true
            },
            onOpenQuick = {
                drawerOpen = false
                quickOpen = true
            },
            onOpenModels = {
                drawerOpen = false
                page = AppPage.Models
            },
            onOpenSettings = {
                drawerOpen = false
                page = AppPage.Settings
            }
        )

        if (modelPickerOpen) {
            ModelPickerSheet(
                state = state,
                onDismiss = { modelPickerOpen = false },
                onManageModels = { page = AppPage.Models },
                onAddModel = {
                    editReturn = AppPage.Home
                    page = AppPage.ModelEdit(ModelProfile(), true)
                }
            )
        }

        if (quickOpen) {
            QuickFunctionsSheet(
                state = state,
                onDismiss = { quickOpen = false },
                onOpenModelPicker = { modelPickerOpen = true },
                onOpenModels = { page = AppPage.Models },
                onOpenMemory = {
                    memoryReturn = AppPage.Home
                    page = AppPage.Memory
                },
                onOpenSettings = { page = AppPage.Settings },
                onOpenExport = { exportOpen = true }
            )
        }

        if (exportOpen) {
            ExportSheet(state = state, onDismiss = { exportOpen = false })
        }

        deleteModelTarget?.let { model ->
            ConfirmDialog(
                title = tr("chat.delete_model_title"),
                text = tr("chat.delete_model_msg", model.name.ifBlank { model.modelId }),
                confirmText = tr("common.delete"),
                destructive = true,
                onConfirm = {
                    state.deleteModel(model.id)
                    deleteModelTarget = null
                    state.toast(tr("chat.model_deleted"))
                    page = if (editReturn is AppPage.Models) AppPage.Models else AppPage.Home
                },
                onDismiss = { deleteModelTarget = null }
            )
        }
    }
}

@Composable
private fun BackgroundLayer(state: AppState, dark: Boolean) {
    val settings = state.settings
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (settings.bgMode == "custom" && settings.bgImage.isNotBlank()) {
            val bitmap by produceState<ImageBitmap?>(null, settings.bgImage) {
                value = withContext(Dispatchers.IO) {
                    runCatching {
                        BitmapFactory.decodeFile(settings.bgImage)?.asImageBitmap()
                    }.getOrNull()
                }
            }
            bitmap?.let { bmp ->
                Image(
                    bitmap = bmp,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = if (dark) 0.74f else 0.70f))
            )
        }
    }
}
