package com.alpha.player.ui

import android.app.Activity
import android.content.Context
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.recyclerview.widget.RecyclerView
import coil.dispose
import coil.load
import com.alpha.player.AlphaApp
import com.alpha.player.AppGraph
import com.alpha.player.R
import com.alpha.player.data.db.HistoryEntity
import com.alpha.player.data.db.StreamEntity
import com.alpha.player.data.db.StreamType
import com.alpha.player.data.xtream.ApiException

val Context.graph: AppGraph get() = (applicationContext as AlphaApp).graph
val Fragment.graph: AppGraph get() = requireContext().graph

fun Context.toast(text: CharSequence) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

fun Context.apiMessage(e: ApiException): String = when (e.reason) {
    ApiException.Reason.NETWORK -> getString(R.string.api_err_network, e.message.orEmpty())
    ApiException.Reason.AUTH -> getString(R.string.api_err_auth, e.message.orEmpty())
    ApiException.Reason.HTTP -> getString(R.string.api_err_http, e.message.orEmpty())
    ApiException.Reason.FORMAT -> getString(R.string.api_err_format)
    ApiException.Reason.CLEARTEXT -> getString(R.string.api_err_cleartext, e.message.orEmpty())
}

fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

/** Élément affichable générique (chaîne, film, série, entrée d'historique). */
data class Tile(
    val type: Int,
    val id: Long,
    val title: String,
    val icon: String?,
    val subtitle: String? = null,
    val ref: Any? = null,
    /** Avancement de lecture en pourcentage ; -1 = pas de barre. */
    val progress: Int = -1,
)

fun StreamEntity.tile() = Tile(type, id, name, icon, rating, this)

/** Chaîne en direct : son numéro (à composer sur la télécommande) et un signalement si sa dernière lecture a échoué. */
fun StreamEntity.liveTile(ctx: Context, failing: Set<Long>): Tile {
    val number = ctx.getString(R.string.channel_number, position + 1)
    return Tile(type, id, name, icon, if (id in failing) number + "  ·  " + ctx.getString(R.string.channel_failing) else number, this)
}

fun HistoryEntity.tile(): Tile {
    val progress = if (type != StreamType.LIVE && durationMs > 0) {
        "${formatDuration(positionMs)} / ${formatDuration(durationMs)}"
    } else {
        null
    }
    val percent = if (type != StreamType.LIVE && durationMs > 0) (positionMs * 100 / durationMs).toInt().coerceIn(1, 100) else -1
    return Tile(type, id, name, icon, progress, this, percent)
}

/**
 * Adaptateur unique pour toutes les listes de contenus.
 * Pagination bidirectionnelle : [onNearEnd] / [onNearStart] demandent la page suivante/précédente,
 * de sorte que seule une fenêtre du catalogue est chargée depuis la base.
 */
class TileAdapter(
    private val layout: Int,
    private val onClick: (Tile) -> Unit,
    private val onLongClick: ((Tile) -> Unit)? = null,
    private val onFocus: ((Tile) -> Unit)? = null,
    /** Agrandissement de l'élément ciblé à la télécommande (1 = aucun). */
    private val focusScale: Float = 1f,
) : RecyclerView.Adapter<TileAdapter.Holder>() {

    val items = ArrayList<Tile>()
    var onNearEnd: (() -> Unit)? = null
    var onNearStart: (() -> Unit)? = null
    var selectedId: Long = -1

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val title: TextView = view.findViewById(R.id.title)
        val subtitle: TextView? = view.findViewById(R.id.subtitle)
        val image: ImageView? = view.findViewById(R.id.image)
        val progress: android.widget.ProgressBar? = view.findViewById(R.id.progress)
    }

    fun submit(list: List<Tile>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    fun append(list: List<Tile>) {
        if (list.isEmpty()) return
        val start = items.size
        items.addAll(list)
        notifyItemRangeInserted(start, list.size)
    }

    fun prepend(list: List<Tile>) {
        if (list.isEmpty()) return
        items.addAll(0, list)
        notifyItemRangeInserted(0, list.size)
    }

    override fun getItemCount() = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val holder = Holder(LayoutInflater.from(parent.context).inflate(layout, parent, false))
        holder.itemView.setOnClickListener {
            items.getOrNull(holder.bindingAdapterPosition)?.let(onClick)
        }
        if (onLongClick != null) {
            holder.itemView.setOnLongClickListener {
                items.getOrNull(holder.bindingAdapterPosition)?.let(onLongClick)
                true
            }
        }
        if (onFocus != null || focusScale != 1f) {
            holder.itemView.setOnFocusChangeListener { v, focused ->
                if (focusScale != 1f) {
                    val to = if (focused) focusScale else 1f
                    v.animate().scaleX(to).scaleY(to).setDuration(110).start()
                    v.elevation = if (focused) 8f else 0f
                }
                if (focused && onFocus != null) items.getOrNull(holder.bindingAdapterPosition)?.let(onFocus)
            }
        }
        return holder
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        holder.title.text = item.title
        holder.progress?.let {
            it.visibility = if (item.progress >= 0) View.VISIBLE else View.GONE
            it.progress = item.progress.coerceAtLeast(0)
        }
        holder.subtitle?.let {
            it.text = item.subtitle.orEmpty()
            it.visibility = if (item.subtitle.isNullOrEmpty()) View.GONE else View.VISIBLE
        }
        holder.itemView.isSelected = item.id == selectedId
        holder.image?.let { image ->
            // Chargement différé : l'image n'est demandée qu'à l'affichage de la ligne,
            // redimensionnée à la taille de la vue, et annulée dès que la ligne est recyclée.
            if (item.icon.isNullOrBlank()) {
                image.dispose()
                image.setImageResource(R.drawable.placeholder)
            } else {
                image.load(item.icon) {
                    placeholder(R.drawable.placeholder)
                    error(R.drawable.placeholder)
                }
            }
        }
        if (position >= items.size - 12) onNearEnd?.invoke()
        if (position <= 8) onNearStart?.invoke()
    }

    override fun onViewRecycled(holder: Holder) {
        holder.image?.dispose()
        if (focusScale != 1f) {
            holder.itemView.animate().cancel()
            holder.itemView.scaleX = 1f
            holder.itemView.scaleY = 1f
        }
    }
}

