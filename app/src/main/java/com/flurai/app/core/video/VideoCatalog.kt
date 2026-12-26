package com.flurai.app.core.video

import java.net.URLEncoder

/**
 * A YouTube channel worth watching at some levels. We link to a YouTube search for the channel
 * instead of a channel id or video ids: those can go stale, and searches always resolve.
 */
data class VideoChannel(
    val name: String,
    val focus: String,
    /** JLPT numbers (5 = N5) this channel suits. */
    val levels: Set<Int>,
    val query: String,
)

/** The Learning tab: channels that teach Japanese. Hand-picked; no YouTube API key or network call is involved. */
val videoChannels = listOf(
    VideoChannel("Japanese Ammo with Misa", "Friendly grammar and everyday phrases, mostly in English.", setOf(5, 4, 3), "Japanese Ammo with Misa"),
    VideoChannel("Organic Japanese with Cure Dolly", "Lesson series that teaches grammar in a natural order, from the first sentence.", setOf(5, 4), "Organic Japanese with Cure Dolly"),
    VideoChannel("Tokini Andy", "Genki textbook walkthroughs and practical beginner Japanese.", setOf(5, 4), "Tokini Andy Genki"),
    VideoChannel("Miku Real Japanese", "Natural spoken Japanese with explanations and subtitles.", setOf(4, 3, 2), "Miku Real Japanese"),
    VideoChannel("Game Gengo", "Learn the language of video games, with grammar breakdowns.", setOf(4, 3, 2), "Game Gengo"),
    VideoChannel("Nihongo no Mori", "JLPT lessons taught entirely in Japanese, N5 to N1.", setOf(3, 2, 1), "日本語の森 JLPT"),
)

/** The sections of the Immersion tab, in the order they are shown. */
enum class ImmersionKind(val title: String, val note: String) {
    Videos("Videos", "Pictures, stories, and daily life. Watch what is happening and let the words follow."),
    Podcasts("Podcasts", "People talking, made for listening practice. Good for a walk or the train."),
    Kids("Children's shows", "Everyday words and clear pictures, but the characters talk at a natural speed."),
}

data class ImmersionChannel(val kind: ImmersionKind, val channel: VideoChannel)

private fun immersion(kind: ImmersionKind, name: String, focus: String, levels: Set<Int>, query: String = name) =
    ImmersionChannel(kind, VideoChannel(name, focus, levels, query))

/**
 * The Immersion tab: channels spoken in Japanese, with no lessons in English. Each was checked on YouTube
 * (active, Japanese speech, [VideoChannel.query] finds it); within a section the easiest come first.
 */
