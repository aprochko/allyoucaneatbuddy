package eu.psapps.nyam

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import eu.psapps.nyam.api.Api
import eu.psapps.nyam.ui.App
import eu.psapps.nyam.ui.AppState
import eu.psapps.nyam.ui.NyamTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val state = (application as NyamApplication).state
        setContent { NyamTheme { App(state) } }
    }
}

class NyamApplication : android.app.Application() {
    lateinit var state: AppState
        private set

    override fun onCreate() {
        super.onCreate()
        state = AppState(Api(this, BuildConfig.SERVER))
    }
}