/** Ligne texte simple : réglages, catégories, saisons, programmes. */
data class TextRow(val title: String, val value: String? = null, val id: String = "", val ref: Any? = null)

class TextRowAdapter(
    private val layout: Int = R.layout.item_row,
    private val onClick: (TextRow) -> Unit,
    private val onLongClick: ((TextRow) -> Unit)? = null,
    private val onFocus: ((TextRow) -> Unit)? = null,
) : RecyclerView.Adapter<TextRowAdapter.Holder>() {

    private val items = ArrayList<TextRow>()
    var selectedId: String? = null

    private companion object {
        const val PAYLOAD_SELECTION = "selection"
    }

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val title: TextView = view.findViewById(R.id.title)
        val value: TextView? = view.findViewById(R.id.value)
    }

    fun submit(list: List<TextRow>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun getItemCount() = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val holder = Holder(LayoutInflater.from(parent.context).inflate(layout, parent, false))
        holder.itemView.setOnClickListener { items.getOrNull(holder.bindingAdapterPosition)?.let(onClick) }
        if (onLongClick != null) {
            holder.itemView.setOnLongClickListener {
                items.getOrNull(holder.bindingAdapterPosition)?.let(onLongClick)
                true
            }
        }
        if (onFocus != null) {
            holder.itemView.setOnFocusChangeListener { _, focused ->
                if (focused) items.getOrNull(holder.bindingAdapterPosition)?.let(onFocus)
            }
        }
        return holder
    }

    /** Change la ligne surlignée sans relier toute la liste (le focus télécommande est préservé). */
    fun select(id: String?) {
        if (id == selectedId) return
        val old = items.indexOfFirst { it.id == selectedId }
        selectedId = id
        val new = items.indexOfFirst { it.id == id }
        if (old >= 0) notifyItemChanged(old, PAYLOAD_SELECTION)
        if (new >= 0) notifyItemChanged(new, PAYLOAD_SELECTION)
    }

    override fun onBindViewHolder(holder: Holder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isNotEmpty()) {
            holder.itemView.isSelected = selectedId != null && items[position].id == selectedId
        } else {
            onBindViewHolder(holder, position)
        }
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        holder.title.text = item.title
        holder.value?.let {
            it.text = item.value.orEmpty()
            it.visibility = if (item.value.isNullOrEmpty()) View.GONE else View.VISIBLE
        }
        holder.itemView.isSelected = selectedId != null && item.id == selectedId
    }
}

