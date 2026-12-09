package com.galaxyswitchos.com

import android.content.Context
import android.graphics.ImageDecoder
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.edit
import androidx.core.net.toUri
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

// BLOQUE: MODELOS DEL CONTENIDO EXTRAÍDO
internal enum class GameMediaKind(val label: String, val sgdb: String?) {
    COVER("Portada", "grids"),
    HERO("Hero", "heroes"),
    LOGO("Logo", "logos"),
    ICON("Icono", "icons"),
    SCREENSHOTS("Capturas", null),
    INFORMATION("Información", null),
    VIDEO("Vídeo", null),
}

internal data class GameSourceMatch(
    val id: Long,
    val name: String,
    val platform: String = "",
    val aliases: List<String> = emptyList(),
)

internal data class GameSourceImage(
    val url: String,
    val preview: String,
    val width: Int = 0,
    val height: Int = 0,
)

internal data class GameTrailerResult(
    val videoId: String,
    val title: String,
    val gameTitle: String,
    val source: String = "Catálogo",
)

internal data class GameSavedContent(
    val description: String = "",
    val developer: String = "",
    val publisher: String = "",
    val release: String = "",
    val genre: String = "",
    val languages: String = "",
    val trailer: String = "",
    val cover: String = "",
    val hero: String = "",
    val logo: String = "",
    val icon: String = "",
    val screenshots: List<String> = emptyList(),
    val igdbId: Long = 0,
    val sgdbId: Long = 0,
    val rating: String = "",
    val players: Int = 0,
    val ageRating: String = "",
    val ageRatingImage: String = "",
    val ageRatingOrganization: String = "",
    val descriptionLanguage: String = "",
    val descriptionOriginal: String = "",
    val trailerLanguage: String = "",
    val focusSound: String = "",
) {
    fun json() =
        JSONObject().apply {
            put("description", description)
            put("developer", developer)
            put("publisher", publisher)
            put("release", release)
            put("genre", genre)
            put("languages", languages)
            put("trailer", trailer)
            put("cover", cover)
            put("hero", hero)
            put("logo", logo)
            put("icon", icon)
            put("screenshots", JSONArray(screenshots))
            put("igdbId", igdbId)
            put("sgdbId", sgdbId)
            put("focusSound", focusSound)
            put("rating", rating)
            put("players", players)
            put("ageRating", ageRating)
            put("ageRatingImage", ageRatingImage)
            put("ageRatingOrganization", ageRatingOrganization)
            put("descriptionLanguage", descriptionLanguage)
            put("descriptionOriginal", descriptionOriginal)
            put("trailerLanguage", trailerLanguage)
        }

    companion object {
        fun from(j: JSONObject) =
            GameSavedContent(
                j.optString("description"),
                j.optString("developer"),
                j.optString("publisher"),
                j.optString("release"),
                j.optString("genre"),
                j.optString("languages"),
                j.optString("trailer"),
                j.optString("cover"),
                j.optString("hero"),
                j.optString("logo"),
                j.optString("icon"),
                j.optJSONArray("screenshots").strings(),
                j.optLong("igdbId"),
                j.optLong("sgdbId"),
                j.optString("rating"),
                j.optInt("players"),
                j.optString("ageRating"),
                j.optString("ageRatingImage"),
                j.optString("ageRatingOrganization"),
                j.optString("descriptionLanguage"),
                j.optString("descriptionOriginal"),
                j.optString("trailerLanguage"),
                j.optString("focusSound"),
            )
    }
}

private fun JSONArray?.strings(): List<String> =
    if (this == null) emptyList() else (0 until length()).map { getString(it) }

private fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

// BLOQUE: BÚSQUEDA DE VÍDEOS EN YOUTUBE
internal suspend fun searchYouTubeTrailers(title: String): List<GameTrailerResult> =
    withContext(Dispatchers.IO) {
        kotlinx.coroutines.coroutineScope {
            listOf("$title español latino", "$title tráiler español")
                .map { terms ->
                    async {
                        val url =
                            "https://www.youtube.com/results"
                                .toUri()
                                .buildUpon()
                                .appendQueryParameter("search_query", terms)
                                .appendQueryParameter("hl", "es")
                                .appendQueryParameter("gl", "MX")
                                .build()
                                .toString()
                        val connection = URL(url).openConnection() as HttpURLConnection
                        try {
                            connection.connectTimeout = 10000
                            connection.readTimeout = 15000
                            connection.setRequestProperty(
                                "User-Agent",
                                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/131.0.0.0 Safari/537.36",
                            )
                            connection.setRequestProperty("Accept-Language", "es-419,es;q=0.9")
                            require(connection.responseCode in 200..299)
                            val html =
                                connection.inputStream.use {
                                    String(it.readBytesLimited(8 * 1024 * 1024), Charsets.UTF_8)
                                }
                            parseYouTubeTrailerResults(html, title)
                        } catch (e: Exception) {
                            if (e is kotlinx.coroutines.CancellationException) throw e
                            emptyList()
                        } finally {
                            connection.disconnect()
                        }
                    }
                }
                .flatMap { it.await() }
                .distinctBy { it.videoId }
        }
    }

internal fun parseYouTubeTrailerResults(html: String, gameTitle: String): List<GameTrailerResult> {
    val assignment =
        Regex("""(?:var\s+)?ytInitialData\s*=\s*(?=\{)""").find(html) ?: return emptyList()
    val root =
        runCatching { org.json.JSONTokener(html.substring(assignment.range.last + 1)).nextValue() }
            .getOrNull() ?: return emptyList()
    val results = mutableListOf<GameTrailerResult>()
    fun collect(node: Any?) {
        when (node) {
            is JSONObject -> {
                val video =
                    node.optJSONObject("videoRenderer")
                        ?: node.optJSONObject("videoWithContextRenderer")
                if (video != null) {
                    val id = youtubeVideoId(video.optString("videoId"))
                    val titleNode = video.optJSONObject("title")
                    val title =
                        titleNode?.optString("simpleText").orEmpty().ifBlank {
                            titleNode?.optJSONArray("runs").objects().joinToString("") {
                                it.optString("text")
                            }
                        }
                    if (id != null && title.isNotBlank())
                        results.add(GameTrailerResult(id, title, gameTitle, "YouTube"))
                } else {
                    node.keys().forEach { collect(node.opt(it)) }
                }
            }
            is JSONArray -> for (index in 0 until node.length()) collect(node.opt(index))
        }
    }
    collect(root)
    return results.distinctBy { it.videoId }
}

