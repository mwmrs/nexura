package de.mwmrs.nexura.core.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class EmbedsTest {

    @ParameterizedTest
    @ValueSource(strings = {"https://www.youtube.com/watch?v=dQw4w9WgXcQ", "https://youtube.com/watch?feature=x&v=dQw4w9WgXcQ",
            "https://youtu.be/dQw4w9WgXcQ", "https://www.youtube.com/embed/dQw4w9WgXcQ",
            "https://www.youtube.com/shorts/dQw4w9WgXcQ", "https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ"})
    void recognizesYoutubeAndUsesNoCookieHost(String url) {
        Embeds.Embed embed = Embeds.parse(url).orElseThrow();
        assertEquals("dQw4w9WgXcQ", embed.videoId());
        assertEquals("https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ?autoplay=1", embed.playerUrl());
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://vimeo.com/76979871", "https://player.vimeo.com/video/76979871"})
    void recognizesVimeoWithDoNotTrack(String url) {
        assertEquals("https://player.vimeo.com/video/76979871?dnt=1&autoplay=1", Embeds.parse(url).orElseThrow().playerUrl());
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://evil.example/watch?v=dQw4w9WgXcQ", "https://youtube.com.evil.example/embed/dQw4w9WgXcQ",
            "javascript:alert(1)//youtube.com/watch?v=dQw4w9WgXcQ", "https://www.youtube.com/watch?v=short",
            "https://www.youtube.com/embed/dQw4w9WgXcQ\"onload=x", "https://vimeo.com/abc", "ftp://youtu.be/dQw4w9WgXcQ",
            "https://youtu.be/dQw4w9WgXcQ/../x"})
    void rejectsEverythingElse(String url) {
        assertTrue(Embeds.parse(url).isEmpty(), url);
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://datawrapper.dwcdn.net/AbC12/3/", "https://datawrapper.dwcdn.net/AbC12/3",
            "http://datawrapper.dwcdn.net/AbC12/3/"})
    void recognizesDatawrapperCharts(String url) {
        Embeds.Embed embed = Embeds.parse(url).orElseThrow();
        assertEquals("https://datawrapper.dwcdn.net/AbC12/3/", embed.playerUrl());
        assertEquals("AbC12", embed.videoId());
        assertTrue(embed.chart());
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://datawrapper.dwcdn.net/AbC12/", "https://www.datawrapper.de/_/AbC12/"})
    void datawrapperWithoutVersionShowsTheLatest(String url) {
        assertEquals("https://datawrapper.dwcdn.net/AbC12/", Embeds.parse(url).orElseThrow().playerUrl());
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://datawrapper.dwcdn.net/AbC1/3/", "https://datawrapper.dwcdn.net/AbC12/3/x",
            "https://datawrapper.dwcdn.net.evil.example/AbC12/3/", "https://www.datawrapper.de/AbC12/",
            "https://datawrapper.dwcdn.net/AbC12/3/\"onload=x"})
    void rejectsOtherDatawrapperUrls(String url) {
        assertTrue(Embeds.parse(url).isEmpty(), url);
    }
}
