package com.alpha.player.ui

import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.alpha.player.R
import com.alpha.player.data.Account
import com.alpha.player.data.db.StreamType
import com.alpha.player.data.xtream.ApiException
import com.alpha.player.databinding.ActivityLoginBinding
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

sealed class LoginState {
    data object Idle : LoginState()
    data object Working : LoginState()
    data class Failed(val error: ApiException) : LoginState()
    data class Done(val secure: Boolean) : LoginState()
}

class LoginViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = app.graph.repo
    val state = MutableStateFlow<LoginState>(LoginState.Idle)

    /** Vrai quand on ajoute un compte à ceux déjà enregistrés (le catalogue sera chargé après redémarrage). */
    var addNew = false

    fun loginXtream(server: String, user: String, pass: String) = run {
        repo.loginXtream(server, user, pass, addNew)
        if (addNew) return@run
        // Compte validé : un échec de synchronisation ici n'est pas bloquant,
        // l'écran Live TV la relancera et affichera l'erreur.
        try {
            repo.sync(StreamType.LIVE)
        } catch (_: ApiException) {
        }
    }

    fun loginM3u(url: String) = run {
        repo.loginM3u(url, addNew)
        if (addNew) return@run
        try {
            repo.sync(StreamType.LIVE)
        } catch (e: ApiException) {
            repo.cancelLogin()
            throw e
        }
    }

    private fun run(block: suspend () -> Unit) {
        if (state.value is LoginState.Working) return
        state.value = LoginState.Working
        viewModelScope.launch {
            state.value = try {
                block()
                val acc = repo.account()
                val secure = when (acc) {
                    is Account.Xtream -> acc.account.baseUrl.startsWith("https://", true)
                    is Account.M3u -> !acc.url.startsWith("http://", true)
                    null -> false
                }
                LoginState.Done(secure)
            } catch (e: ApiException) {
                LoginState.Failed(e)
            }
        }
    }
}

/** Écran 1 — Connexion IPTV (Xtream Codes ou liste M3U). Les identifiants sont saisis ici, jamais codés en dur. */
class LoginActivity : AppCompatActivity() {

    private lateinit var b: ActivityLoginBinding
    private val vm: LoginViewModel by viewModels()
    private var m3uMode = false

    private val pickFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            b.m3uUrl.setText(uri.toString())
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(b.root)
        vm.addNew = intent.getBooleanExtra(EXTRA_ADD, false)

        b.modeXtream.setOnClickListener { setMode(false) }
        b.modeM3u.setOnClickListener { setMode(true) }
        setMode(savedInstanceState?.getBoolean("m3u") ?: false)

        b.pickFile.setOnClickListener {
            try {
                pickFile.launch(arrayOf("*/*"))
            } catch (_: Exception) {
                toast(getString(R.string.login_no_picker))
            }
        }
        b.connect.setOnClickListener { submit() }
        // « Terminé » / Entrée sur le dernier champ lance la connexion : le bouton peut être masqué par le clavier.
        for (field in listOf(b.password, b.m3uUrl)) {
            field.setOnEditorActionListener { _, actionId, event ->
                val enter = event?.keyCode == android.view.KeyEvent.KEYCODE_ENTER && event.action == android.view.KeyEvent.ACTION_DOWN
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE || enter) {
                    if (b.connect.isEnabled) submit()
                    true
                } else {
                    false
                }
            }
        }

        lifecycleScope.launch {
            vm.state.collect { state ->
                val working = state is LoginState.Working
                b.connect.isEnabled = !working
                b.progress.visibility = if (working) View.VISIBLE else View.GONE
                when (state) {
                    is LoginState.Working -> b.status.setText(R.string.login_connecting)
                    is LoginState.Failed -> b.status.text = apiMessage(state.error)
                    is LoginState.Done -> {
                        toast(getString(if (state.secure) R.string.login_ok_https else R.string.login_ok_http))
                        if (vm.addNew) {
                            // Nouveau compte : l'application redémarre sur sa propre base de données.
                            (application as com.alpha.player.AlphaApp).restart()
                        } else {
                            startActivity(Intent(this@LoginActivity, MainActivity::class.java))
                            finish()
                        }
                    }
                    else -> b.status.text = ""
                }
            }
        }
        // Le clavier à l'écran peut recouvrir le bouton : dès qu'un champ est ciblé, on fait défiler
        // l'écran pour que le champ ET le bouton « Se connecter » restent visibles.
        for (field in listOf(b.server, b.username, b.password, b.m3uUrl)) {
            field.setOnFocusChangeListener { _, focused ->
                if (focused) {
                    b.root.postDelayed({
                        val r = android.graphics.Rect()
                        b.connect.getDrawingRect(r)
                        b.root.offsetDescendantRectToMyCoords(b.connect, r)
                        b.root.smoothScrollTo(0, (r.bottom + 24 - b.root.height).coerceAtLeast(0))
                    }, 350)
                }
            }
        }
        // Focus initial sur un bouton : le clavier ne s'ouvre que lorsque l'utilisateur valide un champ.
        b.root.isFocusable = false
        b.modeXtream.requestFocus()
    }

    private fun setMode(m3u: Boolean) {
        m3uMode = m3u
        b.modeXtream.isSelected = !m3u
        b.modeM3u.isSelected = m3u
        b.xtreamFields.visibility = if (m3u) View.GONE else View.VISIBLE
        b.m3uFields.visibility = if (m3u) View.VISIBLE else View.GONE
    }

    private fun submit() {
        if (m3uMode) {
            val url = b.m3uUrl.text.toString().trim()
            if (url.isEmpty()) {
                b.status.setText(R.string.login_fill)
                return
            }
            vm.loginM3u(url)
        } else {
            val server = b.server.text.toString().trim()
            val user = b.username.text.toString().trim()
            val pass = b.password.text.toString()
            if (server.isEmpty() || user.isEmpty() || pass.isEmpty()) {
                b.status.setText(R.string.login_fill)
                return
            }
            vm.loginXtream(server, user, pass)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("m3u", m3uMode)
    }

    companion object {
        const val EXTRA_ADD = "add"
    }
}
