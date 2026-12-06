package com.xenon.player

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.request.RequestOptions

class SeriesActivity : AppCompatActivity() {

    private var media: Media? = null
    private lateinit var list: RecyclerView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val m = Library.selected
        if (m == null) { finish(); return }
        media = m
        setContentView(R.layout.activity_series)

        findViewById<TextView>(R.id.title).text = m.title
        findViewById<TextView>(R.id.meta).text = "مسلسل · ${m.episodes.size} حلقة"
        val desc = findViewById<TextView>(R.id.desc)
        desc.text = m.desc
        desc.visibility = if (m.desc.isBlank()) View.GONE else View.VISIBLE

        val src: Any? = m.backdrop ?: m.image
        val bg = findViewById<ImageView>(R.id.bg)
        if (src != null) {
            Glide.with(this).load(src).apply(RequestOptions().centerCrop()).error(R.drawable.hero_default).into(bg)
        }

        list = findViewById(R.id.episodes)
        list.layoutManager = LinearLayoutManager(this)
    }

    override fun onResume() {
        super.onResume()
        val m = media ?: return
        val prefs = getSharedPreferences("xenon_pos", MODE_PRIVATE)
        list.adapter = EpisodeAdapter(m.episodes, prefs) { i ->
            Playlist.items = m.episodes
            startActivity(Intent(this, PlayerActivity::class.java).putExtra("index", i))
        }
        // focus the episode to resume (or the first one)
        var target = 0
        var bestTs = -1L
        m.episodes.forEachIndexed { i, ep ->
            val k = ep.uri.toString()
            if (prefs.getLong(k, 0L) > 5_000) {
                val t = prefs.getLong("$k#t", 0L)
                if (t >= bestTs) { bestTs = t; target = i }
            }
        }
        list.post {
            list.scrollToPosition(target)
            list.postDelayed({ list.findViewHolderForAdapterPosition(target)?.itemView?.requestFocus() }, 150)
        }
    }
}

class EpisodeAdapter(
    private val eps: List<VideoItem>,
    private val prefs: android.content.SharedPreferences,
    private val onClick: (Int) -> Unit
) : RecyclerView.Adapter<EpisodeAdapter.VH>() {

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val num: TextView = v.findViewById(R.id.num)
        val title: TextView = v.findViewById(R.id.ep_title)
        val prog: ProgressBar = v.findViewById(R.id.ep_prog)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_episode, parent, false))

    override fun onBindViewHolder(h: VH, position: Int) {
        val ep = eps[position]
        h.num.text = (position + 1).toString()
        h.title.text = ep.title
        val k = ep.uri.toString()
        val pos = prefs.getLong(k, 0L)
        val d = prefs.getLong("$k#d", 0L)
        if (pos > 5_000 && d > 0) {
            h.prog.visibility = View.VISIBLE
            h.prog.progress = ((pos.toFloat() / d).coerceIn(0f, 1f) * 1000).toInt()
        } else {
            h.prog.visibility = View.GONE
        }
        h.itemView.setOnClickListener { onClick(h.bindingAdapterPosition) }
    }

    override fun getItemCount() = eps.size
}
