package com.sersarychev.memoai.data

import android.text.Html
import android.util.Xml
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.util.concurrent.TimeUnit

data class NewsItem(
    val title: String,
    val link: String,
    val source: String
)

data class TopicNews(
    val topic: String,
    val items: List<NewsItem>
)

data class NewsTopic(
    val id: String,
    val title: String,
    val feeds: List<String>
)

object NewsTopics {
    val all = listOf(
        NewsTopic(
            id = "technology",
            title = "Технологии",
            feeds = listOf("https://habr.com/ru/rss/news/?fl=ru")
        ),
        NewsTopic(
            id = "business",
            title = "Бизнес",
            feeds = listOf(
                "https://rssexport.rbc.ru/rbcnews/news/30/full.rss",
                "https://www.kommersant.ru/RSS/news.xml"
            )
        ),
        NewsTopic(
            id = "world",
            title = "Мир",
            feeds = listOf("https://tass.ru/rss/v2.xml")
        ),
        NewsTopic(
            id = "sport",
            title = "Спорт",
            feeds = listOf("https://lenta.ru/rss/news/sport")
        ),
        NewsTopic(
            id = "science",
            title = "Наука",
            feeds = listOf("https://nplus1.ru/rss")
        )
    )

    fun byId(id: String): NewsTopic? = all.firstOrNull { it.id == id }
}

class NewsRepository {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    fun fetch(topicIds: List<String>, perTopic: Int = 6): List<TopicNews> {
        return topicIds.mapNotNull { id ->
            val topic = NewsTopics.byId(id) ?: return@mapNotNull null
            val items = topic.feeds
                .flatMap { feed -> runCatching { fetchFeed(feed, topic.title) }.getOrDefault(emptyList()) }
                .distinctBy { it.title.lowercase() }
                .take(perTopic)
            if (items.isEmpty()) null else TopicNews(topic.title, items)
        }
    }

    private fun fetchFeed(url: String, source: String): List<NewsItem> {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Tesis Android)")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return emptyList()
            val body = response.body?.string() ?: return emptyList()
            return parseRss(body, source)
        }
    }

    private fun parseRss(xml: String, source: String): List<NewsItem> {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(StringReader(xml))
        val items = ArrayList<NewsItem>()
        var inItem = false
        var title = ""
        var link = ""
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name.lowercase()) {
                    "item", "entry" -> {
                        inItem = true
                        title = ""
                        link = ""
                    }

                    "title" -> if (inItem) {
                        title = clean(parser.nextText())
                    }

                    "link" -> if (inItem) {
                        val href = parser.getAttributeValue(null, "href")
                        link = href ?: runCatching { parser.nextText() }.getOrDefault("")
                    }
                }

                XmlPullParser.END_TAG -> {
                    if (parser.name.equals("item", true) || parser.name.equals("entry", true)) {
                        if (inItem && title.isNotBlank() && link.isNotBlank()) {
                            items.add(NewsItem(title, link.trim(), source))
                        }
                        inItem = false
                    }
                }
            }
            event = parser.next()
        }
        return items
    }

    private fun clean(text: String): String =
        Html.fromHtml(text, Html.FROM_HTML_MODE_LEGACY).toString().trim()
}
