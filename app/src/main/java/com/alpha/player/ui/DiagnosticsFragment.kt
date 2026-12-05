package com.alpha.player.ui

import android.app.Application
import android.content.ContentValues
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import android.view.View
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import com.alpha.player.BuildConfig
import com.alpha.player.R
import com.alpha.player.data.Account
import com.alpha.player.data.CredentialStore
import com.alpha.player.databinding.FragmentDiagBinding
import com.alpha.player.diag.DeviceDiagnostics
import com.alpha.player.diag.Finding
import com.alpha.player.diag.NetInputs
import com.alpha.player.diag.NetworkProbe
import com.alpha.player.diag.NetworkVerdict
import com.alpha.player.diag.ProbeResult
import com.alpha.player.diag.ReportSection
import com.alpha.player.diag.toInputs
import com.alpha.player.player.ErrorKind
import com.alpha.player.player.MetricsSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DiagViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = app.graph
    val text = MutableStateFlow("")
    val busy = MutableStateFlow<String?>(null)
    private var device: List<ReportSection>? = null
    private val probe: ProbeResult? get() = graph.lastProbe
    private val probeAt: Long get() = graph.lastProbeAt

    init {
        viewModelScope.launch {
            device = withContext(Dispatchers.Default) { DeviceDiagnostics.collect(app) }
            rebuild()
        }
    }

    suspend fun rebuild() {
        text.value = withContext(Dispatchers.Default) { build() }
    }

    fun runProbe(withReference: Boolean) {
        if (busy.value != null) return
        viewModelScope.launch {
            busy.value = "…"
            val url = when (val a = graph.repo.account()) {
                is Account.Xtream -> a.account.baseUrl
                is Account.M3u -> a.url.takeIf { it.startsWith("http", true) }
                null -> null
            }
            graph.lastProbe = graph.probe.run(url, withReference) { step -> busy.value = step }
            graph.lastProbeAt = System.currentTimeMillis()
            busy.value = null
            rebuild()
        }
    }

    private fun findingText(f: Finding) = when (f) {
        Finding.NO_CONNECTIVITY -> "PERTE DE CONNECTIVITÉ — aucun réseau actif."
        Finding.WEAK_WIFI -> "MAUVAISE RÉCEPTION WI-FI — signal faible ou pertes entre le boîtier et la box Internet. Rapprocher le boîtier, passer en 5 GHz ou en Ethernet."
        Finding.HIGH_LATENCY -> "LATENCE ÉLEVÉE vers le serveur IPTV (> 250 ms)."
        Finding.PACKET_LOSS -> "PERTES DE PAQUETS sur le chemin Internet (le Wi-Fi local est sain)."
        Finding.LOW_INTERNET_RATE -> "FAIBLE DÉBIT INTERNET — débit de référence inférieur à 5 Mb/s."
        Finding.SERVER_UNREACHABLE -> "SERVEUR IPTV INJOIGNABLE — DNS ou connexion TCP en échec alors que le réseau est actif."
        Finding.SERVER_SATURATION -> "SATURATION PROBABLE DU SERVEUR IPTV — Internet est correct mais le serveur ne délivre pas assez de débit ou renvoie des erreurs."
        Finding.DECODING_PROBLEM -> "PROBLÈME DE DÉCODAGE — le réseau est sain mais le décodeur perd des images ou échoue. Voir le codec et le décodeur ci-dessus."
        Finding.ALL_GOOD -> "Aucune anomalie réseau détectée."
        Finding.INSUFFICIENT_DATA -> "Mesures insuffisantes pour conclure."
    }

    private fun build(): String {
        val app = getApplication<Application>()
        val hub = graph.stats
        val m = hub.session.value
        val s = graph.settings
        fun StringBuilder.line(k: String, v: Any?) = append(k).append(" : ").append(v ?: "non mesuré").append('\n')

        return buildString {
            append("ALPHA PLAYER ").append(BuildConfig.VERSION_NAME).append(" — tableau de bord technique\n")
            append(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())).append("\n\n")

            append("== Lecture ").append(if (m?.active == true) "(session en cours)" else "(dernière session)").append(" ==\n")
            if (m == null) {
                append("Aucune lecture mesurée depuis le lancement de l'application.\n")
            } else {
                line("Contenu", m.title)
                line("Profil de lecture actif", m.profile)
                line("Niveau de tampon", m.bufferLevel)
                line("Type de flux", m.streamType)
                line("Variantes de qualité proposées", if (m.variantCount > 1) "${m.variantCount} (sélection adaptative active)" else "1 (flux unique : pas d'adaptation de résolution possible)")
                line("Résolution actuelle", if (m.width > 0) "${m.width}x${m.height}" + (if (m.frameRate > 0) " @ ${"%.2f".format(m.frameRate)} i/s" else "") else null)
                line("Codec vidéo", m.videoCodec)
                line("Décodeur vidéo", m.videoDecoder)
                line("Codec audio", m.audioCodec)
                line("Décodeur audio", m.audioDecoder)
                line("Débit estimé (réseau → lecteur)", if (m.bitrateEstimate > 0) "%.2f Mb/s".format(m.bitrateEstimate / 1e6) else null)
                line("Débit déclaré du flux", if (m.videoBitrate > 0) "%.2f Mb/s".format(m.videoBitrate / 1e6) else "non déclaré par le flux")
                line("Temps de démarrage", m.startupMs?.let { "$it ms" })
                line("Temps de buffering (coupures)", "%.1f s".format(m.rebufferMs / 1000f))
                line("Nombre de coupures", m.rebufferCount)
                line("Nombre de reconnexions", m.reconnectCount)
                line("Images perdues", m.droppedFrames)
                line("Durée de lecture mesurée", formatDuration(m.watchMs))
                line("Indicateur de stabilité", m.stability?.let { "$it / 100" } ?: "non calculé (moins de 60 s de lecture)")
                if (m.simulation != null) line("Banc d'essai actif", m.simulation)
                if (m.errors.isEmpty()) {
                    append("Erreurs du lecteur : aucune\n")
                } else {
                    append("Erreurs du lecteur (").append(m.errors.size).append(") :\n")
                    val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
                    for (e in m.errors.takeLast(10)) {
                        append("  ").append(fmt.format(Date(e.atMs))).append(' ').append(e.kind).append(' ')
                            .append(e.code).append(' ').append(e.detail).append('\n')
                    }
                }
            }
            append('\n')

            append("== Application ==\n")
            line("Temps de lancement", hub.appLaunchMs?.let { "$it ms" })
            line("Temps de zapping moyen", hub.averageZapMs()?.let { "$it ms (${hub.zapTimes.size} mesures)" })
            line("Dernier zapping", hub.zapTimes.lastOrNull()?.let { "$it ms" })
            line("RAM utilisée par l'application (PSS)", DeviceDiagnostics.mb(DeviceDiagnostics.appPssBytes()))
            line("RAM disponible du système", DeviceDiagnostics.mb(DeviceDiagnostics.availableBytes(app)))
            line("Alertes mémoire faible reçues", hub.lowMemoryEvents)
            line("Profil réglé", s.profile)
            line("AUTO PILOT", if (s.autoPilot) "activé" else "désactivé")
            line("Renfort automatique du tampon (AUTO)", "+${hub.tuner.boost}")
            line(
                "Stockage des identifiants",
                when (graph.credentials.encryption) {
                    CredentialStore.Encryption.KEYSTORE -> "chiffré AES-256-GCM (Android Keystore)"
                    CredentialStore.Encryption.PRIVATE_STORAGE_ONLY -> "ATTENTION : Keystore indisponible, stockage privé non chiffré"
                    CredentialStore.Encryption.NONE_STORED -> "aucun"
                },
            )
            append('\n')

            append("== Réseau ==\n")
            val p = probe
            if (p == null) {
                append("Aucun test lancé. Utiliser « Tester le réseau ».\n")
            } else {
                line("Test effectué à", SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(probeAt)))
                line("Connexion", p.transport)
                line("Signal Wi-Fi (RSSI)", p.rssiDbm?.let { "$it dBm" })
                line("Bande Wi-Fi", NetworkProbe.band(p.frequencyMhz))
                line("Débit du lien Wi-Fi local", p.linkSpeedMbps?.let { "$it Mb/s (lien radio, PAS le débit Internet)" })
                line("Passerelle", p.gateway)
                line("Passerelle — pertes / latence", p.gatewayPing?.let { "%.0f %% / %s".format(it.lossPct, it.avgMs?.let { a -> "%.1f ms".format(a) } ?: "—") })
                line("Serveur IPTV", p.serverHost)
                line("Serveur — résolution DNS", p.serverDnsMs?.let { "$it ms" })
                line("Serveur — connexion TCP", p.serverTcp?.let { "${it.received}/${it.sent} réussies, ${it.avgMs?.let { a -> "%.0f ms".format(a) } ?: "—"}" })
                line("Serveur — ping ICMP", p.serverPing?.let { if (it.received == 0) "sans réponse (ICMP probablement filtré)" else "%.0f %% de pertes, %.0f ms".format(it.lossPct, it.avgMs ?: 0f) })
                line("Débit Internet de référence", p.referenceMbps?.let { "%.1f Mb/s (point neutre)".format(it) } ?: "non mesuré (test optionnel)")
                line("Débit reçu du serveur IPTV", m?.bitrateEstimate?.takeIf { it > 0 }?.let { "%.1f Mb/s (mesuré par le lecteur)".format(it / 1e6) } ?: "non mesuré — lancer une chaîne")
                append("Verdict :\n")
                for (f in NetworkVerdict.classify(p.toInputs(m))) append("  • ").append(findingText(f)).append('\n')
            }
            graph.simulation.label()?.let { append("Banc d'essai réseau ACTIF : ").append(it).append('\n') }
            append('\n')

            val d = device
            if (d == null) {
                append("Identification matérielle en cours…\n")
            } else {
                append(DeviceDiagnostics.toText(d.filterNot { it.title == "Mémoire" }))
                append(DeviceDiagnostics.toText(listOf(DeviceDiagnostics.memory(app))))
            }
        }
    }

    /** Enregistre le rapport dans Téléchargements (récupérable par clé USB ou adb). */
    suspend fun export(): String? = withContext(Dispatchers.IO) {
        val app = getApplication<Application>()
        val name = "alpha_diagnostic_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".txt"
        val content = build().toByteArray()
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val uri = app.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    app.contentResolver.openOutputStream(uri)?.use { it.write(content) }
                    return@withContext "Download/$name"
                }
            }
            val file = File(app.getExternalFilesDir(null), name)
            file.writeBytes(content)
            file.absolutePath
        } catch (_: Exception) {
            try {
                val file = File(app.getExternalFilesDir(null), name)
                file.writeBytes(content)
                file.absolutePath
            } catch (_: Exception) {
                null
            }
        }
    }
}

