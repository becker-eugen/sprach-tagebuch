package com.example.sprach_tagebuch.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import com.example.sprach_tagebuch.DiaryViewModel
import com.example.sprach_tagebuch.R
import com.example.sprach_tagebuch.data.Settings
import java.util.Locale

@Composable
@ReadOnlyComposable
fun currentLocale(): Locale = LocalConfiguration.current.locales[0]

@Composable
fun DiaryScreen(
    model: DiaryViewModel,
    settings: Settings,
    onTurnOnLock: () -> Unit,
    onLanguageChanged: () -> Unit,
) {
    val entries by model.entries.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val message = model.message

    LaunchedEffect(message) {
        if (message != null) {
            snackbar.showSnackbar(resources.getString(message))
            model.message = null
        }
    }

    val withMicrophone = rememberMicrophone(onDenied = { model.message = R.string.error_permission })
    val dictationRequested = model.dictationRequested
    LaunchedEffect(dictationRequested) {
        if (dictationRequested) {
            model.dictationRequested = false
            withMicrophone(model::dictateNewEntry)
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize()) {
            // Merkt sich Scroll-Position und Kalendertag, während ein Eintrag offen ist.
            val listState = rememberSaveableStateHolder()
            AnimatedContent(
                targetState = model.editor,
                contentKey = { it?.id },
                transitionSpec = {
                    val opening = targetState != null
                    val enter = fadeIn(tween(260)) + slideInVertically(tween(260)) { if (opening) it / 12 else 0 }
                    val exit = fadeOut(tween(160)) + slideOutVertically(tween(260)) { if (opening) 0 else it / 12 }
                    enter togetherWith exit
                },
            ) { editor ->
                if (editor == null) {
                    listState.SaveableStateProvider("list") {
                        ListScreen(model, entries, settings, onTurnOnLock, onLanguageChanged)
                    }
                } else {
                    EditorScreen(model, editor, entries.orEmpty())
                }
            }
            BackupProgress(model)
            SnackbarHost(
                snackbar,
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(bottom = 88.dp),
            )
        }
    }
}
