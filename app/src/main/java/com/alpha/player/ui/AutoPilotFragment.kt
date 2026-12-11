package com.alpha.player.ui

import android.app.Application
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import com.alpha.player.R
import com.alpha.player.data.Account
import com.alpha.player.databinding.FragmentAutopilotBinding
import com.alpha.player.diag.DiagCode
import com.alpha.player.diag.Diagnosis
import com.alpha.player.diag.ProbeResult
import com.alpha.player.diag.Severity
import com.alpha.player.diag.SmartDoctor
import com.alpha.player.diag.SpeedResult
import com.alpha.player.diag.SpeedTest
import com.alpha.player.diag.SpeedTier
import com.alpha.player.diag.SpeedVerdict
import com.alpha.player.diag.toInputs
import com.alpha.player.player.Intervention
import com.alpha.player.player.InterventionType
import com.alpha.player.player.MetricsSnapshot
import com.alpha.player.player.PlaybackProfile
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Texte des interventions AUTO PILOT et des diagnostics SMART DOCTOR (ressources localisées). */
object PilotText {
    fun intervention(ctx: Context, i: Intervention): String = when (i.type) {
        InterventionType.WEAK_WIFI_PRECAUTION -> ctx.getString(R.string.iv_weak_wifi, i.arg1)
        InterventionType.BUFFER_RAISED -> ctx.getString(R.string.iv_buffer_raised, i.arg1)
        InterventionType.BUFFER_LOWERED -> ctx.getString(R.string.iv_buffer_lowered, i.arg1)
        InterventionType.RECONNECT -> ctx.getString(R.string.iv_reconnect, reason(ctx, i.arg1), i.arg2)
        InterventionType.STALL_RESTART -> ctx.getString(R.string.iv_stall, i.arg1)
        InterventionType.SLOW_STREAM -> ctx.getString(R.string.iv_slow, i.arg1)
        InterventionType.STUCK_RESTART -> ctx.getString(R.string.iv_stuck, i.arg1)
        InterventionType.WAIT_NETWORK -> ctx.getString(R.string.iv_wait_network)
        InterventionType.NETWORK_BACK -> ctx.getString(R.string.iv_network_back)
        InterventionType.SWITCH_SOURCE -> ctx.getString(R.string.iv_switch_source)
        InterventionType.LIVE_RESYNC -> ctx.getString(R.string.iv_live_resync)
        InterventionType.RECONNECT_SLOWED -> ctx.getString(R.string.iv_slowed, i.arg1)
        InterventionType.QUALITY_CHANGED -> ctx.getString(R.string.iv_quality, i.arg1)
        InterventionType.MEMORY_PRESSURE -> ctx.getString(R.string.iv_memory)
        InterventionType.AUDIO_SOFTWARE -> ctx.getString(R.string.iv_audio_software)
    }

    private fun reason(ctx: Context, code: String): String = ctx.getString(
        when (code) {
            "NETWORK" -> R.string.reason_network
            "SERVER" -> R.string.reason_server
            "AUTH" -> R.string.reason_auth
            "NOT_FOUND" -> R.string.reason_not_found
            "SOURCE" -> R.string.reason_source
            "DECODER" -> R.string.reason_decoder
            "STALL" -> R.string.reason_stall
            "STUCK" -> R.string.reason_stuck
            "END" -> R.string.reason_end
            "MANUAL" -> R.string.reason_manual
            else -> R.string.reason_other
        },
    )

