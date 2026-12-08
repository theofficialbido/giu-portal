package app.giuportal.core.data.cache

import app.giuportal.core.data.db.GiuDatabase
import app.giuportal.core.data.db.PageCacheEntity
import app.giuportal.core.data.session.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

data class Cached<T>(
    val value: T,
    val fetchedAt: Instant,
)

/** Bumped when a parser's output shape changes, so old cache rows are ignored instead of mis-decoded. */
const val PARSER_VERSION = 1

/**
 * Decodes a row only when it is a different row. Room re-runs every page_cache query after any write to the table, so
 * a sync writing ten pages would otherwise re-decode every observed page ten times. A write that only moved fetchedAt
 * (same content) reuses the decoded value with the new time.
 */
internal fun <T> Flow<PageCacheEntity?>.decoded(decode: (PageCacheEntity) -> T?): Flow<Cached<T>?> =
    flow {
        var decodedHash: String? = null
        var decodedValue: T? = null
        distinctUntilChanged { a, b ->
            a?.contentHash == b?.contentHash && a?.fetchedAt == b?.fetchedAt && a?.parserVersion == b?.parserVersion
        }.collect { entity ->
            if (entity == null || entity.parserVersion != PARSER_VERSION) {
                decodedHash = null
                decodedValue = null
                emit(null)
            } else {
                if (entity.contentHash != decodedHash) {
                    decodedValue = decode(entity)
                    decodedHash = entity.contentHash
                }
                emit(decodedValue?.let { Cached(it, Instant.ofEpochMilli(entity.fetchedAt)) })
            }
        }
    }

/** Typed JSON rows in the encrypted database, keyed by page. */
@Singleton
class CacheStore
    @Inject
    constructor(
        private val session: Session,
    ) {
        private val json =
            Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
            }

        /** Decodes off the main thread, and only when the row itself changed (see [decoded]). */
        @OptIn(ExperimentalCoroutinesApi::class)
        fun <T> observe(
            key: String,
            serializer: KSerializer<T>,
        ): Flow<Cached<T>?> =
            session.databaseFlow
                .flatMapLatest { db ->
                    db?.cache()?.observe(key)?.decoded<T> { decodeValue(it, serializer) } ?: flowOf(null)
                }.flowOn(Dispatchers.Default)

        /** When each of [keys] was last fetched (readable rows only), without decoding any of them. */
        @OptIn(ExperimentalCoroutinesApi::class)
        fun fetchedAt(keys: List<String>): Flow<Map<String, Instant>> =
            session.databaseFlow
                .flatMapLatest { db ->
                    db
                        ?.cache()
                        ?.observeFetchedAt(keys, PARSER_VERSION)
                        ?.map { rows -> rows.associate { it.key to Instant.ofEpochMilli(it.fetchedAt) } }
                        ?: flowOf(emptyMap())
                }.distinctUntilChanged()
                .flowOn(Dispatchers.Default)

        suspend fun <T> get(
            key: String,
            serializer: KSerializer<T>,
        ): Cached<T>? =
            session
                .requireDatabase()
                .cache()
                .get(key)
                ?.let { decode(it, serializer) }

        /** Stores [value]; returns true if its content differs from what was stored before. */
        suspend fun <T> put(
            key: String,
            serializer: KSerializer<T>,
            value: T,
        ): Boolean = putInto(session.requireDatabase(), key, serializer, value)

        /** [put] into a database that isn't open in the session yet (the demo account fills its own before opening). */
        internal suspend fun <T> putInto(
            database: GiuDatabase,
            key: String,
            serializer: KSerializer<T>,
            value: T,
        ): Boolean {
            val dao = database.cache()
            val text = json.encodeToString(serializer, value)
            val hash = sha256(text)
            val old = dao.get(key)
            dao.put(PageCacheEntity(key, text, System.currentTimeMillis(), hash, PARSER_VERSION))
            return old?.contentHash != hash
        }

        private fun <T> decode(
            entity: PageCacheEntity,
            serializer: KSerializer<T>,
        ): Cached<T>? {
            if (entity.parserVersion != PARSER_VERSION) return null
            return decodeValue(entity, serializer)?.let { Cached(it, Instant.ofEpochMilli(entity.fetchedAt)) }
        }

        private fun <T> decodeValue(
            entity: PageCacheEntity,
            serializer: KSerializer<T>,
        ): T? =
            try {
                json.decodeFromString(serializer, entity.json)
            } catch (_: SerializationException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }

        private fun sha256(text: String) =
            MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    }
