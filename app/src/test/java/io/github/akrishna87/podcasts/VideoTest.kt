package io.github.akrishna87.podcasts

import io.github.akrishna87.podcasts.feed.FeedParser
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoTest {
    @Test
    fun videoFileInRssIsAVideoEpisode() {
        val rss = """<?xml version="1.0"?><rss version="2.0"><channel><title>Vid</title>
            <item><title>One</title><guid>1</guid><enclosure url="https://x.test/a.mp4" type="video/mp4" length="5000"/></item>
            </channel></rss>"""
        val e = FeedParser.parse(rss, "https://x.test/feed").episodes.single()
        assertTrue(e.isVideo)
    }
}
