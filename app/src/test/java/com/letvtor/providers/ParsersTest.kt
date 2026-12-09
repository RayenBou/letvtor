package com.letvtor.providers

import com.letvtor.model.ReplayKind
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParsersTest {
    private fun resource(name: String) = JSONObject(javaClass.getResource("/$name")!!.readText())

    @Test
    fun `rmc stream keeps the play token as DRMtoday header`() {
        val payload = JSONObject(
            """{"titre":"Enquête","background_image":{"url":"img"},"video":{"stream":{"hls":"https://cdn/master.m3u8"},
            "drm":{"play_token":"jwt","widevine":{"license_server_url":"https://lic/wv"}}}}""",
        )
        val stream = RmcPlus.parseStream(payload)!!
        assertEquals("https://cdn/master.m3u8", stream.url)
        assertEquals("https://lic/wv", stream.drm!!.licenseServer)
        assertEquals("jwt", stream.drm!!.headers["x-dt-auth-token"])
        assertEquals("Enquête", stream.programTitle)
    }

    @Test
    fun `rmc stream reads the androidtv section shape and clear streams`() {
        val payload = JSONObject("""{"sections":[{"id":"x"},{"id":"bfmtv","video":{"url":"https://cdn/live.m3u8","format":"hls"}}]}""")
        val stream = RmcPlus.parseStream(payload)!!
        assertEquals("https://cdn/live.m3u8", stream.url)
        assertNull(stream.drm)
    }

    @Test
    fun `rmc payload without video means the token was refused`() {
        assertNull(RmcPlus.parseStream(JSONObject("""{"id":"bfmtv","titre":"Direct","authent":true}""")))
    }

    @Test
    fun `rmc duration label`() {
        assertEquals(5520L, RmcPlus.parseDuration("1h 32m"))
        assertEquals(2700L, RmcPlus.parseDuration("45m"))
        assertNull(RmcPlus.parseDuration(null))
    }

    @Test
    fun `rmc home rails expose programs and playable items`() {
        val rails = resource("rmc_home.json").getJSONArray("sections")
        val items = (0 until rails.length()).flatMap { RmcPlus.parseItems(rails.getJSONObject(it), null) }
        assertTrue(items.isNotEmpty())
        assertTrue(items.all { it.refId.startsWith("/") && it.title.isNotBlank() })
        assertTrue(items.any { it.kind == ReplayKind.PROGRAM })
    }

    @Test
    fun `rmc single film page falls back to its hero banner`() {
        val episodes = RmcPlus.parseEpisodes(resource("rmc_fip.json"), "Baroudeurs")
        assertEquals(1, episodes.size)
        assertEquals(ReplayKind.EPISODE, episodes.first().kind)
    }

    @Test
    fun `sixplay prefers clear HLS over encrypted DASH`() {
        val live = SixPlay.parseLive(sixplayLive("delta_dashcenc_h264", "delta_hls_h264"))!!
        assertFalse(live.needsDrm)
        assertEquals("url-delta_hls_h264", live.stream.url)
        assertEquals("Capital", live.stream.programTitle)
        assertEquals("https://images.6play.fr/v1/images/key1/raw", live.stream.programImage)
    }

    @Test
    fun `sixplay falls back to DRM DASH`() {
        val live = SixPlay.parseLive(sixplayLive("delta_dashcenc_h264"))!!
        assertTrue(live.needsDrm)
        assertEquals("url-delta_dashcenc_h264", live.stream.url)
    }

    private fun sixplayLive(vararg types: String): JSONObject {
        val assets = JSONArray(types.map { JSONObject().put("type", it).put("full_physical_path", "url-$it").put("video_quality", "hd") })
        val item = JSONObject()
            .put("live", JSONObject().put("assets", assets))
            .put("program", JSONObject().put("title", "Capital"))
            .put("display_image", JSONObject().put("external_key", "key1"))
        return JSONObject().put("M6", JSONArray().put(item))
    }

    @Test
    fun `sixplay episode label`() {
        assertEquals("S2E5 · Titre", SixPlay.episodeLabel(JSONObject("""{"title":"Titre","season":2,"episode":5}""")))
        assertEquals("Titre — Suite", SixPlay.episodeLabel(JSONObject("""{"title":"Titre","subtitle":"Suite"}""")))
    }

    @Test
    fun `novo19 prefers widevine DASH`() {
        val play = JSONObject(
            """{"formats":[{"format":"HLS","mediaLocator":"hls"},
            {"format":"DASH","mediaLocator":"dash","drm":{"com.widevine.alpha":{"licenseServerUrl":"lic"}}}]}""",
        )
        val stream = Novo19.pickFormat(play)!!
        assertEquals("dash", stream.url)
        assertEquals("lic", stream.drm!!.licenseServer)
    }

    @Test
    fun `novo19 finds the program on air`() {
        val epg = JSONObject(
            """{"programs":[
            {"startTime":"2026-01-01T10:00:00Z","endTime":"2026-01-01T11:00:00Z","asset":{"localized":[{"title":"Avant"}]}},
            {"startTime":"2026-01-01T11:00:00Z","endTime":"2026-01-01T12:00:00Z","asset":{"localized":[{"title":"En cours",
              "images":[{"type":"poster","url":"p"},{"type":"thumbnail","url":"t"}]}]}}]}""",
        )
        val now = 1767267000000L
        assertEquals("En cours" to "t", Novo19.parseCurrentProgram(epg, now))
    }

    @Test
    fun `francetv live program uses the 16x9 thumbnail`() {
        val channel = JSONObject(
            """{"collections":[{"type":"other","items":[]},{"type":"live","items":[{"title":"Journal",
            "images":[{"type":"carre","urls":{"w:400":"square"}},{"type":"vignette_16x9","urls":{"w:800":"wide"}}]}]}]}""",
        )
        assertEquals("Journal" to "wide", FranceTv.parseLiveProgram(channel))
    }

    @Test
    fun `tf1 live exposes widevine licence`() {
        val info = JSONObject(
            """{"delivery":{"url":"https://tf1/live.m3u8","drms":{"widevine":{"url":"https://lic"}}},"media":{"title":"JT","preview":"img"}}""",
        )
        val stream = Tf1.parseLive(info)!!
        assertEquals("https://lic", stream.drm!!.licenseServer)
        assertEquals("JT", stream.programTitle)
        assertNotNull(stream.programImage)
    }

    @Test
    fun sixplayLayoutLivePrefersSignedSdDash() {
        fun asset(format: String, quality: String, path: String) =
            JSONObject().put("format", format).put("video_quality", quality).put("path", path)
        val assets = JSONArray()
            .put(asset("hlsfp", "sd", "https://sr/hls.m3u8?srtoken=a"))
            .put(asset("dashcenc", "hd", "https://sr/hd.mpd?srtoken=b"))
            .put(asset("dashcenc", "sd", "https://yospace/dash.mpd?yo.av=1"))
            .put(asset("dashcenc", "sd", "https://sr/sd.mpd?srtoken=c"))
        val item = JSONObject().put("itemContent", JSONObject().put("video", JSONObject().put("assets", assets)))
        val layout = JSONObject().put("blocks", JSONArray().put(JSONObject().put("content",
            JSONObject().put("items", JSONArray().put(item)))))
        assertEquals("https://sr/sd.mpd?srtoken=c", SixPlay.parseLayoutLive(layout))
        assertNull(SixPlay.parseLayoutLive(JSONObject().put("blocks", JSONArray())))
    }
}
