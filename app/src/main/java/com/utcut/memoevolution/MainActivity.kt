package com.utcut.memoevolution

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.CalendarContract
import android.provider.Settings
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.lifecycle.lifecycleScope
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.launch
import org.json.JSONObject

class MainActivity : ComponentActivity() {
    private lateinit var web: WebView
    private var pendingText: String? = null
    private var topDp = 0f
    private var bottomDp = 0f

    private val notifyPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { js("window.appStatus&&window.appStatus()") }

    private val createFile =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            val text = pendingText
            pendingText = null
            if (uri == null || text == null) return@registerForActivityResult
            try {
                contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                toast("Backup salvato")
            } catch (e: Exception) {
                toast("Backup non salvato")
            }
        }

    private val openFile =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            try {
                val text = contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: return@registerForActivityResult
                if (text.length > 5_000_000) { toast("File troppo grande"); return@registerForActivityResult }
                js("window.appImport&&window.appImport(${JSONObject.quote(text)})")
            } catch (e: Exception) {
                toast("File non leggibile")
            }
        }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        Reminders.ensureChannel(this)
        Cloud.init(this)

        web = WebView(this)
        web.setBackgroundColor(0xFF9E0117.toInt())
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
            allowContentAccess = false
            mediaPlaybackRequiresUserGesture = true
        }
        web.addJavascriptInterface(Bridge(), "AndroidBridge")
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                if (url.scheme == "file") return false
                openExternal(url)
                return true
            }

            override fun onPageFinished(view: WebView, url: String) {
                pushInsets()
                if (Cloud.uid() != null) startCloud()
            }
        }
        setContentView(web)

        ViewCompat.setOnApplyWindowInsetsListener(web) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val d = resources.displayMetrics.density
            v.setPadding(0, 0, 0, ime.bottom)
            topDp = bars.top / d
            bottomDp = if (ime.bottom > 0) 0f else bars.bottom / d
            pushInsets()
            WindowInsetsCompat.CONSUMED
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                web.evaluateJavascript("window.appBack?window.appBack():false") { r ->
                    if (r != "true") {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                        isEnabled = true
                    }
                }
            }
        })

        if (savedInstanceState == null) web.loadUrl("file:///android_asset/index.html")
        else web.restoreState(savedInstanceState)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onResume() {
        super.onResume()
        js("window.appStatus&&window.appStatus()")
    }

    // ONLINE: Google account -> Firebase, then the page gets the items from Firestore
    private fun cloudStateJson(): String = JSONObject()
        .put("configured", Cloud.configured)
        .put("signedIn", Cloud.uid() != null)
        .put("uid", Cloud.uid() ?: "")
        .put("email", Cloud.email() ?: "")
        .toString()

    private fun startCloud() {
        js("window.appCloudState&&window.appCloudState(${JSONObject.quote(cloudStateJson())})")
        Cloud.listen(
            { json, fromCache -> js("window.appCloudItems&&window.appCloudItems(${JSONObject.quote(json)},$fromCache)") },
            { err -> js("window.appCloudError&&window.appCloudError(${JSONObject.quote(err)})") }
        )
    }

    private fun signIn() {
        if (!Cloud.configured) { toast("Database online non ancora configurato"); return }
        val webId = resources.getIdentifier("default_web_client_id", "string", packageName)
        if (webId == 0) { toast("Accesso Google non attivo nel progetto Firebase"); return }
        val option = GetSignInWithGoogleOption.Builder(getString(webId)).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        lifecycleScope.launch {
            try {
                val cred = CredentialManager.create(this@MainActivity).getCredential(this@MainActivity, request).credential
                if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                    FirebaseAuth.getInstance().signInWithCredential(GoogleAuthProvider.getCredential(token, null))
                        .addOnSuccessListener { startCloud() }
                        .addOnFailureListener { e -> toast("Accesso non riuscito: " + (e.message ?: "")) }
                } else toast("Accesso non riuscito")
            } catch (_: GetCredentialCancellationException) {
            } catch (e: GetCredentialException) {
                toast("Accesso non riuscito: " + (e.message ?: e.type))
            }
        }
    }

    private fun signOut() {
        Cloud.signOut()
        lifecycleScope.launch {
            try { CredentialManager.create(this@MainActivity).clearCredentialState(ClearCredentialStateRequest()) } catch (_: Exception) {}
        }
        js("window.appCloudState&&window.appCloudState(${JSONObject.quote(cloudStateJson())})")
    }

    private fun pushInsets() {
        js("document.documentElement.style.setProperty('--top','${topDp}px');document.documentElement.style.setProperty('--bot','${bottomDp}px')")
    }

    private fun js(code: String) {
        runOnUiThread { if (::web.isInitialized) web.evaluateJavascript(code, null) }
    }

    private fun toast(msg: String) = runOnUiThread { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() }

    private fun openExternal(uri: Uri) {
        if (uri.scheme != "https") return
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: ActivityNotFoundException) {
            toast("Nessuna app per aprire il link")
        }
    }

    /** Functions the page calls as AndroidBridge.name(...). They run on a background thread. */
    inner class Bridge {
        @JavascriptInterface
        fun setReminders(json: String) {
            Reminders.replaceAll(applicationContext, json)
        }

        @JavascriptInterface
        fun status(): String {
            val notify = Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            return JSONObject().put("notify", notify).put("exact", Reminders.canExact(this@MainActivity)).toString()
        }

        @JavascriptInterface
        fun askNotify() {
            runOnUiThread {
                if (Build.VERSION.SDK_INT >= 33) {
                    if (shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) ||
                        ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }

        @JavascriptInterface
        fun openNotifySettings() {
            runOnUiThread {
                startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            }
        }

        @JavascriptInterface
        fun openExactSettings() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) runOnUiThread {
                try {
                    startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
                } catch (_: ActivityNotFoundException) {
                }
            }
        }

        @JavascriptInterface
        fun saveFile(name: String, text: String) {
            pendingText = text
            runOnUiThread { createFile.launch(name) }
        }

        @JavascriptInterface
        fun pickFile() {
            runOnUiThread { openFile.launch(arrayOf("application/json", "text/plain", "*/*")) }
        }

        @JavascriptInterface
        fun addToCalendar(title: String, description: String, begin: Long, end: Long, allDay: Boolean) {
            val i = Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.Events.TITLE, title)
                .putExtra(CalendarContract.Events.DESCRIPTION, description)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
                .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, allDay)
            runOnUiThread {
                try {
                    startActivity(i)
                } catch (_: ActivityNotFoundException) {
                    toast("Nessuna app calendario")
                }
            }
        }

        @JavascriptInterface
        fun openUrl(url: String) {
            openExternal(Uri.parse(url))
        }

        @JavascriptInterface
        fun cloudState(): String = cloudStateJson()

        @JavascriptInterface
        fun cloudSignIn() = runOnUiThread { signIn() }

        @JavascriptInterface
        fun cloudSignOut() = runOnUiThread { signOut() }

        @JavascriptInterface
        fun cloudPut(id: String, json: String) = Cloud.put(id, json)

        @JavascriptInterface
        fun cloudDelete(id: String) = Cloud.delete(id)

        @JavascriptInterface
        fun cloudPutAll(json: String) = Cloud.putAll(json)

        @JavascriptInterface
        fun appVersion(): String = BuildConfig.VERSION_NAME

        /** Opens the page of the newest release, where the next APK is downloaded. */
        @JavascriptInterface
        fun openReleases() {
            openExternal(Uri.parse("https://github.com/utcutsrl01/memo-evolution/releases/latest"))
        }
    }
}