/** Local game records and original downloaded media, independent of provider credentials. */
// BLOQUE: GUARDADO DE CONTENIDO
internal object GameContentStore {
    var revision by mutableIntStateOf(0)
        private set

    private fun folder(context: Context) = File(context.filesDir, "game_content").apply { mkdirs() }

    private fun key(id: String) =
        MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).joinToString("") {
            "%02x".format(it)
        }

    private fun record(context: Context, id: String) = File(folder(context), key(id) + ".json")

    fun read(context: Context, id: String): GameSavedContent = runCatching {
        GameSavedContent.from(JSONObject(record(context, id).readText()))
    }
        .getOrDefault(GameSavedContent())

    suspend fun save(context: Context, id: String, value: GameSavedContent) =
        withContext(Dispatchers.IO) {
            val file = record(context, id)
            val atomic = android.util.AtomicFile(file)
            val stream = atomic.startWrite()
            try {
                stream.write(value.json().toString().toByteArray())
                atomic.finishWrite(stream)
            } catch (e: Exception) {
                atomic.failWrite(stream)
                throw e
            }
            withContext(Dispatchers.Main) { revision++ }
        }

    /** The shared home/library image is independent of the game page's portrait cover. */
    suspend fun saveForLauncher(
        context: Context,
        id: String,
        title: String,
        content: GameSavedContent,
    ) {
        val shared = content.icon.takeIf { it.isNotBlank() }
        val bitmap = shared?.let { image(context, it, 512) }
        require(shared == null || bitmap != null) { "No se pudo leer la imagen del icono / grid." }
        save(context, id, content)
        withContext(Dispatchers.Main) {
            LauncherItemMetadata.saveTitle(context, id, title.trim())
            if (
                shared != null && LauncherItemMetadata.artworkUri(context, id)?.toString() != shared
            ) {
                LauncherItemMetadata.saveArtwork(context, id, shared.toUri(), bitmap)
            }
        }
    }

    suspend fun importImage(context: Context, url: String): String =
        withContext(Dispatchers.IO) {
            if (url.startsWith("file:")) {
                val existing = File(url.toUri().path.orEmpty())
                if (
                    existing.canonicalFile.parentFile == folder(context).canonicalFile &&
                        existing.isFile
                )
                    return@withContext url
            }
            val target = File(folder(context), key(url) + ".image")
            if (target.exists()) return@withContext Uri.fromFile(target).toString()
            val bytes =
                if (url.startsWith("https://")) GameSourceClient.imageBytes(url)
                else {
                    val uri = url.toUri()
                    require(uri.scheme in listOf("content", "file")) {
                        "Origen de imagen no válido."
                    }
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val data = stream.readBytesLimited(30 * 1024 * 1024)
                        data
                    } ?: error("No se pudo leer la imagen.")
                }
            // Validate before persisting, retaining the original resolution and file format.
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(java.nio.ByteBuffer.wrap(bytes))) {
                    decoder,
                    info,
                    _ ->
                    val ratio = minOf(1f, 256f / maxOf(info.size.width, info.size.height))
                    decoder.setTargetSize(
                        (info.size.width * ratio).toInt().coerceAtLeast(1),
                        (info.size.height * ratio).toInt().coerceAtLeast(1),
                    )
                }
                .recycle()
            val atomic = android.util.AtomicFile(target)
            val stream = atomic.startWrite()
            try {
                stream.write(bytes)
                atomic.finishWrite(stream)
            } catch (e: Exception) {
                atomic.failWrite(stream)
                throw e
            }
            Uri.fromFile(target).toString()
        }

    /** Delete only launcher-owned records and unshared imported images, never source ROMs. */
    suspend fun removeItems(context: Context, ids: Set<String>) =
        withContext(Dispatchers.IO) {
            val directory = folder(context)
            val metadata =
                context.getSharedPreferences("launcher_item_metadata", Context.MODE_PRIVATE)
            ids.forEach { id ->
                val file = record(context, id)
                android.util.AtomicFile(file).delete()
            }
            metadata.edit {
                ids.forEach { id ->
                    listOf("title:", "art:", "hidden:", "game:").forEach { remove(it + id) }
                }
            }
            val retained =
                directory
                    .listFiles()
                    .orEmpty()
                    .filter { it.extension == "json" }
                    .joinToString("\n") { it.readText() } + metadata.all.values.joinToString("\n")
            directory
                .listFiles()
                .orEmpty()
                .filter { it.extension == "image" }
                .forEach { file ->
                    if (!retained.contains(file.name)) file.delete()
                }
            imageCache.evictAll()
            withContext(Dispatchers.Main) { revision++ }
        }

    private val imageCache =
        object : android.util.LruCache<String, ImageBitmap>(64 * 1024) {
            override fun sizeOf(key: String, value: ImageBitmap) =
                ((value.width.toLong() * value.height * 4) / 1024).coerceAtLeast(1).toInt()
        }

    private fun imageKey(context: Context, uri: String, limit: Int) =
        context.filesDir.absolutePath + "|" + uri + "|" + limit

    fun cachedImage(context: Context, uri: String, limit: Int = 2400): ImageBitmap? =
        imageCache.get(imageKey(context, uri, limit))

    suspend fun image(context: Context, uri: String, limit: Int = 2400): ImageBitmap? =
        withContext(Dispatchers.IO) {
            if (uri.isBlank()) return@withContext null
            cachedImage(context, uri, limit)?.let {
                return@withContext it
            }
            runCatching {
                val source =
                    if (uri.startsWith("https://"))
                        ImageDecoder.createSource(
                            java.nio.ByteBuffer.wrap(GameSourceClient.imageBytes(uri))
                        )
                    else ImageDecoder.createSource(context.contentResolver, uri.toUri())
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        val ratio =
                            minOf(1f, limit.toFloat() / maxOf(info.size.width, info.size.height))
                        decoder.setTargetSize(
                            (info.size.width * ratio).toInt().coerceAtLeast(1),
                            (info.size.height * ratio).toInt().coerceAtLeast(1),
                        )
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                    .asImageBitmap()
            }
                .getOrNull()
                ?.also { imageCache.put(imageKey(context, uri, limit), it) }
        }
}

private fun java.io.InputStream.readBytesLimited(limit: Int): ByteArray {
    val output = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        require(output.size() + count <= limit) { "El archivo supera el tamaño permitido." }
        output.write(buffer, 0, count)
    }
    return output.toByteArray()
}

/** Only the device's Keystore can decrypt account credentials; the file is excluded from backup. */
// BLOQUE: CREDENCIALES DE LAS FUENTES
internal object GameSourceCredentials {
    private const val ALIAS = "galaxy-game-sources"