    /** Titre et recommandation d'un diagnostic. */
    fun diagnosis(ctx: Context, code: DiagCode): Pair<String, String> {
        val (t, a) = when (code) {
            DiagCode.CONNECTION_INTERRUPTED -> R.string.doc_no_connection_t to R.string.doc_no_connection_a
            DiagCode.WIFI_WEAK -> R.string.doc_wifi_t to R.string.doc_wifi_a
            DiagCode.PATH_LATENCY -> R.string.doc_latency_t to R.string.doc_latency_a
            DiagCode.INTERNET_LOSS -> R.string.doc_loss_t to R.string.doc_loss_a
            DiagCode.INTERNET_SLOW -> R.string.doc_slow_internet_t to R.string.doc_slow_internet_a
            DiagCode.SERVER_UNREACHABLE -> R.string.doc_unreachable_t to R.string.doc_unreachable_a
            DiagCode.SERVER_SLOW -> R.string.doc_server_slow_t to R.string.doc_server_slow_a
            DiagCode.ACCESS_DENIED -> R.string.doc_denied_t to R.string.doc_denied_a
            DiagCode.STREAM_UNAVAILABLE -> R.string.doc_unavailable_t to R.string.doc_unavailable_a
            DiagCode.CODEC_INCOMPATIBLE -> R.string.doc_codec_t to R.string.doc_codec_a
            DiagCode.CLEARTEXT_BLOCKED -> R.string.doc_cleartext_t to R.string.doc_cleartext_a
            DiagCode.STREAM_CORRUPT -> R.string.doc_corrupt_t to R.string.doc_corrupt_a
            DiagCode.CONNECTION_UNSTABLE -> R.string.doc_unstable_t to R.string.doc_unstable_a
            DiagCode.DECODING_OVERLOAD -> R.string.doc_overload_t to R.string.doc_overload_a
            DiagCode.SLOW_START -> R.string.doc_slow_start_t to R.string.doc_slow_start_a
            DiagCode.FREQUENT_BUFFERING -> R.string.doc_buffering_t to R.string.doc_buffering_a
            DiagCode.STREAM_STABLE -> R.string.doc_stable_t to R.string.doc_stable_a
            DiagCode.NETWORK_OK -> R.string.doc_network_ok_t to R.string.doc_network_ok_a
            DiagCode.NOT_ENOUGH_DATA -> R.string.doc_no_data_t to R.string.doc_no_data_a
        }
        return ctx.getString(t) to ctx.getString(a)
    }

    fun severityColor(ctx: Context, s: Severity?): Int = ctx.getColor(
        when (s) {
            Severity.OK -> R.color.good
            Severity.WARNING -> R.color.accent
            Severity.CRITICAL -> R.color.error
            else -> R.color.text_secondary
        },
    )
}

data class PilotUi(
    val enabled: Boolean = true,
    val profile: PlaybackProfile = PlaybackProfile.AUTO,
    val session: MetricsSnapshot? = null,
    val probe: ProbeResult? = null,
    val probeAt: Long = 0,
    val quality: Severity? = null,
    val diagnoses: List<Diagnosis> = emptyList(),
    val interventions: List<Intervention> = emptyList(),
    val boost: Int = 0,
    val speed: SpeedResult? = null,
    val speedFailed: Boolean = false,
)

class AutoPilotViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = app.graph
    val ui = MutableStateFlow(PilotUi())
    val busy = MutableStateFlow<String?>(null)

    fun refresh() {
        val session = graph.stats.session.value
        val speed = graph.settings.lastSpeed
        // Le débit du dernier test de débit sert de référence au diagnostic.
        val probe = graph.lastProbe?.let { p -> if (speed?.downMbps != null) p.copy(referenceMbps = speed.downMbps) else p }
        val inputs = probe?.toInputs(session)
        ui.value = PilotUi(
            enabled = graph.settings.autoPilot,
            profile = graph.settings.profile,
            session = session,
            probe = probe,
            probeAt = graph.lastProbeAt,
            quality = SmartDoctor.connectionQuality(inputs),
            diagnoses = SmartDoctor.diagnose(inputs, session),
            interventions = graph.stats.interventions.value,
            boost = graph.stats.tuner.boost,
            speed = speed,
            speedFailed = speedFailed,
        )
    }

    fun toggle() {
        graph.settings.autoPilot = !graph.settings.autoPilot
        refresh()
    }

    private var speedFailed = false

    /**
     * Test complet de la connexion : Wi-Fi et chemin jusqu'au serveur IPTV (quelques paquets), puis
     * débit Internet vers un point de mesure neutre. Le résultat est croisé avec la dernière lecture.
     */
    fun runDoctor() {
        if (busy.value != null) return
        val app = getApplication<Application>()
        viewModelScope.launch {
            busy.value = app.getString(R.string.speed_phase_net)
            val url = when (val a = graph.repo.account()) {
                is Account.Xtream -> a.account.baseUrl
                is Account.M3u -> a.url.takeIf { it.startsWith("http", true) }
                null -> null
            }
            graph.lastProbe = graph.probe.run(url, false) { busy.value = app.getString(R.string.speed_phase_net) }
            graph.lastProbeAt = System.currentTimeMillis()
            refresh()
            val result = graph.speedTest.run { phase, rate ->
                busy.value = when (phase) {
                    SpeedTest.Phase.PING -> app.getString(R.string.speed_phase_ping)
                    SpeedTest.Phase.UPLOAD -> app.getString(R.string.speed_phase_up)
                    SpeedTest.Phase.DOWNLOAD ->
                        if (rate == null) app.getString(R.string.speed_phase_down)
                        else app.getString(R.string.speed_phase_down_rate, "%.1f".format(rate))
                }
            }
            // Un test raté n'efface pas la dernière mesure réussie : il est seulement signalé.
            speedFailed = result.downMbps == null
            if (!speedFailed) graph.settings.lastSpeed = result
            busy.value = null
            refresh()
        }
    }
}

