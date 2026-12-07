package app.giuportal.core.data.cache

import app.giuportal.core.data.db.PageCacheEntity
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Instant

class DecodedFlowTest {
    private fun row(
        json: String,
        fetchedAt: Long,
        version: Int = PARSER_VERSION,
    ) = PageCacheEntity("k", json, fetchedAt, "hash-$json", version)

    @Test
    fun `re-queries after unrelated writes are not decoded or emitted again`() =
        runTest {
            var decodes = 0
            val out =
                flowOf(row("a", 1), row("a", 1), row("a", 1))
                    .decoded {
                        decodes++
                        it.json
                    }.toList()
            assertThat(out).containsExactly(Cached("a", Instant.ofEpochMilli(1)))
            assertThat(decodes).isEqualTo(1)
        }

    @Test
    fun `same content fetched again moves fetchedAt without decoding again`() =
        runTest {
            var decodes = 0
            val out =
                flowOf(row("a", 1), row("a", 2), row("b", 3))
                    .decoded {
                        decodes++
                        it.json
                    }.toList()
            assertThat(out)
                .containsExactly(
                    Cached("a", Instant.ofEpochMilli(1)),
                    Cached("a", Instant.ofEpochMilli(2)),
                    Cached("b", Instant.ofEpochMilli(3)),
                ).inOrder()
            assertThat(decodes).isEqualTo(2)
        }

    @Test
    fun `missing rows and old parser versions read as null`() =
        runTest {
            val out = flowOf(null, row("a", 1, version = PARSER_VERSION - 1), row("a", 2)).decoded { it.json }.toList()
            assertThat(out).containsExactly(null, null, Cached("a", Instant.ofEpochMilli(2))).inOrder()
        }
}