    @Synchronized
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let {
            return it
        }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply {
                init(
                    KeyGenParameterSpec.Builder(
                            ALIAS,
                            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                        )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .build()
                )
            }
            .generateKey()
    }

    fun read(context: Context): Map<String, String> = runCatching {
        val bytes = File(context.noBackupFilesDir, "game_sources.enc").readBytes()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        val json = JSONObject(String(cipher.doFinal(bytes.copyOfRange(12, bytes.size))))
        json.keys().asSequence().associateWith { json.getString(it) }
    }
        .getOrDefault(emptyMap())

    fun save(context: Context, values: Map<String, String>) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val bytes = cipher.iv + cipher.doFinal(JSONObject(values).toString().toByteArray())
        val file = android.util.AtomicFile(File(context.noBackupFilesDir, "game_sources.enc"))
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
    }
}

// BLOQUE: CONSULTAS A LAS FUENTES
internal object GameSourceClient {
    /**
     * Public Worker URL after deployment. Keep empty while the Worker is being
     * created. Once set, IGDB requests use the Worker and no user credentials
     * are required in the launcher.
     */
    private const val IGDB_PROXY_URL =
        "https://galaxy-switch-igdb.ethanlinktreboles.workers.dev"

    private fun connection(
        url: String,
        headers: Map<String, String> = emptyMap(),
    ): HttpURLConnection {
        val uri = url.toUri()
        require(
            uri.scheme == "https" ||
                (uri.scheme == "http" && uri.host in listOf("localhost", "127.0.0.1"))
        ) {
            "Usa una dirección HTTPS."
        }
        return (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 20000
            instanceFollowRedirects = false
            setRequestProperty("User-Agent", "GalaxySwitchOS/1.0")
            headers.forEach { (key, value) -> setRequestProperty(key, value) }
        }
    }

    private fun request(
        url: String,
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
        contentType: String = "text/plain",
    ): String {
        repeat(3) { attempt ->
            try {
                return requestOnce(url, headers, body, contentType)
            } catch (e: GameSourceTemporaryException) {
                if (attempt == 2) throw e
                Thread.sleep(e.waitMillis)
            }
        }
        error("No se pudo conectar con la fuente.")
    }

