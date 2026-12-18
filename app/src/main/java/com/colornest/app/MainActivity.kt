package com.colornest.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.Modifier
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.colornest.app.data.provider.ColorNestDocumentsProvider
import com.colornest.app.ui.screens.DetailScreen
import com.colornest.app.ui.screens.HomeScreen
import com.colornest.app.ui.screens.ImportScreen
import com.colornest.app.ui.theme.MyApplicationTheme
import com.colornest.app.ui.viewmodel.MainViewModel
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

private const val TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"

object AppCheckHelper {
    const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
    const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
    const val DEFAULT_DEBUG_TOKEN = "8f3d4e72-9b21-4f16-a53c-7e68205419dc"

    fun getDebugToken(context: Context): String {
        return try {
            val firebaseApp = if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(context)
            } else {
                FirebaseApp.getInstance()
            }
            if (firebaseApp != null) {
                val persistenceKey = firebaseApp.persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                prefs.getString(DEBUG_SECRET_KEY, DEFAULT_DEBUG_TOKEN) ?: DEFAULT_DEBUG_TOKEN
            } else {
                DEFAULT_DEBUG_TOKEN
            }
        } catch (_: Exception) {
            DEFAULT_DEBUG_TOKEN
        }
    }
}

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        // The Android app must be initialized from app/google-services.json.
        // Never fall back to the Web Firebase app ID: App Check treats those as
        // different registered apps and rejects the resulting token.
        if (FirebaseApp.getApps(context).isEmpty()) {
            val initialized = FirebaseApp.initializeApp(context)
            if (initialized == null) {
                Log.e(TAG, "Firebase Android configuration is missing. Add the Android app's google-services.json.")
                return
            }
        }

        val firebaseApp = FirebaseApp.getInstance()
        val appCheck = FirebaseAppCheck.getInstance(firebaseApp)

        if (BuildConfig.DEBUG) {
            val persistenceKey = firebaseApp.persistenceKey
            val prefs = context.getSharedPreferences(
                "${AppCheckHelper.DEBUG_STORE_PREFIX}$persistenceKey",
                Context.MODE_PRIVATE
            )
            val intentDebugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            val tokenToUse = if (!intentDebugToken.isNullOrEmpty()) {
                intentDebugToken
            } else {
                AppCheckHelper.DEFAULT_DEBUG_TOKEN
            }
            // Synchronous commit() ensures the debug token is persisted before DebugAppCheckProviderFactory reads it.
            prefs.edit()
                .putString(AppCheckHelper.DEBUG_SECRET_KEY, tokenToUse)
                .commit()
            Log.d(TAG, "App Check debug secret configured: $tokenToUse")

            appCheck.installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            Log.d(TAG, "Debug App Check provider installed.")
        } else {
            // Android uses Play Integrity. The old bundled reCAPTCHA key belonged to
            // a different Firebase project and caused App Check token rejection.
            appCheck.installAppCheckProviderFactory(
                com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory.getInstance()
            )
            Log.d(TAG, "PlayIntegrityAppCheckProviderFactory installed.")
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 1. Configure App Check before any UI or Firebase operations
        configureAppCheck(this, intent)
        ColorNestDocumentsProvider.notifyRootsChanged(this)
        handleIncomingIntent(intent)

        enableEdgeToEdge()
        setContent {
            val preferences = remember {
                getSharedPreferences("colornest_appearance", Context.MODE_PRIVATE)
            }
            val systemDarkTheme = isSystemInDarkTheme()
            var darkTheme by remember {
                mutableStateOf(preferences.getBoolean("dark_theme", systemDarkTheme))
            }
            MyApplicationTheme(darkTheme = darkTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AppNavigation(
                        viewModel = viewModel,
                        darkTheme = darkTheme,
                        onDarkThemeChange = { enabled ->
                            darkTheme = enabled
                            preferences.edit().putBoolean("dark_theme", enabled).apply()
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action ?: return
        if (action !in setOf(Intent.ACTION_VIEW, Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE)) return

        // Some providers populate EXTRA_STREAM, others ClipData, and mixed selections
        // may expose both. Merge them so one share event is queued exactly once.
        val incomingUris = LinkedHashSet<Uri>()
        when (action) {
            Intent.ACTION_VIEW -> intent.data?.let(incomingUris::add)
            Intent.ACTION_SEND -> {
                val streamUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                }
                streamUri?.let(incomingUris::add)
                intent.data?.let(incomingUris::add)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val streamUris = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                }
                streamUris?.filterNotNull()?.forEach(incomingUris::add)
            }
        }
        intent.clipData?.let { clip ->
            for (index in 0 until clip.itemCount) {
                clip.getItemAt(index).uri?.let(incomingUris::add)
            }
        }

        if (incomingUris.isNotEmpty()) {
            // Return to the browser/files app as soon as the files have been copied into
            // app-owned staging and their WorkManager jobs have been appended to the queue.
            viewModel.handleIncomingUris(incomingUris.toList()) {
                finish()
            }
        }
    }
}

@Composable
fun AppNavigation(viewModel: MainViewModel, darkTheme: Boolean, onDarkThemeChange: (Boolean) -> Unit) {
    val navController = rememberNavController()

    NavHost(navController = navController, startDestination = "home") {
        composable("home") {
            HomeScreen(
                viewModel = viewModel,
                darkTheme = darkTheme,
                onDarkThemeChange = onDarkThemeChange,
                onNavigateToImport = { navController.navigate("import") },
                onNavigateToDetail = { id -> navController.navigate("detail/$id") }
            )
        }
        composable("import") {
            ImportScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }
        composable(
            route = "detail/{id}",
            arguments = listOf(navArgument("id") { type = NavType.LongType })
        ) { backStackEntry ->
            val id = backStackEntry.arguments?.getLong("id") ?: 0L
            DetailScreen(
                illustrationId = id,
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToIllustration = { targetId ->
                    navController.navigate("detail/$targetId")
                }
            )
        }
    }
}
