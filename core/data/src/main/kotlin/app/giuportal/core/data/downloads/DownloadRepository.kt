package app.giuportal.core.data.downloads

import android.content.Context
import app.giuportal.core.data.db.DownloadEntity
import app.giuportal.core.data.session.Session
import app.giuportal.model.CmsItem
import app.giuportal.network.GiuHosts
import app.giuportal.network.PageFetcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okio.buffer
import okio.sink
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

class UnsupportedFileException(
    message: String,
) : IOException(message)

/** What a file turned out to be after checking its first bytes (the server's Content-Type is not trusted). */
enum class FileKind(
    val mime: String,
    val extension: String,
) {
    PDF("application/pdf", "pdf"),
    DOCX("application/vnd.openxmlformats-officedocument.wordprocessingml.document", "docx"),
    PPTX("application/vnd.openxmlformats-officedocument.presentationml.presentation", "pptx"),
    XLSX("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "xlsx"),
    ZIP("application/zip", "zip"),
    DOC("application/msword", "doc"),
    PPT("application/vnd.ms-powerpoint", "ppt"),
    PNG("image/png", "png"),
    JPEG("image/jpeg", "jpg"),
    MP4("video/mp4", "mp4"),
    TEXT("text/plain", "txt"),
    ;

    companion object {
        /** Magic bytes first; the URL's extension only chooses between formats that share a container (ZIP, OLE). */
        @Suppress("MagicNumber") // file signatures are the point here
        fun detect(
            head: ByteArray,
            urlExtension: String,
        ): FileKind? {
            fun starts(vararg b: Int) = head.size >= b.size && b.indices.all { head[it] == b[it].toByte() }
            val ext = urlExtension.lowercase()
            return when {
                starts(0x25, 0x50, 0x44, 0x46) -> {
                    PDF
                }

                starts(0x50, 0x4B, 0x03, 0x04) -> {
                    when (ext) {
                        "docx" -> DOCX
                        "pptx" -> PPTX
                        "xlsx" -> XLSX
                        else -> ZIP
                    }
                }

                starts(0xD0, 0xCF, 0x11, 0xE0) -> {
                    if (ext == "ppt") PPT else DOC
                }

                starts(0x89, 0x50, 0x4E, 0x47) -> {
                    PNG
                }

                starts(0xFF, 0xD8, 0xFF) -> {
                    JPEG
                }

                head.size >= 8 && String(head, 4, 4, Charsets.US_ASCII) == "ftyp" -> {
                    MP4
                }

                ext in
                    setOf(
                        "txt",
                        "c",
                        "java",
                        "py",
                        "kt",
                        "cpp",
                        "h",
                        "md",
                        "csv",
                    ) && head.none { it == 0.toByte() } -> {
                    TEXT
                }

                else -> {
                    null
                }
            }
        }
    }
}

/**
 * CMS files, downloaded into app-private `noBackupFilesDir/downloads` under generated names: the server's file name
 * is never used as a path (no traversal), only shown. Size-capped while streaming; type checked by magic bytes.
 */
@Singleton
class DownloadRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val fetcher: PageFetcher,
        private val session: Session,
    ) {
        private val dir get() = File(context.noBackupFilesDir, "downloads").apply { mkdirs() }

        /** Names of the .part files being written now. */
        private val active: MutableSet<String> = ConcurrentHashMap.newKeySet()

        @OptIn(ExperimentalCoroutinesApi::class)
        fun downloads(): Flow<Map<String, DownloadEntity>> =
            session.databaseFlow.flatMapLatest { db ->
                db?.downloads()?.observe()?.map { list -> list.associateBy { it.itemId } } ?: flowOf(emptyMap())
            }

        fun file(entity: DownloadEntity): File = File(dir, entity.fileName)

        suspend fun download(item: CmsItem): DownloadEntity =
            withContext(Dispatchers.IO) {
                if (session.demo.value) throw UnsupportedFileException("The demo has no real files to download")
                val url = item.url?.toHttpUrl() ?: throw UnsupportedFileException("Nothing to download")
                if (url.host != GiuHosts.CMS) throw UnsupportedFileException("Only CMS files are downloaded in the app")
                val base = sha256(item.id + "|" + url).take(24)
                val tmp = File(dir, "$base.part")
                active += tmp.name
                try {
                    tmp.sink().buffer().use { sink -> fetcher.download(url, MAX_FILE_BYTES, sink) }
                    val head =
                        tmp.inputStream().use { input ->
                            ByteArray(HEAD).let { b -> b.copyOf(input.read(b).coerceAtLeast(0)) }
                        }
                    val urlExt =
                        url.pathSegments
                            .lastOrNull()
                            .orEmpty()
                            .substringAfterLast('.', "")
                    val kind =
                        FileKind.detect(head, urlExt)
                            ?: throw UnsupportedFileException("Unsupported or unrecognised file type")
                    val target = File(dir, "$base.${kind.extension}")
                    if (!tmp.renameTo(target)) throw IOException("Could not store the file")
                    val entity =
                        DownloadEntity(
                            item.id.ifEmpty {
                                base
                            },
                            target.name,
                            displayName(
                                item.title,
                                kind,
                            ),
                            kind.mime,
                            target.length(),
                            System.currentTimeMillis(),
                        )
                    val previous =
                        try {
                            val downloads = session.requireDatabase().downloads()
                            downloads.get(entity.itemId).also { downloads.put(entity) }
                        } catch (e: Exception) {
                            // The app locked mid-download, or the write failed: without a record the file could never
                            // be listed or deleted, so don't leave it behind.
                            target.delete()
                            throw e
                        }
                    // A changed link or file type gives a new name; the old file has just lost its record.
                    if (previous != null && previous.fileName != entity.fileName) File(dir, previous.fileName).delete()
                    entity
                } finally {
                    tmp.delete()
                    active -= tmp.name
                }
            }

        suspend fun delete(entity: DownloadEntity) =
            withContext(Dispatchers.IO) {
                file(entity).delete()
                session.requireDatabase().downloads().delete(entity.itemId)
            }

        /**
         * A copy under cache/share for FileProvider (which can't serve noBackupFilesDir). The copy is replaced on
         * every share and the whole folder is cleared at startup.
         */
        suspend fun shareCopy(entity: DownloadEntity): File =
            withContext(Dispatchers.IO) {
                val share =
                    File(context.cacheDir, "share").apply {
                        deleteRecursively()
                        mkdirs()
                    }
                File(share, entity.displayName).also { file(entity).copyTo(it, overwrite = true) }
            }

        /** Also deletes partial downloads left by a process that died mid-download (not ones running now). */
        fun clearShareCache() {
            File(context.cacheDir, "share").deleteRecursively()
            dir.listFiles { f -> f.name.endsWith(".part") && f.name !in active }?.forEach { it.delete() }
        }

        private fun displayName(
            title: String,
            kind: FileKind,
        ): String {
            val safe =
                title
                    .replace(Regex("[^\\p{L}\\p{N} ._()-]"), "_")
                    .trim('.', ' ')
                    .take(80)
                    .ifEmpty { "file" }
            return "$safe.${kind.extension}"
        }

        private fun sha256(text: String) =
            MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

        private companion object {
            const val MAX_FILE_BYTES = 200L * 1024 * 1024
            const val HEAD = 16
        }
    }
