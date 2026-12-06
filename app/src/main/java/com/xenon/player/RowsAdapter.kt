package com.xenon.player

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.request.RequestOptions

data class CardData(
    val media: Media,
    val progress: Float,
    val resume: Int,
    val ts: Long,
    val cont: Boolean = false
)

data class RowData(val title: String, val cards: List<CardData>)

class RowsAdapter(
    private val onFocus: (Media) -> Unit,
    private val onClick: (CardData) -> Unit
) : RecyclerView.Adapter<RowsAdapter.VH>() {

    private var rows: List<RowData> = emptyList()

    fun submit(r: List<RowData>) {
        rows = r
        notifyDataSetChanged()
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val title: TextView = v.findViewById(R.id.row_title)
        val rv: RecyclerView = v.findViewById(R.id.row_list)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_row, parent, false)
        val vh = VH(v)
        vh.rv.layoutManager = LinearLayoutManager(parent.context, LinearLayoutManager.HORIZONTAL, false)
        return vh
    }

    override fun onBindViewHolder(h: VH, position: Int) {
        val row = rows[position]
        h.title.text = row.title
        h.title.visibility = if (row.title.isEmpty()) View.GONE else View.VISIBLE
        h.rv.adapter = CardAdapter(row.cards, onFocus, onClick)
    }

    override fun getItemCount() = rows.size

    fun firstCardView(rv: RecyclerView): View? {
        val vh = rv.findViewHolderForAdapterPosition(0) as? VH ?: return null
        return vh.rv.findViewHolderForAdapterPosition(0)?.itemView
    }
}

class CardAdapter(
    private val cards: List<CardData>,
    private val onFocus: (Media) -> Unit,
    private val onClick: (CardData) -> Unit
) : RecyclerView.Adapter<CardAdapter.VH>() {

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val img: ImageView = v.findViewById(R.id.img)
        val prog: ProgressBar = v.findViewById(R.id.prog)
        val name: TextView = v.findViewById(R.id.name)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_card, parent, false))

    override fun onBindViewHolder(h: VH, position: Int) {
        val c = cards[position]
        val m = c.media
        h.name.text = m.title
        val src: Any? = m.image ?: m.backdrop ?: m.episodes.firstOrNull()?.uri
        if (src != null) {
            Glide.with(h.img)
                .load(src)
                .apply(RequestOptions().frame(3_000_000).centerCrop())
                .placeholder(R.drawable.thumb_placeholder)
                .error(R.drawable.thumb_placeholder)
                .into(h.img)
        } else {
            h.img.setImageResource(R.drawable.thumb_placeholder)
        }
        h.prog.visibility = if (c.progress > 0f) View.VISIBLE else View.GONE
        h.prog.progress = (c.progress * 1000).toInt()
        h.itemView.setOnFocusChangeListener { _, has -> if (has) onFocus(m) }
        h.itemView.setOnClickListener { onClick(c) }
    }

    override fun getItemCount() = cards.size
}