object Dialogs {
    fun choose(ctx: Context, title: CharSequence, labels: List<String>, checked: Int, onPick: (Int) -> Unit) {
        AlertDialog.Builder(ctx, R.style.AlphaDialog)
            .setTitle(title)
            .setSingleChoiceItems(labels.toTypedArray(), checked) { dialog, which ->
                dialog.dismiss()
                onPick(which)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    fun confirm(ctx: Context, message: CharSequence, onYes: () -> Unit) {
        AlertDialog.Builder(ctx, R.style.AlphaDialog)
            .setMessage(message)
            .setPositiveButton(R.string.confirm) { _, _ -> onYes() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    fun pin(ctx: Context, title: CharSequence, onEntered: (String) -> Unit) {
        val input = EditText(ctx).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            setTextColor(ctx.getColor(R.color.text_primary))
            maxLines = 1
        }
        val pad = (20 * ctx.resources.displayMetrics.density).toInt()
        val box = android.widget.FrameLayout(ctx).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        AlertDialog.Builder(ctx, R.style.AlphaDialog)
            .setTitle(title)
            .setView(box)
            .setPositiveButton(R.string.ok) { _, _ -> onEntered(input.text.toString()) }
            .setNegativeButton(R.string.cancel, null)
            .show()
        input.requestFocus()
    }

    /** Saisie d'un texte court (nom d'acteur, par exemple). Un texte vide est transmis tel quel. */
    fun text(ctx: Context, title: CharSequence, initial: String, onEntered: (String) -> Unit) {
        val input = EditText(ctx).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setTextColor(ctx.getColor(R.color.text_primary))
            maxLines = 1
            setText(initial)
            setSelection(initial.length)
        }
        val pad = (20 * ctx.resources.displayMetrics.density).toInt()
        val box = android.widget.FrameLayout(ctx).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        AlertDialog.Builder(ctx, R.style.AlphaDialog)
            .setTitle(title)
            .setView(box)
            .setPositiveButton(R.string.ok) { _, _ -> onEntered(input.text.toString().trim()) }
            .setNegativeButton(R.string.cancel, null)
            .show()
        input.requestFocus()
    }

    /** Exécute [onGranted] directement si aucun PIN n'est défini, sinon après saisie correcte. */
    fun requirePin(activity: Activity, onGranted: () -> Unit) {
        val settings = activity.graph.settings
        if (!settings.hasPin) {
            onGranted()
            return
        }
        pin(activity, activity.getString(R.string.pin_enter)) { entered ->
            if (settings.checkPin(entered)) onGranted() else activity.toast(activity.getString(R.string.pin_wrong))
        }
    }
}

/** Comptes enregistrés : changer de compte ou en ajouter un (protégé par le code parental s'il existe). */
object AccountsUi {
    fun show(a: androidx.fragment.app.FragmentActivity) {
        Dialogs.requirePin(a) {
            val repo = a.graph.repo
            val accounts = repo.savedAccounts()
            val active = repo.activeAccountId
            val labels = accounts.map { it.label } + a.getString(R.string.accounts_add)
            Dialogs.choose(a, a.getString(R.string.set_accounts), labels, accounts.indexOfFirst { it.id == active }) { which ->
                when {
                    which >= accounts.size -> a.startActivity(
                        android.content.Intent(a, LoginActivity::class.java).putExtra(LoginActivity.EXTRA_ADD, true),
                    )
                    accounts[which].id != active -> Dialogs.confirm(a, a.getString(R.string.accounts_switch, accounts[which].label)) {
                        repo.switchAccount(accounts[which].id)
                        (a.applicationContext as com.alpha.player.AlphaApp).restart()
                    }
                }
            }
        }
    }
}

/** Mise à jour de l'application : vérification, accord de l'utilisateur, téléchargement, installation. */
object UpdateUi {
    fun run(a: androidx.appcompat.app.AppCompatActivity) {
        val scope = (a as androidx.lifecycle.LifecycleOwner).lifecycleScope
        a.toast(a.getString(R.string.update_checking))
        scope.launch {
            val info = try {
                a.graph.updater.latest()
            } catch (_: Exception) {
                a.toast(a.getString(R.string.update_error))
                return@launch
            }
            val current = com.alpha.player.BuildConfig.VERSION_NAME
            a.graph.settings.lastUpdateCheck = System.currentTimeMillis()
            a.graph.settings.availableVersion = info?.version.orEmpty()
            if (info == null || !com.alpha.player.core.VersionCompare.isNewer(info.version, current)) {
                a.toast(a.getString(R.string.update_none, current))
                return@launch
            }
            val size = "%.1f".format(info.sizeBytes / 1_048_576.0)
            Dialogs.confirm(a, a.getString(R.string.update_confirm, info.version, current, size)) { download(a, info) }
        }
    }

    private fun download(a: androidx.appcompat.app.AppCompatActivity, info: com.alpha.player.core.UpdateInfo) {
        val updater = a.graph.updater
        if (!updater.canInstall()) {
            // Autorisation Android « installer des applications inconnues » : l'utilisateur l'accorde puis relance.
            a.toast(a.getString(R.string.update_allow))
            runCatching { a.startActivity(updater.permissionIntent()) }
            return
        }
        val dialog = AlertDialog.Builder(a, R.style.AlphaDialog)
            .setMessage(a.getString(R.string.update_downloading, 0))
            .setCancelable(false)
            .show()
        a.lifecycleScope.launch {
            try {
                val file = updater.download(info) { percent ->
                    a.runOnUiThread { dialog.setMessage(a.getString(R.string.update_downloading, percent)) }
                }
                dialog.dismiss()
                a.startActivity(updater.installIntent(file))
            } catch (_: Exception) {
                dialog.dismiss()
                a.toast(a.getString(R.string.update_error))
            }
        }
    }
}