val immersionChannels = listOf(
    immersion(ImmersionKind.Videos, "Natural Japanese (NIJ)", "Slow Japanese with drawings, from complete beginner up. Formerly Comprehensible Japanese.", setOf(5, 4, 3), "Natural Japanese NIJ"),
    immersion(ImmersionKind.Videos, "にほんごのじかん", "Yuki talks through pictures, crafts, and games. Each title says its level.", setOf(5, 4, 3), "にほんごのじかん Japanese Comprehensible Input"),
    immersion(ImmersionKind.Videos, "けんさんおかえり", "Ken shows words through real actions and takes you around Japan.", setOf(5, 4), "けんさんおかえり Japanese"),
    immersion(ImmersionKind.Videos, "Japanese super immersion", "Easy conversations about daily situations, starting from zero.", setOf(5, 4)),
    immersion(ImmersionKind.Videos, "いろいろな日本語", "Anime, games, and kanji explained in simple Japanese with hand-drawn pictures.", setOf(4, 3)),
    immersion(ImmersionKind.Videos, "Speak Japanese Naturally", "Fumi cooks, shops, and walks around Japan, speaking clearly.", setOf(4, 3)),
    immersion(ImmersionKind.Videos, "あかね的日本語教室", "Walking vlogs and talks by a Japanese teacher, about life in Japan.", setOf(3, 2)),
    immersion(ImmersionKind.Videos, "QuizKnock", "Quizzes and puzzles made for Japanese viewers, at full speed.", setOf(2, 1)),

    immersion(ImmersionKind.Podcasts, "Nihongo con Teppei", "Short, relaxed episodes for beginners, spoken simply.", setOf(5, 4, 3), "Nihongo con Teppei beginners"),
    immersion(ImmersionKind.Podcasts, "Japanese with Shun", "Clear, slow episodes and easy vlogs. Many titles say N5-N4 or N4-N3.", setOf(5, 4, 3)),
    immersion(ImmersionKind.Podcasts, "日本語の聴解のためのPodcast", "Akane talks about one small topic in about three minutes, plus longer radio episodes.", setOf(4, 3)),
    immersion(ImmersionKind.Podcasts, "EASY JAPANESE PODCAST", "Masa and Asami chat for about ten minutes, with Japanese subtitles.", setOf(3, 2)),
    immersion(ImmersionKind.Podcasts, "YUYUの日本語Podcast", "A Japanese teacher on language, travel, and daily life.", setOf(3, 2)),
    immersion(ImmersionKind.Podcasts, "Bite Size Japanese", "Layla talks about everyday topics for N3 and N2 learners.", setOf(3, 2)),
    immersion(ImmersionKind.Podcasts, "Learn Japanese with Noriko", "Thoughtful talks and interviews, with Japanese subtitles.", setOf(3, 2)),
    immersion(ImmersionKind.Podcasts, "Haru no Nihongo", "Culture, news, and life in Japan for N2 and N1 learners.", setOf(2, 1)),
    immersion(ImmersionKind.Podcasts, "ゆる言語学ラジオ", "Two friends chat about language and linguistics, made for Japanese listeners.", setOf(1)),

    immersion(ImmersionKind.Kids, "ミッフィー (Miffy)", "Gentle stories about Miffy and her friends.", setOf(5, 4), "ミッフィー 公式 日本語"),
    immersion(ImmersionKind.Kids, "ボンボンアカデミー", "Children's songs with movements, and picture books read aloud.", setOf(5, 4)),
    immersion(ImmersionKind.Kids, "ポケモン Kids TV", "Short Pokémon songs, games, and cartoons.", setOf(5, 4)),
    immersion(ImmersionKind.Kids, "しまじろうチャンネル", "Songs and cartoons about daily habits with Shimajiro the tiger.", setOf(4, 3)),
    immersion(ImmersionKind.Kids, "ペッパピッグ (Peppa Pig)", "Peppa's family life, dubbed in Japanese.", setOf(4, 3), "ペッパピッグ 日本語 公式"),
    immersion(ImmersionKind.Kids, "パウ・パトロール (PAW Patrol)", "Rescue adventures, dubbed in Japanese.", setOf(3), "パウ・パトロール 公式 日本語"),
    immersion(ImmersionKind.Kids, "まんが日本昔ばなし", "Classic animated folk tales, with old-fashioned words and dialect.", setOf(2, 1), "【公式】まんが日本昔ばなし"),
)

/** The Immersion tab at one level: every section that has something, in order. */
fun immersionFor(jlpt: Int): List<Pair<ImmersionKind, List<VideoChannel>>> = ImmersionKind.entries.mapNotNull { kind ->
    immersionChannels.filter { it.kind == kind && jlpt in it.channel.levels }.map { it.channel }
        .takeIf { it.isNotEmpty() }?.let { kind to it }
}

/** A specific video or playlist we recommend by link (given by the project owner, so the link is known good). */
data class FeaturedVideo(val title: String, val by: String, val note: String, val levels: Set<Int>, val url: String)

val featuredVideos = listOf(
    FeaturedVideo(
        title = "Lesson 1: Japanese made easy! The core Japanese sentence",
        by = "Organic Japanese with Cure Dolly",
        note = "A calm, step-by-step course that builds Japanese from the simplest sentence.",
        levels = setOf(5, 4),
        url = "https://youtu.be/pSvH9vH60Ig",
    ),
)

fun featuredFor(jlpt: Int): List<FeaturedVideo> = featuredVideos.filter { jlpt in it.levels }

fun channelsFor(jlpt: Int): List<VideoChannel> = videoChannels.filter { jlpt in it.levels }

fun searchUrl(query: String): String = "https://www.youtube.com/results?search_query=" + URLEncoder.encode(query, "UTF-8")

/** Search for explanations of one grammar pattern, e.g. "たことがある Japanese grammar". */
fun grammarQuery(pattern: String): String = pattern.removePrefix("〜").substringBefore(" (") + " Japanese grammar"
