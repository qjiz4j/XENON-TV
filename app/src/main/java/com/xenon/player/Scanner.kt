package com.xenon.player

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import java.io.File

/** Same API over normal files (/storage/...) and Storage Access Framework folders. */
interface Node {
    val name: String
    val isDir: Boolean
    val uri: Uri
    val size: Long
    fun children(): List<Node>
    fun readText(): String?
}

class FileNode(private val f: File) : Node {
    override val name: String get() = f.name
    override val isDir: Boolean get() = f.isDirectory
    override val uri: Uri get() = Uri.fromFile(f)
    override val size: Long get() = f.length()
    override fun children(): List<Node> = try {
        f.listFiles()?.map { FileNode(it) } ?: emptyList()
    } catch (_: Exception) { emptyList() }
    override fun readText(): String? = try { f.readText().take(2000) } catch (_: Exception) { null }
}

class DocNode(private val ctx: Context, private val d: DocumentFile) : Node {
    override val name: String get() = d.name ?: ""
    override val isDir: Boolean get() = d.isDirectory
    override val uri: Uri get() = d.uri
    override val size: Long get() = d.length()
    override fun children(): List<Node> = try {
        d.listFiles().map { DocNode(ctx, it) }
    } catch (_: Exception) { emptyList() }
    override fun readText(): String? = try {
        ctx.contentResolver.openInputStream(d.uri)?.bufferedReader()?.use { it.readText().take(2000) }
    } catch (_: Exception) { null }
}

data class ScanResult(val movies: List<Media>, val series: List<Media>, val others: List<Media>)

object Scanner {
    private val videoExt = setOf(
        "mp4", "mkv", "avi", "mov", "m4v", "ts", "webm", "3gp",
        "wmv", "flv", "mpg", "mpeg", "m2ts", "mts", "vob"
    )
    private val imgExt = setOf("jpg", "jpeg", "png", "webp")
    private val movieNames = setOf("movies", "movie", "films", "film", "أفلام", "افلام")
    private val seriesNames = setOf("series", "tv", "shows", "tv shows", "مسلسلات")
    private val posterNames = listOf("poster", "cover", "folder", "thumb")
    private val backdropNames = listOf("backdrop", "fanart", "background", "banner")
    private val skipDirs = setOf("android", "lost.dir", ".thumbnails")

    private fun ext(n: String) = n.substringAfterLast('.', "").lowercase()
    private fun base(n: String) = n.substringBeforeLast('.', n)
    private fun isVideo(n: Node) = !n.isDir && ext(n.name) in videoExt
    private fun isImg(n: Node) = !n.isDir && ext(n.name) in imgExt
    private fun video(n: Node) = VideoItem(n.uri, base(n.name), 0L, n.size)

