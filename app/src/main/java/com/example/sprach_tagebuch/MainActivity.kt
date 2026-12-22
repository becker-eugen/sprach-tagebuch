package com.example.sprach_tagebuch

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.RequiresApi
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toDrawable
import com.example.sprach_tagebuch.DiaryViewModel.Unlocking
import com.example.sprach_tagebuch.data.Appearance
import com.example.sprach_tagebuch.ui.DiaryScreen
import com.example.sprach_tagebuch.ui.LockScreen
import com.example.sprach_tagebuch.ui.theme.SprachTagebuchTheme
import com.example.sprach_tagebuch.ui.theme.colorsFor

class MainActivity : ComponentActivity() {
    private val model: DiaryViewModel by viewModels()
    private val app get() = application as DiaryApp

    /** Bis Android 10 fragt das Handy über einen eigenen Bildschirm nach PIN oder Fingerabdruck. */
    private val confirmCredentials =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            model.finishUnlocking(it.resultCode == RESULT_OK)
        }

    /** Ob gerade eine Auswahl läuft, etwa für Fotos oder den Speicherort. */
    private var choosing = false
    private var choosingSince = 0L

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext((newBase.applicationContext as DiaryApp).settings.localized(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            Reminder.schedule(app)
            handle(intent)
        }
        setContent {
            val dark = when (model.appearance) {
                Appearance.SYSTEM -> isSystemInDarkTheme()
                Appearance.LIGHT -> false
                Appearance.DARK -> true
            }
            // Uhrzeit und Symbole am Bildschirmrand müssen zum gewählten Aussehen passen.
            val colorTheme = model.colorTheme
            LaunchedEffect(dark, colorTheme) {
                val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(bars, bars)
                window.setBackgroundDrawable(colorsFor(colorTheme, dark).background.toArgb().toDrawable())
            }
            val appLock = model.appLock
            LaunchedEffect(appLock) { hideInRecentApps(appLock) }
            SprachTagebuchTheme(darkTheme = dark, colorTheme = colorTheme) {
                // Merkt sich, was offen war, denn gesperrt ist vom Tagebuch wirklich nichts mehr da.
                val diary = rememberSaveableStateHolder()
                if (model.locked) {
                    LockScreen { askForUnlock(Unlocking.OPEN_APP) }
                } else {
                    diary.SaveableStateProvider("diary") {
                        DiaryScreen(
                            model = model,
                            settings = app.settings,
                            onTurnOnLock = ::turnOnLock,
                            onLanguageChanged = {
                                DictateWidget.refresh(this)
                                recreate()
                            },
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent) {
        val reopened = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (intent.action == ACTION_DICTATE && !reopened) model.dictationRequested = true
    }

    override fun onStart() {
        super.onStart()
        if (choosing && SystemClock.elapsedRealtime() - choosingSince > CHOOSING_TIME) model.lock()
        choosing = false
    }

    override fun onResume() {
        super.onResume()
        if (model.shouldAskNow) askForUnlock(Unlocking.OPEN_APP)
    }

    override fun onStop() {
        super.onStop()
        // Beim Drehen des Handys laufen Diktat und Aufnahme weiter.
        if (isChangingConfigurations) return
        model.pauseAndSave()
        // Wer nur kurz ein Foto oder einen Speicherort auswählt, muss danach nicht neu entsperren.
        if (choosing) choosingSince = SystemClock.elapsedRealtime() else model.lock()
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        super.startActivityForResult(intent, requestCode, options)
        choosing = requestCode >= 0
    }

    private fun hideInRecentApps(hide: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(!hide)
        } else if (hide) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    private fun turnOnLock() {
        if (app.isPhoneSecured) askForUnlock(Unlocking.TURN_ON) else model.message = R.string.lock_needs_pin
    }

    private fun askForUnlock(purpose: Unlocking) {
        model.startUnlocking(purpose)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            showBiometricPrompt()
        } else {
            @Suppress("DEPRECATION")
            val intent = getSystemService(KeyguardManager::class.java)
                .createConfirmDeviceCredentialIntent(getString(R.string.app_name), getString(R.string.unlock_hint))
            // Ohne Displaysperre am Handy gibt es nichts zu bestätigen.
            if (intent == null) model.finishUnlocking(true) else confirmCredentials.launch(intent)
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun showBiometricPrompt() {
        val model = model
        BiometricPrompt.Builder(this)
            .setTitle(getString(R.string.app_name))
            .setSubtitle(getString(R.string.unlock_hint))
            .setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL)
            .build()
            .authenticate(
                CancellationSignal(),
                mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) =
                        model.finishUnlocking(true)

                    override fun onAuthenticationError(errorCode: Int, message: CharSequence) =
                        model.finishUnlocking(
                            // Die Displaysperre wurde inzwischen entfernt: sonst käme niemand mehr hinein.
                            errorCode == BiometricPrompt.BIOMETRIC_ERROR_NO_DEVICE_CREDENTIAL,
                        )
                },
            )
    }

    companion object {
        const val ACTION_DICTATE = "com.example.sprach_tagebuch.DICTATE"
        private const val CHOOSING_TIME = 2 * 60 * 1000L
    }
}
