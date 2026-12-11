package com.example.neeews.article.service;

import com.example.neeews.article.dto.response.ArticleResponse;
import com.example.neeews.article.dto.response.HeadlineSectionResponse;
import com.example.neeews.article.dto.response.HighlightResponse;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;

// 메인 화면 API는 비로그인이면 누가 불러도 같은 결과인데, 요청마다 DB 조회와 사건 중복 계산을 반복했다.
// 짧게 캐시해 같은 계산을 한 번만 하고, 만료 순간에 몰린 요청도 한 번의 계산을 함께 기다린다.
// 읽음 표시는 사용자마다 달라 캐시하지 않고, 서비스에서 캐시된 목록 위에 덧씌운다.
@Component
public class HomeFeedCache {

    // RSS 수집 주기(10분)보다 훨씬 짧아 새 기사 반영이 체감되지 않는다.
    private static final Duration FEED_TTL = Duration.ofSeconds(60);
    // 하루 치 순위를 새로 계산하는 값이라 일반 목록보다 길게 둔다.
    private static final Duration TODAY_TTL = Duration.ofMinutes(5);
    // 요약 배치가 30분마다 새로 채운다. 그보다 길게 둬야 배치 사이에 만료돼 방문자가 계산을 기다리는 일이 없다.
    private static final Duration RECENT_TTL = Duration.ofHours(2);
    private static final String TODAY_KEY = "today";
    private static final String RECENT_KEY = "recent";
    private static final int MAX_ENTRIES = 16;

    private final Cache<String, List<ArticleResponse>> articleLists = newCache(FEED_TTL);
    private final Cache<String, TodayFeed> today = newCache(TODAY_TTL);
    private final Cache<String, List<HighlightResponse>> recent = newCache(RECENT_TTL);

    // 주제별 주요 기사는 오늘의 기사와 겹치지 않게 골라서, 따로 만료되면 같은 일이 양쪽에 보인다.
    public record TodayFeed(List<HighlightResponse> highlights, List<HeadlineSectionResponse> headlines) {}

    public List<ArticleResponse> articles(String key, Supplier<List<ArticleResponse>> loader) {
        return articleLists.get(key, k -> loader.get());
    }

    public TodayFeed today(Supplier<TodayFeed> loader) {
        return today.get(TODAY_KEY, k -> loader.get());
    }

    public void putToday(TodayFeed feed) {
        today.put(TODAY_KEY, feed);
    }

    public List<HighlightResponse> recent(Supplier<List<HighlightResponse>> loader) {
        return recent.get(RECENT_KEY, k -> loader.get());
    }

    public void putRecent(List<HighlightResponse> highlights) {
        recent.put(RECENT_KEY, highlights);
    }

    private static <T> Cache<String, T> newCache(Duration ttl) {
        return Caffeine.newBuilder().expireAfterWrite(ttl).maximumSize(MAX_ENTRIES).build();
    }
}