    private fun naturalCmp(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            if (a[i].isDigit() && b[j].isDigit()) {
                val si = i
                while (i < a.length && a[i].isDigit()) i++
                val sj = j
                while (j < b.length && b[j].isDigit()) j++
                val na = a.substring(si, i).trimStart('0')
                val nb = b.substring(sj, j).trimStart('0')
                if (na.length != nb.length) return na.length - nb.length
                val c = na.compareTo(nb)
                if (c != 0) return c
            } else {
                if (a[i] != b[j]) return a[i] - b[j]
                i++
                j++
            }
        }
        return (a.length - i) - (b.length - j)
    }

    private val natural = Comparator<Node> { a, b -> naturalCmp(a.name.lowercase(), b.name.lowercase()) }

    private fun pickImage(kids: List<Node>, names: List<String>): Uri? =
        kids.firstOrNull { isImg(it) && base(it.name).lowercase() in names }?.uri

    private fun findSections(dir: Node, depth: Int, movies: MutableList<Node>, series: MutableList<Node>) {
        if (depth > 3) return
        for (c in dir.children()) {
            if (!c.isDir) continue
            val n = c.name.lowercase().trim()
            if (n.startsWith(".") || n in skipDirs) continue
            when {
                n in movieNames -> movies.add(c)
                n in seriesNames -> series.add(c)
                else -> findSections(c, depth + 1, movies, series)
            }
        }
    }

    private fun buildMovies(dir: Node): List<Media> {
        val kids = dir.children().filter { !it.name.startsWith(".") }.sortedWith(natural)
        val out = mutableListOf<Media>()
        for (k in kids) {
            if (isVideo(k)) {
                val b = base(k.name)
                val bl = b.lowercase()
                val poster = kids.firstOrNull { isImg(it) && base(it.name).equals(b, true) }?.uri
                val backdrop = kids.firstOrNull {
                    isImg(it) && base(it.name).lowercase() in listOf("$bl-backdrop", "${bl}_backdrop", "$bl-fanart")
                }?.uri
                val desc = kids.firstOrNull { !it.isDir && ext(it.name) == "txt" && base(it.name).equals(b, true) }?.readText()
                out.add(Media(b, poster, backdrop ?: poster, desc?.trim() ?: "", Kind.MOVIE, listOf(video(k))))
            } else if (k.isDir) {
                val inner = k.children().filter { !it.name.startsWith(".") }
                val vids = inner.filter { isVideo(it) }.sortedWith(natural)
                if (vids.isEmpty()) continue
                val poster = pickImage(inner, posterNames)
                val backdrop = pickImage(inner, backdropNames)
                val desc = inner.firstOrNull { !it.isDir && ext(it.name) == "txt" }?.readText()
                out.add(Media(k.name, poster, backdrop ?: poster, desc?.trim() ?: "", Kind.MOVIE, vids.map { video(it) }))
            }
        }
        return out
    }

    private fun collectEpisodes(dir: Node, depth: Int, out: MutableList<VideoItem>) {
        val kids = dir.children().filter { !it.name.startsWith(".") }.sortedWith(natural)
        for (k in kids) if (isVideo(k)) out.add(video(k))
        if (depth < 2) for (k in kids) if (k.isDir) collectEpisodes(k, depth + 1, out)
    }

    private fun buildSeries(dir: Node): List<Media> {
        val out = mutableListOf<Media>()
        for (k in dir.children().filter { it.isDir && !it.name.startsWith(".") }.sortedWith(natural)) {
            val eps = mutableListOf<VideoItem>()
            collectEpisodes(k, 0, eps)
            if (eps.isEmpty()) continue
            val inner = k.children()
            val poster = pickImage(inner, posterNames)
            val backdrop = pickImage(inner, backdropNames)
            val desc = inner.firstOrNull { !it.isDir && ext(it.name) == "txt" }?.readText()
            out.add(Media(k.name, poster, backdrop ?: poster, desc?.trim() ?: "", Kind.SERIES, eps))
        }
        return out
    }

    private fun scanMediaStore(ctx: Context): List<VideoItem> {
        val baseUri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val proj = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE
        )
        val out = mutableListOf<VideoItem>()
        ctx.contentResolver.query(baseUri, proj, null, null, null)?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val iName = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val iDur = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            val iSize = c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
            while (c.moveToNext()) {
                val name = c.getString(iName) ?: continue
                out.add(VideoItem(ContentUris.withAppendedId(baseUri, c.getLong(iId)), base(name), c.getLong(iDur), c.getLong(iSize)))
            }
        }
        return out
    }

    fun scan(ctx: Context, tree: Uri?, canRead: Boolean): ScanResult {
        val roots = mutableListOf<Node>()
        if (canRead) {
            try {
                File("/storage").listFiles()?.forEach { f ->
                    if (f.name == "self") return@forEach
                    if (f.name == "emulated") f.listFiles()?.forEach { roots.add(FileNode(it)) }
                    else roots.add(FileNode(f))
                }
            } catch (_: Exception) { }
        }
        if (tree != null) {
            try { DocumentFile.fromTreeUri(ctx, tree)?.let { roots.add(DocNode(ctx, it)) } } catch (_: Exception) { }
        }

        val movieDirs = mutableListOf<Node>()
        val seriesDirs = mutableListOf<Node>()
        for (r in roots) {
            val n = r.name.lowercase().trim()
            when {
                n in movieNames -> movieDirs.add(r)
                n in seriesNames -> seriesDirs.add(r)
                else -> findSections(r, 0, movieDirs, seriesDirs)
            }
        }

        val movies = LinkedHashMap<String, Media>()
        val series = LinkedHashMap<String, Media>()
        for (d in movieDirs) for (m in buildMovies(d)) movies.putIfAbsent(m.title.lowercase(), m)
        for (d in seriesDirs) for (m in buildSeries(d)) series.putIfAbsent(m.title.lowercase(), m)

        val used = HashSet<String>()
        for (m in movies.values + series.values) for (e in m.episodes) used.add(e.title.lowercase() + "|" + e.size)

        val others = mutableListOf<Media>()
        if (canRead) {
            try {
                for (v in scanMediaStore(ctx)) {
                    if (used.add(v.title.lowercase() + "|" + v.size)) {
                        others.add(Media(v.title, null, null, "", Kind.OTHER, listOf(v)))
                    }
                }
            } catch (_: Exception) { }
        }
        return ScanResult(
            movies.values.toList(),
            series.values.toList(),
            others.sortedBy { it.title.lowercase() }
        )
    }
}
