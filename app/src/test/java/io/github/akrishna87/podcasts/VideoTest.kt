package io.github.akrishna87.podcasts

import io.github.akrishna87.podcasts.feed.FeedParser
import io.github.akrishna87.podcasts.feed.YouTube
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoTest {
    private val feedUrl = "https://www.youtube.com/feeds/videos.xml?playlist_id=UULFJIfeSCssxSC_Dhc5s7woww"

    private val youtubeFeed = """<?xml version="1.0" encoding="UTF-8"?>
<feed xmlns:yt="http://www.youtube.com/xml/schemas/2015" xmlns:media="http://search.yahoo.com/mrss/" xmlns="http://www.w3.org/2005/Atom">
 <id>yt:playlist:UULFJIfeSCssxSC_Dhc5s7woww</id>
 <yt:channelId>UCJIfeSCssxSC_Dhc5s7woww</yt:channelId>
 <title>Videos</title>
 <author><name>The Show</name><uri>https://www.youtube.com/channel/UCJIfeSCssxSC_Dhc5s7woww</uri></author>
 <entry>
  <id>yt:video:abc123XYZ_-</id>
  <yt:videoId>abc123XYZ_-</yt:videoId>
  <title>Episode one</title>
  <link rel="alternate" href="https://www.youtube.com/watch?v=abc123XYZ_-"/>
  <author><name>The Show</name></author>
  <published>2026-12-05T21:00:10+00:00</published>
  <media:group>
   <media:title>Episode one</media:title>
   <media:thumbnail url="https://i2.ytimg.com/vi/abc123XYZ_-/hqdefault.jpg" width="480" height="360"/>
   <media:description>Guest talk &amp; notes</media:description>
  </media:group>
 </entry>
</feed>"""

    @Test
    fun youtubeFeedBecomesVideoEpisodes() {
        val f = FeedParser.parse(youtubeFeed, feedUrl)
        assertEquals("The Show", f.podcast.title)
        assertEquals(1, f.episodes.size)
        val e = f.episodes[0]
        assertTrue(e.isYouTube)
        assertTrue(e.isVideo)
        assertFalse(e.isVideoFile)
        assertEquals("https://www.youtube.com/watch?v=abc123XYZ_-", e.audioUrl)
        assertEquals("abc123XYZ_-", YouTube.videoIdOf(e.audioUrl))
        assertEquals("https://i2.ytimg.com/vi/abc123XYZ_-/hqdefault.jpg", e.artworkUrl)
        assertEquals("Guest talk & notes", e.description)
        assertEquals(e.artworkUrl, f.podcast.artworkUrl)
    }

    @Test
    fun videoFileInRssIsAVideoEpisode() {
        val rss = """<?xml version="1.0"?><rss version="2.0"><channel><title>Vid</title>
            <item><title>One</title><guid>1</guid><enclosure url="https://x.test/a.mp4" type="video/mp4" length="5000"/></item>
            </channel></rss>"""
        val e = FeedParser.parse(rss, "https://x.test/feed").episodes.single()
        assertTrue(e.isVideoFile)
        assertFalse(e.isYouTube)
    }

    @Test
    fun resolvesChannelsAndPlaylistsWithoutTheNetwork() {
        assertEquals(feedUrl, YouTube.resolveFeed("UCJIfeSCssxSC_Dhc5s7woww"))
        assertEquals(feedUrl, YouTube.resolveFeed("https://www.youtube.com/channel/UCJIfeSCssxSC_Dhc5s7woww"))
        assertEquals(
            "https://www.youtube.com/feeds/videos.xml?playlist_id=PLabcdefghijklmnop",
            YouTube.resolveFeed("https://www.youtube.com/playlist?list=PLabcdefghijklmnop"),
        )
    }

    @Test
    fun recognisesYouTubeLinks() {
        assertTrue(YouTube.isYouTubeLink("https://www.youtube.com/@lexfridman"))
        assertTrue(YouTube.isYouTubeLink("https://youtu.be/abc"))
        assertFalse(YouTube.isYouTubeLink("https://example.com/feed.xml"))
    }
}
