package com.flurai.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.flurai.app.ui.FluRaiRoot
import com.flurai.app.ui.theme.FluRaiTheme
import com.flurai.app.ui.widget.StudyWidget
import com.flurai.app.core.auth.AuthRepository
import com.flurai.app.core.sync.SyncEngine
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var sync: SyncEngine
    @Inject lateinit var auth: AuthRepository

    /** Leaving the app is a good moment to back up progress. Runs in the app scope so it can finish. */
    override fun onStop() {
        super.onStop()
        val user = auth.currentUser.value
        val app = application as FluRaiApp
        app.appScope.launch {
            delay(WIDGET_DELAY_MS) // the study clock is still saving the last seconds
            StudyWidget.refresh(app)
        }
        if (user != null && user.emailVerified && !user.isGuest) {
            app.appScope.launch {
                sync.sync(user.uid)
                StudyWidget.refresh(app) // the sync may have brought cards from another phone
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        IncomingAnkiFile.take(intent)
        IncomingLink.take(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            IncomingAnkiFile.take(intent)
            IncomingLink.take(intent)
        }
        setContent {
            FluRaiTheme {
                FluRaiRoot()
            }
        }
    }

    private companion object {
        const val WIDGET_DELAY_MS = 500L
    }
}
