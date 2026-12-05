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
)

fun StreamEntity.tile() = Tile(type, id, name, icon, rating, this)

fun HistoryEntity.tile(): Tile {
    val progress = if (type != StreamType.LIVE && durationMs > 0) {
        "${formatDuration(positionMs)} / ${formatDuration(durationMs)}"
    } else {
        null
    }
    return Tile(type, id, name, icon, progress, this)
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
) : RecyclerView.Adapter<TileAdapter.Holder>() {

    val items = ArrayList<Tile>()
    var onNearEnd: (() -> Unit)? = null
    var onNearStart: (() -> Unit)? = null
    var selectedId: Long = -1

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val title: TextView = view.findViewById(R.id.title)
        val subtitle: TextView? = view.findViewById(R.id.subtitle)
        val image: ImageView? = view.findViewById(R.id.image)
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
        if (onFocus != null) {
            holder.itemView.setOnFocusChangeListener { _, focused ->
                if (focused) items.getOrNull(holder.bindingAdapterPosition)?.let(onFocus)
            }
        }
        return holder
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        holder.title.text = item.title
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