    private fun requestOnce(
        url: String,
        headers: Map<String, String>,
        body: String?,
        contentType: String,
    ): String {
        val c = connection(url, headers)
        try {
            if (body != null) {
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", contentType)
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            when (c.responseCode) {
                401,
                403 -> throw GameSourceAccessException(c.responseCode)
                429,
                500,
                502,
                503,
                504 ->
                    throw GameSourceTemporaryException(
                        c.getHeaderField("Retry-After")
                            ?.toLongOrNull()
                            ?.coerceIn(1L, 10L)
                            ?.times(1000L) ?: 1000L
                    )
            }
            require(c.responseCode in 200..299) {
                "La fuente no respondió correctamente (" + c.responseCode + ")."
            }
            return c.inputStream.use { String(it.readBytesLimited(4 * 1024 * 1024)) }
        } finally {
            c.disconnect()
        }
    }

    fun imageBytes(url: String): ByteArray {
        val c = connection(url)
        try {
            require(c.responseCode in 200..299) { "No se pudo descargar la imagen." }
            return c.inputStream.use { it.readBytesLimited(30 * 1024 * 1024) }
        } finally {
            c.disconnect()
        }
    }

    internal fun igdbAvailable(): Boolean = IGDB_PROXY_URL.isNotBlank()

    private fun igdb(context: Context, query: String, endpoint: String = "games"): JSONArray {
        if (IGDB_PROXY_URL.isNotBlank()) {
            val base = IGDB_PROXY_URL.trimEnd('/')
            return JSONArray(
                request(
                    "$base/$endpoint",
                    body = query,
                    contentType = "text/plain",
                )
            )
        }
        error("El servicio IGDB no está configurado.")
    }

    private fun sgdb(context: Context, path: String): JSONArray {
        val key = GameSourceCredentials.read(context)["sgdb_key"].orEmpty()
        require(key.isNotBlank()) { "Añade tu clave de SteamGridDB en Cuentas." }
        val response =
            JSONObject(
                request(
                    "https://www.steamgriddb.com/api/v2/" + path,
                    mapOf("Authorization" to "Bearer " + key),
                )
            )
        require(response.optBoolean("success")) { "SteamGridDB no pudo completar la búsqueda." }
        return response.optJSONArray("data") ?: JSONArray()
    }

    suspend fun validate(context: Context, provider: String) =
        withContext(Dispatchers.IO) {
            if (provider == "IGDB") igdb(context, "fields name; limit 1;")
            else sgdb(context, "search/autocomplete/Zelda")
            Unit
        }

    suspend fun search(context: Context, provider: String, title: String): List<GameSourceMatch> =
        withContext(Dispatchers.IO) {
            require(title.isNotBlank()) { "Escribe el nombre del juego." }
            val data =
                if (provider == "IGDB")
                    igdb(
                        context,
                        "search " +
                            JSONObject.quote(title.take(180)) +
                            "; fields name,platforms.name,alternative_names.name; limit 50;",
                    )
                else sgdb(context, "search/autocomplete/" + Uri.encode(title.take(180)))
            data.objects().map {
                GameSourceMatch(
                    it.getLong("id"),
                    it.getString("name"),
                    it.optJSONArray("platforms").objects().joinToString { p ->
                        p.optString("name")
                    },
                    it.optJSONArray("alternative_names").objects().map { n -> n.optString("name") },
                )
            }
        }

    suspend fun searchTrailers(context: Context, title: String): List<GameTrailerResult> =
        withContext(Dispatchers.IO) {
            require(title.isNotBlank()) { "Escribe el nombre del juego." }
            val videos =
                if (igdbAvailable()) {
                    igdb(
                            context,
                            "search ${JSONObject.quote(title.take(180))}; fields name,videos.name,videos.video_id; limit 12;",
                        )
                        .objects()
                        .flatMap { game ->
                            game.optJSONArray("videos").objects().mapNotNull { video ->
                                youtubeVideoId(video.optString("video_id"))?.let { id ->
                                    GameTrailerResult(
                                        id,
                                        video.optString("name").ifBlank { "Vídeo del juego" },
                                        game.optString("name"),
                                    )
                                }
                            }
                        }
                } else emptyList()
            videos
                .distinctBy { it.videoId }
                .sortedWith(
                    compareByDescending<GameTrailerResult> { spanishTrailerScore(it.title) > 0 }
                        .thenByDescending { normalizedGameName(it.title).contains("trailer") }
                        .thenByDescending { spanishTrailerScore(it.title) }
                )
        }

    suspend fun images(
        context: Context,
        provider: String,
        id: Long,
        kind: GameMediaKind,
        squareOnly: Boolean = false,
    ): List<GameSourceImage> =
        withContext(Dispatchers.IO) {
            if (provider == "SteamGridDB") {
                val endpoint = kind.sgdb ?: return@withContext emptyList()
                sgdb(
                        context,
                        endpoint +
                            "/game/" +
                            id +
                            "?limit=50" +
                            if (squareOnly && kind == GameMediaKind.COVER)
                                "&dimensions=512x512,1024x1024"
                            else "",
                    )
                    .objects()
                    .map {
                        GameSourceImage(
                            it.getString("url"),
                            it.optString("thumb", it.getString("url")),
                            it.optInt("width"),
                            it.optInt("height"),
                        )
                    }
            } else {
                if (kind == GameMediaKind.LOGO) {
                    val logos =
                        igdb(
                            context,
                            "fields image_id,width,height; where game = " + id + "; limit 50;",
                            "logos",
                        )
                    return@withContext igdbMediaImages(logos.objects(), true)
                }
                val fields =
                    when (kind) {
                        GameMediaKind.COVER,
                        GameMediaKind.ICON -> listOf("cover")
                        GameMediaKind.HERO -> listOf("artworks", "screenshots")
                        GameMediaKind.SCREENSHOTS -> listOf("screenshots", "artworks")
                        else -> emptyList()
                    }
                val query =
                    fields.joinToString(",") { it + ".image_id," + it + ".width," + it + ".height" }
                val result =
                    igdb(context, "fields " + query + "; where id = " + id + "; limit 1;")
                        .optJSONObject(0) ?: return@withContext emptyList()
                igdbMediaImages(
                    fields.flatMap { field ->
                        if (field == "cover") listOfNotNull(result.optJSONObject(field))
                        else result.optJSONArray(field).objects()
                    }
                )
            }
        }

    suspend fun complete(
        context: Context,
        provider: String,
        game: GameSourceMatch,
        draft: GameSavedContent,
        onWarning: (String) -> Unit = {},
        allowedSources: Set<String>? = null,
        onProgress: (String) -> Unit,
    ): GameSavedContent {
        var result = draft.withSourceId(provider, game.id)
        suspend fun <T> attempt(source: String, block: suspend () -> T): T? =
            try {
                block()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                onWarning(source + ": " + e.message.orEmpty())
                null
            }
        val keys = GameSourceCredentials.read(context)
        val available = buildSet {
            add(provider)
            if (igdbAvailable()) add("IGDB")
            if (!keys["sgdb_key"].isNullOrBlank()) add("SteamGridDB")
        }
            .filter { allowedSources == null || it in allowedSources }
            .toSet()
        for (source in orderedScrapeSources(available)) {
            // SteamGridDB supplies only the square image shared by Home and Library.
            if (source == "SteamGridDB" && !result.needsSquareSharedIcon()) continue
            val id =
                if (source == provider) game.id
                else
                    result.sourceId(source).takeIf { it > 0 }
                        ?: attempt(source) {
                            val found = search(context, source, game.name)
                            val match = chooseScrapeMatch(game.name, game.platform, found)
                            if (match == null && found.any { gameNamesMatch(game.name, it) })
                                onWarning(
                                    source + ": no hay una coincidencia única para esta consola."
                                )
                            match?.id
                        }
                        ?: continue
            result = result.withSourceId(source, id)
            if (source != "SteamGridDB") {
                onProgress("Buscando información en " + source + "…")
                attempt(source) { information(context, id, source, onWarning) }
                    ?.let { incoming ->
                        val original = result.description
                        result = result.fillMissing(incoming)
                        if (
                            incoming.descriptionLanguage == "es" &&
                                original == incoming.descriptionOriginal
                        )
                            result =
                                result.copy(
                                    description = incoming.description,
                                    descriptionLanguage = "es",
                                    descriptionOriginal = incoming.descriptionOriginal,
                                )
                    }
            }
            for (kind in automaticMediaKinds(source)) {
                if (kind == GameMediaKind.ICON) {
                    if (!result.needsSquareSharedIcon()) continue
                } else if (!result.needsArtwork(kind)) continue
                onProgress("Buscando " + kind.label.lowercase() + " en " + source + "…")
                val candidates =
                    if (source == "SteamGridDB" && kind == GameMediaKind.ICON) {
                        val icons =
                            attempt(source) { images(context, source, id, GameMediaKind.ICON) }
                                .orEmpty()
                        val grids =
                            attempt(source) {
                                    images(
                                        context,
                                        source,
                                        id,
                                        GameMediaKind.COVER,
                                        squareOnly = true,
                                    )
                                }
                                .orEmpty()
                        squareGameIcons(icons + grids)
                    } else attempt(source) { images(context, source, id, kind) } ?: continue
                if (candidates.isEmpty()) continue
                val image =
                    when (kind) {
                        GameMediaKind.COVER ->
                            candidates.firstOrNull { it.height > it.width } ?: candidates.first()
                        GameMediaKind.HERO ->
                            candidates.firstOrNull { it.width > it.height } ?: candidates.first()
                        else -> candidates.first()
                    }
                result =
                    when (kind) {
                        GameMediaKind.COVER -> result.copy(cover = image.url)
                        GameMediaKind.HERO -> result.copy(hero = image.url)
                        GameMediaKind.LOGO -> result.copy(logo = image.url)
                        GameMediaKind.ICON -> result.copy(icon = image.url)
                        else ->
                            result.copy(
                                screenshots =
                                    mergeGameCaptures(result.screenshots, candidates.map { it.url })
                            )
                    }
            }
        }
        return result
    }

    suspend fun information(
        context: Context,
        id: Long,
        provider: String = "IGDB",
        onWarning: (String) -> Unit = {},
    ): GameSavedContent =
        withContext(Dispatchers.IO) {
            val content =
                readIgdbInformation(id, onWarning) { fields ->
                    igdb(context, "fields " + fields + "; where id = " + id + "; limit 1;")
                        .optJSONObject(0) ?: error("No se encontró la información del juego.")
                }
            try {
                spanishGameDescription(context, content)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                onWarning("No se pudo traducir la descripción al español: " + e.message.orEmpty())
                content
            }
        }
}

/** Accept known YouTube URL forms, never execute or embed arbitrary user HTML. */
internal fun youtubeVideoId(value: String): String? {
    val text = value.trim()
    if (Regex("[A-Za-z0-9_-]{11}").matches(text)) return text
    val uri = text.toUri()
    if (uri.scheme !in listOf("https", "http")) return null
    val host = uri.host?.lowercase()?.removePrefix("www.") ?: return null
    val id =
        when (host) {
            "youtu.be" -> uri.pathSegments.firstOrNull()
            "youtube.com",
            "m.youtube.com",
            "youtube-nocookie.com" ->
                if (uri.pathSegments.firstOrNull() in listOf("embed", "shorts", "live"))
                    uri.pathSegments.getOrNull(1)
                else uri.getQueryParameter("v")
            else -> null
        }
    return id?.takeIf { Regex("[A-Za-z0-9_-]{11}").matches(it) }
}

// BLOQUE: NORMALIZACIÓN Y COMBINACIÓN DE DATOS
internal fun normalizedGameName(title: String) =
    java.text.Normalizer.normalize(title, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .lowercase(java.util.Locale.ROOT)
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()

internal fun GameSavedContent.sourceId(provider: String) =
    when (provider) {
        "IGDB" -> igdbId
        else -> sgdbId
    }

internal fun GameSavedContent.withSourceId(provider: String, id: Long) =
    when (provider) {
        "IGDB" -> copy(igdbId = id)
        else -> copy(sgdbId = id)
    }

internal fun GameSavedContent.fillMissing(other: GameSavedContent) =
    copy(
        description = description.ifBlank { other.description },
        developer = developer.ifBlank { other.developer },
        publisher = publisher.ifBlank { other.publisher },
        release = release.ifBlank { other.release },
        genre = genre.ifBlank { other.genre },
        languages = languages.ifBlank { other.languages },
        trailer =
            if (other.trailerLanguage == "es" && trailerLanguage != "es") other.trailer
            else trailer.ifBlank { other.trailer },
        cover = cover.ifBlank { other.cover },
        hero = hero.ifBlank { other.hero },
        logo = logo.ifBlank { other.logo },
        icon = icon.ifBlank { other.icon },
        screenshots = mergeGameCaptures(screenshots, other.screenshots),
        rating = rating.ifBlank { other.rating },
        players = if (players > 0) players else other.players,
        ageRating = ageRating.ifBlank { other.ageRating },
        igdbId = if (igdbId > 0) igdbId else other.igdbId,
        sgdbId = if (sgdbId > 0) sgdbId else other.sgdbId,
        ageRatingImage = ageRatingImage.ifBlank { other.ageRatingImage },
        ageRatingOrganization = ageRatingOrganization.ifBlank { other.ageRatingOrganization },
        descriptionLanguage =
            if (description.isBlank()) other.descriptionLanguage else descriptionLanguage,
        descriptionOriginal =
            if (description.isBlank()) other.descriptionOriginal else descriptionOriginal,
        trailerLanguage =
            if (trailer.isBlank() || (other.trailerLanguage == "es" && trailerLanguage != "es"))
                other.trailerLanguage
            else trailerLanguage,
    )

internal fun GameSavedContent.withCapture(slot: Int, uri: String): GameSavedContent {
    require(slot in 0..5)
    val slots = MutableList(6) { index -> screenshots.getOrElse(index) { "" } }
    slots[slot] = uri
    return copy(screenshots = slots)
}

// BLOQUE: EXTRACCIÓN AUTOMÁTICA
internal data class AutomaticScrapeTarget(val id: String, val title: String, val console: String)

/** Persistent per-ROM and per-provider completion; deferred work survives app restarts. */
internal object AutomaticConsoleScraper {
    fun providers(context: Context): Set<String> {
        val keys = GameSourceCredentials.read(context)
        return buildSet {
            if (!keys["sgdb_key"].isNullOrBlank()) add("SteamGridDB")
            if (GameSourceClient.igdbAvailable())
                add("IGDB")
        }
    }

    private fun preferences(context: Context) =
        context.getSharedPreferences("automatic_scrape_v2", Context.MODE_PRIVATE)

    fun pending(
        context: Context,
        targets: List<AutomaticScrapeTarget>,
        sources: Set<String>,
    ): List<AutomaticScrapeTarget> = targets.filter { target ->
        sources.isEmpty() ||
            sources.any {
                scrapeCompletionKey(it) !in
                    preferences(context).getStringSet(target.id, emptySet()).orEmpty()
            }
    }

    @android.annotation.SuppressLint(
        "UseKtx"
    ) // Check durable completion before omitting a ROM from future batches.
    suspend fun run(
        context: Context,
        targets: List<AutomaticScrapeTarget>,
        sources: Set<String>,
        force: Boolean = false,
        search: suspend (String, String) -> List<GameSourceMatch> = { source, title ->
            GameSourceClient.search(context, source, title)
        },
        complete:
            suspend (
                String,
                GameSourceMatch,
                GameSavedContent,
                (String) -> Unit,
                (String) -> Unit,
            ) -> GameSavedContent =
            { source, match, draft, warning, progress ->
                GameSourceClient.complete(
                    context,
                    source,
                    match,
                    draft,
                    onWarning = warning,
                    allowedSources = setOf(source),
                    onProgress = progress,
                )
            },
        onProgress: (LoadingNotice) -> Unit,
    ): String {
        require(sources.isNotEmpty()) {
            "Configura SteamGridDB o IGDB en Cuentas para usar el scrapeo automático."
        }
        var saved = 0
        var review = 0
        var failed = 0
        for ((index, target) in targets.withIndex()) {
            val storedDone =
                preferences(context).getStringSet(target.id, emptySet()).orEmpty().toSet()
            val done = sources.filter { scrapeCompletionKey(it) in storedDone }.toSet()
            val remaining = if (force) sources else sources - done
            var content =
                withContext(Dispatchers.IO) {
                    val existing = GameContentStore.read(context, target.id)
                    existing.copy(
                        icon =
                            existing.icon.ifBlank {
                                LauncherItemMetadata.artworkUri(context, target.id)
                                    ?.toString()
                                    .orEmpty()
                            }
                    )
                }
            var canonicalTitle =
                target.title
                    .replace(Regex("\\([^)]*\\)|\\[[^]]*]"), " ")
                    .replace('_', ' ')
                    .replace(Regex("\\s+"), " ")
                    .trim()
            var changed = false
            val completed = mutableSetOf<String>()
            for (source in orderedScrapeSources(remaining)) {
                if (source == "SteamGridDB" && !content.needsSquareSharedIcon()) {
                    completed.add(source)
                    continue
                }
                fun report(message: String) {
                    onProgress(
                        LoadingNotice(
                            "Agregando " + target.console,
                            target.title +
                                " · " +
                                (index + 1) +
                                " de " +
                                targets.size +
                                "\n" +
                                message,
                            index.toFloat() / targets.size,
                        )
                    )
                }
                try {
                    report("Buscando en " + source + "…")
                    val stored = content.sourceId(source)
                    val match =
                        if (stored > 0) GameSourceMatch(stored, canonicalTitle, target.console)
                        else {
                            val query = canonicalTitle
                            chooseScrapeMatch(query, target.console, search(source, query))
                        }
                    if (match == null) {
                        review++
                        completed.add(source)
                        continue
                    }
                    canonicalTitle = match.name
                    val warnings = mutableListOf<String>()
                    val candidate =
                        complete(source, match, content, { warnings.add(it) }, { report(it) })
                    suspend fun local(uri: String): String {
                        if (uri.isBlank()) return uri
                        return try {
                            GameContentStore.importImage(context, uri)
                        } catch (e: Exception) {
                            if (e is kotlinx.coroutines.CancellationException) throw e
                            warnings.add(e.message.orEmpty())
                            ""
                        }
                    }
                    report("Guardando los elementos encontrados…")
                    content =
                        candidate.copy(
                            cover = local(candidate.cover),
                            hero = local(candidate.hero),
                            logo = local(candidate.logo),
                            icon = local(candidate.icon),
                            screenshots = candidate.screenshots.map { local(it) },
                            ageRatingImage = local(candidate.ageRatingImage),
                        )
                    changed = true
                    if (warnings.isEmpty()) completed.add(source) else failed++
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    failed++
                }
            }
            try {
                if (changed) {
                    GameContentStore.saveForLauncher(context, target.id, target.title, content)
                    saved++
                }
                withContext(Dispatchers.IO) {
                    check(
                        preferences(context)
                            .edit()
                            .putStringSet(
                                target.id,
                                storedDone + completed.map(::scrapeCompletionKey),
                            )
                            .commit()
                    )
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                failed++
            }
            onProgress(
                LoadingNotice(
                    "Agregando " + target.console,
                    "Procesados " + (index + 1) + " de " + targets.size + " juegos…",
                    (index + 1).toFloat() / targets.size,
                )
            )
        }
        return "Juegos actualizados: " +
            saved +
            ". Para selección manual: " +
            review +
            ". Incidencias pendientes: " +
            failed +
            "."
    }
}

// BLOQUE: ACCESO Y SESIONES DE IGDB
internal class GameSourceAccessException(val status: Int) :
    IllegalStateException("Acceso rechazado. Revisa las credenciales en Cuentas.")

/** One device-side session: credentials remain in encrypted storage, tokens only in memory. */
internal class IgdbDirectSession(
    private val now: () -> Long = { android.os.SystemClock.elapsedRealtime() }
) {
    private var identity = ""
    private var token = ""
    private var expiresAt = 0L
    private var lastRequest: Long? = null

    @Synchronized
    fun query(
        clientId: String,
        secret: String,
        body: String,
        endpoint: String = "games",
        send: (String, Map<String, String>, String, String) -> String,
    ): String {
        require(endpoint in setOf("games", "logos")) { "Recurso IGDB no válido." }
        require(clientId.isNotBlank() && secret.isNotBlank()) {
            "Añade tu Client ID y Client Secret de Twitch en Cuentas → IGDB."
        }
        val fingerprint =
            MessageDigest.getInstance("SHA-256")
                .digest((clientId + "\u0000" + secret).toByteArray())
                .joinToString("") { "%02x".format(it) }
        if (identity != fingerprint) {
            identity = fingerprint
            token = ""
            expiresAt = 0L
        }
        fun accessToken(): String {
            if (token.isNotBlank() && now() < expiresAt) return token
            val form =
                "client_id=" +
                    Uri.encode(clientId) +
                    "&client_secret=" +
                    Uri.encode(secret) +
                    "&grant_type=client_credentials"
            val response =
                JSONObject(
                    send(
                        "https://id.twitch.tv/oauth2/token",
                        emptyMap(),
                        form,
                        "application/x-www-form-urlencoded",
                    )
                )
            val value = response.optString("access_token")
            val seconds = response.optLong("expires_in")
            require(value.isNotBlank() && seconds > 0) { "Twitch no devolvió un token válido." }
            token = value
            expiresAt = now() + (seconds * 1000L - 60000L).coerceAtLeast(0L)
            return value
        }
        repeat(2) { attempt ->
            val access = accessToken()
            lastRequest?.let { previous ->
                val wait = 275L - (now() - previous)
                if (wait > 0) Thread.sleep(wait)
            }
            lastRequest = now()
            try {
                return send(
                    "https://api.igdb.com/v4/" + endpoint,
                    mapOf("Client-ID" to clientId, "Authorization" to "Bearer " + access),
                    body,
                    "text/plain",
                )
            } catch (e: GameSourceAccessException) {
                if (e.status != 401 || attempt != 0) throw e
                token = ""
                expiresAt = 0L
            }
        }
        error("No se pudo conectar con IGDB.")
    }
}

// BLOQUE: SELECCIÓN Y TRANSFORMACIÓN DEL CONTENIDO
internal fun orderedScrapeSources(sources: Set<String>) =
    listOf("IGDB", "SteamGridDB").filter { it in sources }

internal fun GameSavedContent.needsArtwork(kind: GameMediaKind) =
    when (kind) {
        GameMediaKind.COVER -> cover.isBlank()
        GameMediaKind.HERO -> hero.isBlank()
        GameMediaKind.LOGO -> logo.isBlank()
        GameMediaKind.ICON -> icon.isBlank()
        GameMediaKind.SCREENSHOTS -> screenshots.count { it.isNotBlank() } < 6
        else -> false
    }

internal fun GameSavedContent.hasMissingArtwork() =
    listOf(
            GameMediaKind.COVER,
            GameMediaKind.HERO,
            GameMediaKind.LOGO,
            GameMediaKind.ICON,
            GameMediaKind.SCREENSHOTS,
        )
        .any { needsArtwork(it) }

/** Fill empty slots, retaining manual placement and avoiding repeated remote images. */
internal fun mergeGameCaptures(existing: List<String>, incoming: List<String>): List<String> {
    val slots = MutableList(6) { existing.getOrElse(it) { "" } }
    for (uri in incoming.filter { it.isNotBlank() }.distinct()) {
        if (slots.any { it.isNotBlank() && captureIdentity(it) == captureIdentity(uri) }) continue
        val index = slots.indexOfFirst { it.isBlank() }
        if (index < 0) break
        slots[index] = uri
    }
    return slots.dropLastWhile { it.isBlank() }
}

internal fun gameNamesMatch(query: String, match: GameSourceMatch): Boolean {
    val key = normalizedGameName(query)
    return (listOf(match.name) + match.aliases).any { normalizedGameName(it) == key }
}

internal fun chooseScrapeMatch(
    query: String,
    console: String,
    matches: List<GameSourceMatch>,
): GameSourceMatch? {
    val exact = matches.filter { gameNamesMatch(query, it) }.distinctBy { it.id }
    if (console.isBlank()) return exact.singleOrNull()
    val expected = console.split(',').map(::normalizedGameName)
    val platform = exact.filter { match ->
        match.platform.split(',').any { normalizedGameName(it) in expected }
    }
    return platform.singleOrNull() ?: exact.filter { it.platform.isBlank() }.singleOrNull()
}

internal fun igdbMediaImages(
    records: List<JSONObject>,
    transparent: Boolean = false,
): List<GameSourceImage> =
    records
        .mapNotNull {
            val imageId =
                it.optString("image_id").takeIf { value -> value.isNotBlank() && value != "null" }
                    ?: return@mapNotNull null
            val extension = if (transparent) "png" else "jpg"
            GameSourceImage(
                "https://images.igdb.com/igdb/image/upload/t_1080p/" + imageId + "." + extension,
                "https://images.igdb.com/igdb/image/upload/t_cover_big/" +
                    imageId +
                    "." +
                    extension,
                it.optInt("width"),
                it.optInt("height"),
            )
        }
        .distinctBy { it.url }

/** Optional groups cannot discard otherwise valid core metadata. */
internal fun readIgdbInformation(
    id: Long,
    onWarning: (String) -> Unit,
    fetch: (String) -> JSONObject,
): GameSavedContent {
    val data =
        fetch(
            "summary,storyline,genres.name,first_release_date,involved_companies.developer,involved_companies.publisher,involved_companies.company.name"
        )
    val groups =
        listOf(
            "videos.name,videos.video_id",
            "language_supports.language.name",
            "multiplayer_modes.offlinemax,multiplayer_modes.offlinecoopmax,multiplayer_modes.onlinemax,multiplayer_modes.onlinecoopmax,game_modes.name",
            "rating,total_rating",
            "age_ratings.organization.name,age_ratings.rating_category.rating,age_ratings.rating_cover_url",
        )
    for (fields in groups) {
        try {
            val extra = fetch(fields)
            extra.keys().forEach { key -> if (key != "id") data.put(key, extra.get(key)) }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            onWarning("IGDB (" + fields.substringBefore('.') + "): " + e.message.orEmpty())
        }
    }
    return parseIgdbInformation(data, id)
}

internal fun parseIgdbInformation(j: JSONObject, id: Long): GameSavedContent {
    fun JSONObject.text(key: String) = if (isNull(key)) "" else optString(key).trim()
    val companies = j.optJSONArray("involved_companies").objects()
    val videos =
        j.optJSONArray("videos").objects().filter { youtubeVideoId(it.text("video_id")) != null }
    val trailer = preferredGameTrailer(videos)
    val ratings = j.optJSONArray("age_ratings").objects()
    val age =
        ratings.firstOrNull { it.optJSONObject("organization")?.text("name") == "ESRB" }
            ?: ratings.firstOrNull()
    val rating =
        j.optDouble("rating").takeIf { it.isFinite() }
            ?: j.optDouble("total_rating").takeIf { it.isFinite() }
    val modes = j.optJSONArray("multiplayer_modes").objects()
    val players =
        modes.maxOfOrNull { mode ->
            listOf("offlinemax", "offlinecoopmax", "onlinemax", "onlinecoopmax").maxOf {
                mode.optInt(it)
            }
        } ?: 0
    return GameSavedContent(
        description =
            listOf(j.text("summary"), j.text("storyline"))
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString("\n\n"),
        developer =
            companies
                .filter { it.optBoolean("developer") }
                .mapNotNull { it.optJSONObject("company")?.text("name") }
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString(),
        publisher =
            companies
                .filter { it.optBoolean("publisher") }
                .mapNotNull { it.optJSONObject("company")?.text("name") }
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString(),
        release =
            j.optLong("first_release_date")
                .takeIf { it > 0 }
                ?.let {
                    java.text
                        .SimpleDateFormat("d MMM yyyy", java.util.Locale.forLanguageTag("es"))
                        .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
                        .format(java.util.Date(it * 1000))
                }
                .orEmpty(),
        genre =
            j.optJSONArray("genres")
                .objects()
                .map { it.text("name") }
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString(),
        languages =
            j.optJSONArray("language_supports")
                .objects()
                .mapNotNull { it.optJSONObject("language")?.text("name") }
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString(),
        trailer = trailer?.text("video_id").orEmpty(),
        igdbId = id,
        rating =
            rating
                ?.let { String.format(java.util.Locale.US, "%.1f", it.coerceIn(0.0, 100.0) / 20) }
                .orEmpty(),
        players =
            if (players > 0) players
            else if (
                j.optJSONArray("game_modes").objects().any {
                    it.text("name").equals("Single player", true)
                }
            )
                1
            else 0,
        ageRating = age?.optJSONObject("rating_category")?.text("rating").orEmpty(),
        ageRatingImage =
            age?.text("rating_cover_url").orEmpty().let {
                if (it.endsWith(".svg", true)) ""
                else if (it.startsWith("//")) "https:" + it
                else if (it.startsWith("https://")) it else ""
            },
        ageRatingOrganization = age?.optJSONObject("organization")?.text("name").orEmpty(),
        trailerLanguage =
            if (trailer != null && spanishTrailerScore(trailer.optString("name")) > 0) "es"
            else "en",
    )
}

private fun captureIdentity(uri: String): String {
    if (uri.startsWith("file:") && uri.endsWith(".image"))
        return uri.substringAfterLast('/').removeSuffix(".image")
    return MessageDigest.getInstance("SHA-256").digest(uri.toByteArray()).joinToString("") {
        "%02x".format(it)
    }
}

private class GameSourceTemporaryException(val waitMillis: Long) :
    IllegalStateException("La fuente está ocupada. Vuelve a intentarlo en unos segundos.")

internal fun scrapeCompletionKey(source: String) =
    if (source == "SteamGridDB") "SteamGridDB:square-icon-v1" else source

internal fun GameSavedContent.needsSquareSharedIcon() = icon.isBlank() || icon == cover

internal fun automaticMediaKinds(source: String) =
    if (source == "SteamGridDB") listOf(GameMediaKind.ICON)
    else
        listOf(
            GameMediaKind.COVER,
            GameMediaKind.HERO,
            GameMediaKind.LOGO,
            GameMediaKind.SCREENSHOTS,
        )

internal fun squareGameIcons(images: List<GameSourceImage>) =
    images
        .filter { it.width > 0 && it.width == it.height }
        .distinctBy { it.url }
        .sortedByDescending { it.width }

// BLOQUE: IDIOMA DE VÍDEOS Y DESCRIPCIONES
internal fun spanishTrailerScore(title: String): Int {
    val name = normalizedGameName(title)
    if (listOf("latino", "latam", "latinoamerica", "es mx", "es 419").any { name.contains(it) })
        return 2
    return if (
        listOf("espanol", "spanish", "castellano").any { name.contains(it) } ||
            name.split(' ').any { it == "esp" }
    )
        1
    else 0
}

internal fun preferredGameTrailer(videos: List<JSONObject>): JSONObject? {
    val trailers = videos.filter { normalizedGameName(it.optString("name")).contains("trailer") }
    return (trailers.ifEmpty { videos }).maxByOrNull { spanishTrailerScore(it.optString("name")) }
}

internal suspend fun spanishGameDescription(
    context: Context,
    content: GameSavedContent,
): GameSavedContent =
    withContext(Dispatchers.IO) {
        if (content.description.isBlank() || content.descriptionLanguage == "es")
            return@withContext content
        val detector = com.google.mlkit.nl.languageid.LanguageIdentification.getClient()
        val language =
            try {
                com.google.android.gms.tasks.Tasks.await(
                    detector.identifyLanguage(content.description),
                    15,
                    java.util.concurrent.TimeUnit.SECONDS,
                )
            } finally {
                detector.close()
            }
        if (language == "es") return@withContext content.copy(descriptionLanguage = "es")
        val source =
            com.google.mlkit.nl.translate.TranslateLanguage.fromLanguageTag(language)
                ?: com.google.mlkit.nl.translate.TranslateLanguage.ENGLISH
        val key =
            MessageDigest.getInstance("SHA-256")
                .digest(content.description.toByteArray())
                .joinToString("") { "%02x".format(it) }
        val file = File(context.filesDir, "game_description_es/" + key + ".txt")
        val translated =
            if (file.isFile) file.readText()
            else {
                val translator =
                    com.google.mlkit.nl.translate.Translation.getClient(
                        com.google.mlkit.nl.translate.TranslatorOptions.Builder()
                            .setSourceLanguage(source)
                            .setTargetLanguage(
                                com.google.mlkit.nl.translate.TranslateLanguage.SPANISH
                            )
                            .build()
                    )
                try {
                    com.google.android.gms.tasks.Tasks.await(
                        translator.downloadModelIfNeeded(
                            com.google.mlkit.common.model.DownloadConditions.Builder().build()
                        ),
                        120,
                        java.util.concurrent.TimeUnit.SECONDS,
                    )
                    com.google.android.gms.tasks.Tasks.await(
                            translator.translate(content.description),
                            30,
                            java.util.concurrent.TimeUnit.SECONDS,
                        )
                        .also { value ->
                            file.parentFile?.mkdirs()
                            file.writeText(value)
                        }
                } finally {
                    translator.close()
                }
            }
        content.copy(
            description = translated,
            descriptionOriginal = content.descriptionOriginal.ifBlank { content.description },
            descriptionLanguage = "es",
        )
    }

/**
 * Remove console configuration, ROM metadata, artwork, favorites, recent entries and scrape state.
 */
// BLOQUE: RETIRADA DE CONSOLAS
internal suspend fun removeConsoleFromLauncher(context: Context, console: String) {
    val preferences = context.getSharedPreferences("library_preferences", Context.MODE_PRIVATE)
    val directories = preferences.getStringSet("rom_dirs_$console", emptySet()).orEmpty().toSet()
    val targets = configuredScrapeTargets(context)
    val protectedIds = targets.filter { it.console != console }.mapTo(mutableSetOf()) { it.id }
    val ids = targets.filter { it.console == console }.mapTo(mutableSetOf()) { it.id }
    val metadata = context.getSharedPreferences("launcher_item_metadata", Context.MODE_PRIVATE)
    val scrape = context.getSharedPreferences("automatic_scrape_v2", Context.MODE_PRIVATE)
    val favorites = context.getSharedPreferences("game_page_favorites", Context.MODE_PRIVATE)
    val knownIds =
        metadata.all.keys.mapNotNull { key ->
            listOf("title:", "art:", "hidden:", "game:")
                .firstOrNull { key.startsWith(it) }
                ?.let { key.removePrefix(it) }
        } +
            scrape.all.keys +
            favorites.getStringSet("items", emptySet()).orEmpty() +
            RecentLibraryItems.read(context).map { it.id } +
            RecentLibraryItems.pendingRomIds(context) +
            RecentLibraryItems.importedRomIds(context)
    val roots =
        directories
            .mapNotNull {
                runCatching { android.provider.DocumentsContract.getTreeDocumentId(it.toUri()) }
                    .getOrNull()
            }
            .toSet()
    knownIds
        .filter { it.startsWith("rom:") && it !in protectedIds }
        .forEach { id ->
            val tree = runCatching {
                android.provider.DocumentsContract.getTreeDocumentId(
                    id.removePrefix("rom:").toUri()
                )
            }
                .getOrNull()
            if (tree in roots) ids.add(id)
        }
    ids.removeAll(protectedIds)
    ids.add("console:" + console)
    GameContentStore.removeItems(context, ids)
    ids.forEach { RecentLibraryItems.remove(context, it) }
    scrape.edit { ids.forEach { remove(it) } }
    favorites.edit {
        putStringSet("items", favorites.getStringSet("items", emptySet()).orEmpty() - ids)
    }
    preferences.edit {
        remove("rom_dirs_$console")
        remove("emulator_$console")
        putStringSet(
            "consoles",
            preferences.getStringSet("consoles", emptySet()).orEmpty() - console,
        )
    }
    LauncherItemMetadata.clearRemovedArtwork()
    invalidateLauncherCatalogCaches()
}
