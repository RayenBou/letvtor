package com.letvtor.providers

import com.letvtor.core.Http
import com.letvtor.model.ReplayKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

class LiveProvidersTest {
    @Before
    fun onlyWhenRequested() = assumeTrue(System.getProperty("live") == "true")

    private fun assertPlayable(url: String) = runBlocking {
        val manifest = Http.get(url)
        assertTrue("manifest HTTP ${manifest.code} for $url", manifest.ok)
        assertTrue(manifest.body.contains("#EXTM3U") || manifest.body.contains("<MPD"))
    }

    @Test
    fun franceTv() = runBlocking {
        FranceTv.CHANNELS.forEach { def ->
            val stream = FranceTv.live(def)
            assertNotNull("${def.name} program", stream.programTitle)
            assertPlayable(stream.url)
        }
        val collections = FranceTv.replayCollections("france-2")
        assertTrue(collections.isNotEmpty())
        assertPlayable(FranceTv.videoUrl(collections.first().items.first().refId))
    }

    @Test
    fun dailymotion() = runBlocking {
        Dailymotion.CHANNELS.forEach { def -> assertPlayable(Dailymotion.stream(def.videoId, def.embedder).url) }
    }

    @Test
    fun arte() = runBlocking {
        assertPlayable(Arte.live().url)
        val collections = Arte.replayCollections()
        assertTrue(collections.isNotEmpty())
        assertPlayable(Arte.replayUrl(collections.first().items.first().refId))
    }

    @Test
    fun novo19() = runBlocking {
        val stream = Novo19.live()
        assertNotNull(stream.drm)
        assertPlayable(stream.url)
    }

    @Test
    fun sixplayCatalog() = runBlocking {
        val collections = SixPlay.replayCollections()
        assertTrue(collections.isNotEmpty())
        val program = collections.first().items.first()
        assertEquals(ReplayKind.PROGRAM, program.kind)
        assertTrue(SixPlay.episodes(program).isNotEmpty())
    }

    @Test
    fun tf1Catalog() = runBlocking {
        val collections = Tf1.replayCollections()
        assertTrue(collections.isNotEmpty())
        assertTrue(Tf1.episodes(collections.first().items.first()).isNotEmpty())
    }

    @Test
    fun rmcCatalog() = runBlocking {
        val collections = RmcPlus.replayCollections()
        assertTrue(collections.size >= 5)
        collections.forEach { collection ->
            collection.items.filter { it.kind == ReplayKind.PROGRAM }.take(2).forEach { program ->
                assertTrue("${collection.label} / ${program.title}", RmcPlus.episodes(program).isNotEmpty())
            }
        }
    }

    @Test
    fun sixplayReplayNeedsAnAccountOnlyForProtectedVideos() = runBlocking {
        val program = SixPlay.replayCollections().first().items.first()
        val episode = SixPlay.episodes(program).first()
        try {
            assertPlayable(SixPlay.replayStream(null, episode.refId).url)
        } catch (e: com.letvtor.model.AuthRequiredException) {
            assertEquals(com.letvtor.model.Service.SIXPLAY, e.service)
        }
    }

    @Test
    fun sixplaySearchToleratesTypos() = runBlocking {
        val results = SixPlay.search("lamour")
        assertTrue(results.any { it.title == "L'amour est dans le pré" })
        assertTrue(SixPlay.episodes(results.first { it.title == "L'amour est dans le pré" }).isNotEmpty())
    }
}