/** Tableau de bord AUTO PILOT + SMART DOCTOR. N'affiche que des valeurs mesurées ; sinon « non mesuré ». */
class AutoPilotFragment : Fragment(R.layout.fragment_autopilot) {
    private val vm: AutoPilotViewModel by viewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentAutopilotBinding.bind(view)
        val ctx = requireContext()
        val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        val none = getString(R.string.not_measured)

        b.toggle.setOnClickListener { vm.toggle() }
        b.doctor.setOnClickListener { vm.runDoctor() }

        viewLifecycleOwner.lifecycleScope.launch {
            vm.busy.collect { step ->
                val running = step != null
                b.doctor.isEnabled = !running
                b.progress.visibility = if (running) View.VISIBLE else View.GONE
                b.status.text = if (running) getString(R.string.diag_running, step) else getString(R.string.speed_run_hint)
            }
        }

        var shownDiagnoses: List<Diagnosis>? = null
        viewLifecycleOwner.lifecycleScope.launch {
            vm.ui.collect { ui ->
                b.toggle.text = getString(R.string.pilot_toggle, getString(if (ui.enabled) R.string.on else R.string.off))
                b.toggle.isSelected = ui.enabled

                val m = ui.session

                // Débit : uniquement des valeurs mesurées par le dernier test.
                val sp = ui.speed
                fun tierText(mbps: Float) = getString(
                    when (SpeedVerdict.tier(mbps)) {
                        SpeedTier.INSUFFICIENT -> R.string.speed_tier_insufficient
                        SpeedTier.SD -> R.string.speed_tier_sd
                        SpeedTier.HD -> R.string.speed_tier_hd
                        SpeedTier.FULL_HD -> R.string.speed_tier_fullhd
                        SpeedTier.UHD -> R.string.speed_tier_uhd
                    },
                )
                val down = sp?.downMbps
                b.downValue.text = down?.let { getString(R.string.speed_mbps, "%.1f".format(it)) } ?: none
                b.downValue.setTextColor(
                    PilotText.severityColor(
                        ctx,
                        down?.let {
                            when (SpeedVerdict.tier(it)) {
                                SpeedTier.INSUFFICIENT -> Severity.CRITICAL
                                SpeedTier.SD -> Severity.WARNING
                                else -> Severity.OK
                            }
                        },
                    ),
                )
                b.downDetail.text = down?.let { tierText(it) }.orEmpty()
                b.upValue.text = sp?.upMbps?.let { getString(R.string.speed_mbps, "%.1f".format(it)) } ?: none
                b.upDetail.text = sp?.let { getString(R.string.speed_tested_at, time.format(Date(it.atMs))) }.orEmpty()
                b.pingValue.text = sp?.pingMs?.let { getString(R.string.speed_ms, it.toInt().toString()) } ?: none
                b.pingDetail.text = sp?.jitterMs?.let { getString(R.string.speed_jitter, it.toInt().toString()) }.orEmpty()

                // Conclusion en clair : ce que la connexion permet, puis le premier point à corriger.
                val streamMbps = m?.videoBitrate?.takeIf { it > 0 }?.let { it / 1e6f }
                b.conclusion.text = when {
                    ui.speedFailed && sp == null -> getString(R.string.speed_failed)
                    sp == null && ui.probe == null -> getString(R.string.concl_none)
                    else -> buildList {
                        if (ui.speedFailed) add(getString(R.string.speed_failed))
                        if (down != null) add(getString(R.string.concl_speed, "%.1f".format(down), tierText(down)))
                        SpeedVerdict.enoughFor(down, streamMbps)?.let { ok ->
                            add(getString(if (ok) R.string.concl_stream_ok else R.string.concl_stream_tight, "%.1f".format(streamMbps)))
                        }
                        val issue = ui.diagnoses.firstOrNull { it.severity >= Severity.WARNING }
                        // « Aucun problème » n'est affirmé que si le réseau a réellement été testé dans cette session.
                        if (issue != null || ui.probe != null) add(
                            if (issue != null) {
                                val proof = issue.evidence.joinToString(", ").let { if (it.isEmpty()) "" else " ($it)" }
                                getString(R.string.concl_issue, PilotText.diagnosis(ctx, issue.code).first + proof)
                            }
                            else getString(R.string.concl_no_issue),
                        )
                    }.joinToString("\n")
                }

                b.playbackValue.text = when {
                    m == null -> getString(R.string.pilot_no_session)
                    m.active -> getString(R.string.pilot_playing, m.title)
                    else -> getString(R.string.pilot_last_session, m.title, formatDuration(m.watchMs))
                }
                b.connectionValue.text = when (ui.quality) {
                    Severity.OK -> getString(R.string.quality_good)
                    Severity.WARNING -> getString(R.string.quality_degraded)
                    Severity.CRITICAL -> getString(R.string.quality_bad)
                    else -> none
                }
                b.connectionValue.setTextColor(PilotText.severityColor(ctx, ui.quality))
                b.connectionDetail.text = ui.probe?.let { p ->
                    listOfNotNull(
                        p.transport,
                        p.rssiDbm?.let { "$it dBm" },
                        p.frequencyMhz?.let { if (it >= 4900) "5 GHz" else "2,4 GHz" },
                    ).joinToString(" · ")
                }.orEmpty()

                val incidents = m?.let { it.rebufferCount + it.reconnectCount + it.errors.size }
                b.incidentsValue.text = incidents?.toString() ?: none
                b.incidentsValue.setTextColor(
                    PilotText.severityColor(ctx, incidents?.let { if (it == 0) Severity.OK else Severity.WARNING }),
                )
                b.incidentsDetail.text = m?.let {
                    getString(R.string.pilot_incidents_detail, it.rebufferCount, it.reconnectCount, it.errors.size) +
                        if (it.decoderStalls > 0) " · " + getString(R.string.pilot_decoder_stalls, it.decoderStalls) else ""
                }.orEmpty()

                val tcp = ui.probe?.serverTcp
                b.serverValue.text = when {
                    tcp == null -> none
                    tcp.received == 0 -> getString(R.string.server_unreachable)
                    else -> getString(R.string.server_reachable, (tcp.avgMs ?: 0f).toInt())
                }
                b.serverValue.setTextColor(
                    PilotText.severityColor(ctx, tcp?.let { if (it.received == 0) Severity.CRITICAL else Severity.OK }),
                )
                b.serverDetail.text = if (ui.probeAt > 0) getString(R.string.pilot_tested_at, time.format(Date(ui.probeAt))) else ""

                b.profileValue.text = ui.profile.name
                b.profileDetail.text = if (ui.enabled && ui.profile == PlaybackProfile.AUTO && ui.boost > 0) {
                    getString(R.string.pilot_boost, ui.boost)
                } else {
                    ""
                }

                val stability = m?.stability
                b.stabilityValue.text = stability?.let { "$it / 100" } ?: none
                b.stabilityValue.setTextColor(
                    PilotText.severityColor(
                        ctx,
                        stability?.let { if (it >= 85) Severity.OK else if (it >= 60) Severity.WARNING else Severity.CRITICAL },
                    ),
                )
                b.stabilityDetail.text = m?.startupMs?.let { getString(R.string.pilot_startup, it) }.orEmpty()

                // La liste n'est reconstruite que si le diagnostic change (le focus est préservé).
                if (ui.diagnoses != shownDiagnoses) {
                    shownDiagnoses = ui.diagnoses
                    b.diagnoses.removeAllViews()
                    val inflater = LayoutInflater.from(ctx)
                    for (d in ui.diagnoses) {
                        val row = inflater.inflate(R.layout.item_diagnosis, b.diagnoses, false)
                        val (title, advice) = PilotText.diagnosis(ctx, d.code)
                        row.findViewById<TextView>(R.id.title).apply {
                            text = title
                            setTextColor(PilotText.severityColor(ctx, d.severity))
                        }
                        row.findViewById<TextView>(R.id.evidence).apply {
                            text = d.evidence.joinToString(" · ")
                            visibility = if (d.evidence.isEmpty()) View.GONE else View.VISIBLE
                        }
                        row.findViewById<TextView>(R.id.advice).text = advice
                        b.diagnoses.addView(row)
                    }
                }

                b.interventions.text = if (ui.interventions.isEmpty()) {
                    getString(R.string.pilot_no_intervention)
                } else {
                    ui.interventions.takeLast(12).reversed().joinToString("\n") {
                        time.format(Date(it.atMs)) + "  " + PilotText.intervention(ctx, it)
                    }
                }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    vm.refresh()
                    delay(2_000)
                }
            }
        }
    }
}