/** Écran 11 — Diagnostic : identification matérielle, tableau de bord technique, test réseau, banc d'essai. */
class DiagnosticsFragment : Fragment(R.layout.fragment_diag) {
    private val vm: DiagViewModel by viewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentDiagBinding.bind(view)
        val ctx = requireContext()
        b.testNetwork.setOnClickListener { vm.runProbe(false) }
        b.testReference.setOnClickListener { vm.runProbe(true) }
        b.bench.setOnClickListener { showBench() }
        b.export.setOnClickListener {
            viewLifecycleOwner.lifecycleScope.launch {
                val path = vm.export()
                ctx.toast(if (path != null) getString(R.string.diag_exported, path) else getString(R.string.err_other))
            }
        }
        viewLifecycleOwner.lifecycleScope.launch { vm.text.collect { b.report.text = it } }
        viewLifecycleOwner.lifecycleScope.launch {
            vm.busy.collect { step ->
                val running = step != null
                b.testNetwork.isEnabled = !running
                b.testReference.isEnabled = !running
                b.progress.visibility = if (running) View.VISIBLE else View.GONE
                b.status.text = if (running) getString(R.string.diag_running, step) else ""
            }
        }
        // Rafraîchissement toutes les 2 s, uniquement tant que l'écran est visible.
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    vm.rebuild()
                    delay(2_000)
                }
            }
        }
    }

    /** Banc d'essai : contraint le flux DANS l'application pour reproduire 20/10/5/2 Mb/s, latence et coupures. */
    private fun showBench() {
        val ctx = requireContext()
        val sim = graph.simulation
        val rates = listOf(0, 40, 20, 10, 5, 2)
        val labels = ArrayList<String>()
        rates.mapTo(labels) { if (it == 0) getString(R.string.bench_off) else getString(R.string.bench_rate, it) }
        labels += getString(if (sim.extraLatencyMs > 0) R.string.bench_latency_off else R.string.bench_latency_on)
        labels += getString(R.string.bench_outage)
        val checked = rates.indexOf(sim.maxKbps / 1000).coerceAtLeast(0)
        Dialogs.choose(ctx, getString(R.string.diag_bench), labels, checked) { which ->
            when {
                which < rates.size -> sim.maxKbps = rates[which] * 1000
                which == rates.size -> sim.extraLatencyMs = if (sim.extraLatencyMs > 0) 0 else 500
                else -> sim.scheduleOutage(SystemClock.elapsedRealtime(), 20_000, 15_000)
            }
            ctx.toast(sim.label() ?: getString(R.string.bench_off))
        }
    }
}
