package com.xenon.player

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions
import com.bumptech.glide.request.RequestOptions

class MainActivity : AppCompatActivity() {

    private lateinit var heroBg: ImageView
    private lateinit var heroInfo: View
    private lateinit var heroTitle: TextView
    private lateinit var heroMeta: TextView
    private lateinit var heroDesc: TextView
    private lateinit var btnPlay: TextView
    private lateinit var btnEpisodes: TextView
    private lateinit var rowsView: RecyclerView
    private lateinit var empty: TextView
    private lateinit var tabViews: List<TextView>
    private lateinit var rowsAdapter: RowsAdapter

    private var tab = 0
    private var featured: Media? = null
    private var pendingHero: Media? = null
    private var loaded = false
    private val handler = Handler(Looper.getMainLooper())
    private val heroRunnable = Runnable { pendingHero?.let { showHero(it) } }
    private val prefs by lazy { getSharedPreferences("xenon_pos", MODE_PRIVATE) }

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) Toast.makeText(this, R.string.need_permission, Toast.LENGTH_LONG).show()
            loadLibrary()
        }

    private val folderLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                try {
                    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (_: Exception) { }
                getSharedPreferences("xenon", MODE_PRIVATE).edit().putString("tree", uri.toString()).apply()
                loadLibrary()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        heroBg = findViewById(R.id.hero_bg)
        heroInfo = findViewById(R.id.hero_info)
        heroTitle = findViewById(R.id.hero_title)
        heroMeta = findViewById(R.id.hero_meta)
        heroDesc = findViewById(R.id.hero_desc)
        btnPlay = findViewById(R.id.btn_play)
        btnEpisodes = findViewById(R.id.btn_episodes)
        rowsView = findViewById(R.id.rows)
        empty = findViewById(R.id.empty)

        tabViews = listOf(R.id.tab_home, R.id.tab_movies, R.id.tab_series).map { findViewById<TextView>(it) }
        tabViews.forEachIndexed { i, v ->
            v.setOnFocusChangeListener { _, has -> if (has) selectTab(i) }
            v.setOnClickListener { selectTab(i) }
        }
        tabViews[0].isSelected = true

        rowsAdapter = RowsAdapter(
            onFocus = { m ->
                pendingHero = m
                handler.removeCallbacks(heroRunnable)
                handler.postDelayed(heroRunnable, 120)
            },
            onClick = { c -> onCardClick(c) }
        )
        rowsView.layoutManager = LinearLayoutManager(this)
        rowsView.adapter = rowsAdapter

        btnPlay.setOnClickListener { featured?.let { play(it, cardOf(it).resume.coerceAtLeast(0)) } }
        btnEpisodes.setOnClickListener { featured?.let { openSeries(it) } }
        findViewById<View>(R.id.btn_folder).setOnClickListener {
            try {
                folderLauncher.launch(null)
            } catch (e: Exception) {
                Toast.makeText(this, "Folder picker not available on this device", Toast.LENGTH_LONG).show()
            }
        }
        findViewById<View>(R.id.btn_refresh).setOnClickListener { ensurePermissionThenLoad() }

        ensurePermissionThenLoad()
    }

    override fun onResume() {
        super.onResume()
        if (loaded) render(true) // refresh "continue watching" after playing
    }

    private fun permissionName() =
        if (Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_VIDEO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    private fun hasPermission() =
        ContextCompat.checkSelfPermission(this, permissionName()) == PackageManager.PERMISSION_GRANTED

    private fun ensurePermissionThenLoad() {
        if (hasPermission()) loadLibrary() else permissionLauncher.launch(permissionName())
    }

    private fun loadLibrary() {
        val treeStr = getSharedPreferences("xenon", MODE_PRIVATE).getString("tree", null)
        val canRead = hasPermission()
        Thread {
            var res = ScanResult(emptyList(), emptyList(), emptyList())
            try {
                res = Scanner.scan(this, treeStr?.let { Uri.parse(it) }, canRead)
            } catch (_: Exception) { }
            runOnUiThread {
                Library.movies = res.movies
                Library.series = res.series
                Library.others = res.others
                loaded = true
                render(true)
            }
        }.start()
    }

    // ---------- data for the screen ----------

    private fun cardOf(m: Media, cont: Boolean = false): CardData {
        var resume = -1
        var prog = 0f
        var ts = 0L
        m.episodes.forEachIndexed { i, ep ->
            val k = ep.uri.toString()
            val pos = prefs.getLong(k, 0L)
            val t = prefs.getLong("$k#t", 0L)
            if (pos > 5_000 && t >= ts) {
                resume = i
                ts = t
                val d = prefs.getLong("$k#d", 0L)
                prog = if (d > 0) (pos.toFloat() / d).coerceIn(0f, 1f) else 0f
            }
        }
        return CardData(m, prog, resume, ts, cont)
    }

    private fun buildRows(): List<RowData> {
        val rows = mutableListOf<RowData>()
        fun chunked(title: String, list: List<Media>) {
            list.map { cardOf(it) }.chunked(8).forEachIndexed { i, part ->
                rows.add(RowData(if (i == 0) title else "", part))
            }
        }
        when (tab) {
            0 -> {
                val all = Library.movies + Library.series + Library.others
                val cont = all.map { cardOf(it, true) }.filter { it.resume >= 0 }.sortedByDescending { it.ts }
                if (cont.isNotEmpty()) rows.add(RowData("متابعة المشاهدة", cont))
                if (Library.movies.isNotEmpty()) rows.add(RowData("أفلام", Library.movies.map { cardOf(it) }))
                if (Library.series.isNotEmpty()) rows.add(RowData("مسلسلات", Library.series.map { cardOf(it) }))
                if (Library.others.isNotEmpty()) rows.add(RowData("فيديوهات أخرى", Library.others.map { cardOf(it) }))
            }
            1 -> chunked("أفلام", Library.movies)
            2 -> chunked("مسلسلات", Library.series)
        }
        return rows
    }

    private fun selectTab(i: Int) {
        if (i == tab) return
        tab = i
        tabViews.forEachIndexed { idx, v -> v.isSelected = idx == i }
        render(false)
    }

    private fun render(focusFirst: Boolean) {
        val rows = buildRows()
        rowsAdapter.submit(rows)
        val any = rows.isNotEmpty()
        val nothingAtAll = Library.movies.isEmpty() && Library.series.isEmpty() && Library.others.isEmpty()
        empty.visibility = if (nothingAtAll) View.VISIBLE else View.GONE
        heroInfo.visibility = if (any) View.VISIBLE else View.INVISIBLE
        rowsView.visibility = if (any) View.VISIBLE else View.INVISIBLE

        val first = rows.firstOrNull()?.cards?.firstOrNull()?.media
        if (first != null) showHero(first) else heroBg.setImageResource(R.drawable.hero_default)

        if (focusFirst && first != null) {
            rowsView.postDelayed({ rowsAdapter.firstCardView(rowsView)?.requestFocus() }, 250)
        }
    }

    private fun showHero(m: Media) {
        featured = m
        heroTitle.text = m.title
        heroMeta.text = when (m.kind) {
            Kind.MOVIE -> if (m.episodes.size > 1) "فيلم · ${m.episodes.size} أجزاء" else "فيلم"
            Kind.SERIES -> "مسلسل · ${m.episodes.size} حلقة"
            Kind.OTHER -> "فيديو"
        }
        heroDesc.text = m.desc
        heroDesc.visibility = if (m.desc.isBlank()) View.GONE else View.VISIBLE
        btnEpisodes.visibility = if (m.kind == Kind.SERIES) View.VISIBLE else View.GONE

        val src: Any? = m.backdrop ?: m.image ?: m.episodes.firstOrNull()?.uri
        if (src != null) {
            Glide.with(this)
                .load(src)
                .apply(RequestOptions().frame(5_000_000).centerCrop())
                .transition(DrawableTransitionOptions.withCrossFade(250))
                .error(R.drawable.hero_default)
                .into(heroBg)
        } else {
            heroBg.setImageResource(R.drawable.hero_default)
        }
    }

    // ---------- actions ----------

    private fun onCardClick(c: CardData) {
        if (c.media.kind == Kind.SERIES && !c.cont) openSeries(c.media)
        else play(c.media, c.resume.coerceAtLeast(0))
    }

    private fun play(m: Media, index: Int) {
        Playlist.items = m.episodes
        startActivity(Intent(this, PlayerActivity::class.java).putExtra("index", index))
    }

    private fun openSeries(m: Media) {
        Library.selected = m
        startActivity(Intent(this, SeriesActivity::class.java))
    }
}
