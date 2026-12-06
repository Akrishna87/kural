package io.github.akrishna87.podcasts.feed

import java.io.IOException
import java.net.URI
import java.net.URLEncoder

/** A video podcast on YouTube that Discover suggests. Its channel is looked up from the handle when opened. */
data class YouTubePodcast(val handle: String, val title: String, val blurb: String)

/**
 * YouTube podcasts. YouTube publishes an RSS feed for every channel and playlist, so a show on
 * YouTube follows like any other podcast. Nothing is followed unless you choose it: only the
 * shows you add appear, never a feed of everything on YouTube.
 *
 * For a channel, the feed used is its "Videos" list (long-form uploads), which leaves out Shorts
 * and live streams. A playlist, such as a show's own podcast playlist, is followed as it is.
 */
object YouTube {
    private const val FEEDS = "https://www.youtube.com/feeds/videos.xml"

    val SUGGESTED = listOf(
        YouTubePodcast("lexfridman", "Lex Fridman Podcast", "Long conversations on science, technology and history"),
        YouTubePodcast("hubermanlab", "Huberman Lab", "Science and health, explained"),
        YouTubePodcast("TheDiaryOfACEO", "The Diary Of A CEO", "Interviews on business, health and life"),
        YouTubePodcast("TimFerriss", "The Tim Ferriss Show", "Tools and habits of top performers"),
        YouTubePodcast("RanveerAllahbadia", "The Ranveer Show", "Indian conversations on wellness, business and culture"),
        YouTubePodcast("rajshamani", "Raj Shamani", "Founders and creators from India"),
        YouTubePodcast("Nikhil.Kamath", "People by WTF", "Nikhil Kamath in conversation"),
        YouTubePodcast("ZeroPodcast", "Zero Podcast", "Indian business and startup stories"),
    )

    fun isFeed(url: String) = url.contains("youtube.com/feeds/videos.xml")

    /** Whether a typed or shared link points at YouTube. */
    fun isYouTubeLink(link: String): Boolean {
        val host = hostOf(link) ?: return false
        return host == "youtube.com" || host.endsWith(".youtube.com") || host == "youtu.be"
    }

    private fun hostOf(link: String): String? =
        runCatching { URI(link.trim()).host?.lowercase()?.removePrefix("www.") }.getOrNull()

    private val CHANNEL_ID = Regex("^UC[A-Za-z0-9_-]{22}$")
    private val PAGE_CHANNEL = listOf(
        Regex("\"externalId\":\"(UC[A-Za-z0-9_-]{22})\""),
        Regex("<link rel=\"canonical\" href=\"https://www\\.youtube\\.com/channel/(UC[A-Za-z0-9_-]{22})\""),
        Regex("\"channelId\":\"(UC[A-Za-z0-9_-]{22})\""),
    )

    /** The feed for a channel's long-form videos (its "UC…" id becomes the "UULF…" uploads list). */
    fun channelFeed(channelId: String): String = "$FEEDS?playlist_id=UULF${channelId.removePrefix("UC")}"

    fun playlistFeed(playlistId: String): String = "$FEEDS?playlist_id=${URLEncoder.encode(playlistId, "UTF-8")}"

    /**
     * The feed address for a YouTube link or handle: a channel (/channel/UC…, /@handle, /c/name,
     * /user/name, or just "@handle"), a playlist (…list=PL…), or a video, which gives its channel.
     * Needs the network for anything but channel ids and playlists.
     */
    fun resolveFeed(input: String): String {
        val text = input.trim()
        if (isFeed(text)) return text
        if (CHANNEL_ID.matches(text)) return channelFeed(text)
        if (!text.contains("/") && !text.contains(".")) return fromPage("https://www.youtube.com/@${text.removePrefix("@")}")
        val url = if (text.startsWith("http")) text else "https://$text"
        val query = runCatching { URI(url).rawQuery }.getOrNull().orEmpty()
        val list = Regex("(?:^|&)list=([A-Za-z0-9_-]+)").find(query)?.groupValues?.get(1)
        // Mixes and the "Watch later" or "Liked" lists are not shows.
        if (list != null && list.length >= 13 && !list.startsWith("RD")) return playlistFeed(list)
        val path = runCatching { URI(url).path }.getOrNull().orEmpty()
        Regex("/channel/(UC[A-Za-z0-9_-]{22})").find(path)?.let { return channelFeed(it.groupValues[1]) }
        return fromPage(url)
    }

    private fun fromPage(url: String): String {
        val page = Http.get(url)
        for (r in PAGE_CHANNEL) r.find(page)?.let { return channelFeed(it.groupValues[1]) }
        throw IOException("Couldn't find a YouTube channel at that address")
    }

    /** The watch address of a video id. */
    fun watchUrl(videoId: String) = "https://www.youtube.com/watch?v=$videoId"

    private val VIDEO_ID = Regex("[?&]v=([A-Za-z0-9_-]{6,})")

    fun videoIdOf(watchUrl: String): String? = VIDEO_ID.find(watchUrl)?.groupValues?.get(1)
}
