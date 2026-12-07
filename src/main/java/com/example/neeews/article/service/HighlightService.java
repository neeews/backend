package com.example.neeews.article.service;

import com.example.neeews.article.domain.Article;
import com.example.neeews.article.domain.PublishedTime;
import com.example.neeews.article.dto.response.ArticleResponse;
import com.example.neeews.article.dto.response.HeadlineSectionResponse;
import com.example.neeews.article.dto.response.HighlightResponse;
import com.example.neeews.article.repository.ArticleRepository;
import com.example.neeews.article.service.CoverageRanking.Pick;
import com.example.neeews.articleread.service.ArticleReadService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

// 오늘의 기사, 주제별 주요 기사, 요즘 중요한 기사를 고른다. 셋 다 같은 일을 다룬 매체가 많은 순이다.
// 트랜잭션을 걸지 않는다. 순위를 계산하는 동안 DB 커넥션을 쥐지 않도록, 조회는 리포지토리 메서드의 트랜잭션으로 끝낸다.
@Service
@RequiredArgsConstructor
public class HighlightService {

    // AI/개발은 화면이 따로 있어 빠진다.
    private static final List<String> CATEGORIES = List.of("정치", "경제", "사회", "세계", "IT/과학", "연예/문화", "스포츠");
    private static final int HEADLINES_PER_CATEGORY = 5;

    // 달력의 하루로 자르면 아침에 열었을 때 목록이 거의 비어 있다.
    private static final int TODAY_WINDOW_HOURS = 24;
    private static final int TODAY_COUNT = 7;
    private static final int TODAY_MAX_PER_CATEGORY = 2;

    private static final int RECENT_WINDOW_DAYS = 7;
    private static final int RECENT_COUNT = 20;
    private static final int RECENT_MAX_PER_CATEGORY = 4;

    // 한 매체만 쓴 일은 그날의 중요한 일이라기보다 그 매체가 고른 기사에 가깝다.
    private static final int MIN_SOURCES = 2;

    private final ArticleRepository articleRepository;
    private final ArticleReadService articleReadService;
    private final HomeFeedCache homeFeedCache;

    public List<HighlightResponse> getToday(String email) {
        return markRead(homeFeedCache.today(this::loadToday).highlights(), email);
    }

    public List<HighlightResponse> getRecent(String email) {
        return markRead(homeFeedCache.recent(this::loadRecent), email);
    }

    public List<HeadlineSectionResponse> getHeadlines(String email) {
        List<HeadlineSectionResponse> sections = homeFeedCache.today(this::loadToday).headlines();
        if (email == null) return sections;

        List<Long> ids = sections.stream().flatMap(s -> s.getArticles().stream()).map(ArticleResponse::getId).toList();
        Set<Long> readIds = articleReadService.getReadArticleIds(email, ids);
        return sections.stream()
                .map(s -> s.withArticles(s.getArticles().stream().map(a -> a.withRead(readIds.contains(a.getId()))).toList()))
                .toList();
    }

    // 배치가 요약·설명을 새로 붙인 뒤 부른다. 일주일 치 계산은 몇 초 걸려, 첫 방문자가 기다리지 않게 미리 채워 둔다.
    public void refresh() {
        homeFeedCache.putToday(loadToday());
        homeFeedCache.putRecent(loadRecent());
    }

    // 요약은 이 두 목록에만 쓰여, 여기 오른 기사만 만든다.
    public List<Long> getUnsummarizedIds() {
        return Stream.concat(getToday(null).stream(), getRecent(null).stream())
                .filter(h -> h.getSummary() == null)
                .map(HighlightResponse::getId)
                .distinct()
                .toList();
    }

    private HomeFeedCache.TodayFeed loadToday() {
        CoverageRanking ranking = rankSince(PublishedTime.now().minusHours(TODAY_WINDOW_HOURS));
        List<Pick> today = ranking.pick(TODAY_COUNT, TODAY_MAX_PER_CATEGORY, MIN_SOURCES, c -> true, List.of());

        // 첫 화면에 함께 놓이므로 오늘의 기사나 다른 주제에 나온 일은 다시 올리지 않는다.
        List<Pick> shown = new ArrayList<>(today);
        List<HeadlineSectionResponse> sections = new ArrayList<>();
        for (String category : CATEGORIES) {
            List<Pick> picks = ranking.pick(HEADLINES_PER_CATEGORY, HEADLINES_PER_CATEGORY, 1, category::equals, shown);
            if (picks.isEmpty()) continue;
            shown.addAll(picks);
            sections.add(HeadlineSectionResponse.of(category, toResponses(picks, (article, pick) -> ArticleResponse.from(article))));
        }
        return new HomeFeedCache.TodayFeed(toHighlights(today), List.copyOf(sections));
    }

    private List<HighlightResponse> loadRecent() {
        return toHighlights(rankSince(PublishedTime.now().minusDays(RECENT_WINDOW_DAYS))
                .pick(RECENT_COUNT, RECENT_MAX_PER_CATEGORY, MIN_SOURCES, c -> true, List.of()));
    }

    private CoverageRanking rankSince(LocalDateTime from) {
        return CoverageRanking.of(articleRepository.findDigestsSince(from, CATEGORIES, ArticleSummaryService.MIN_BODY_LENGTH));
    }

    private List<HighlightResponse> toHighlights(List<Pick> picks) {
        return toResponses(picks, (article, pick) -> HighlightResponse.of(article, pick.sourceCount()));
    }

    private <T> List<T> toResponses(List<Pick> picks, BiFunction<Article, Pick, T> mapper) {
        Map<Long, Article> articles = articleRepository.findAllById(picks.stream().map(p -> p.article().id()).toList()).stream()
                .collect(Collectors.toMap(Article::getId, Function.identity()));
        return picks.stream()
                .filter(p -> articles.containsKey(p.article().id()))
                .map(p -> mapper.apply(articles.get(p.article().id()), p))
                .toList();
    }

    private List<HighlightResponse> markRead(List<HighlightResponse> highlights, String email) {
        if (email == null) return highlights;
        Set<Long> readIds = articleReadService.getReadArticleIds(email, highlights.stream().map(HighlightResponse::getId).toList());
        return highlights.stream().map(h -> h.withRead(readIds.contains(h.getId()))).toList();
    }
}
