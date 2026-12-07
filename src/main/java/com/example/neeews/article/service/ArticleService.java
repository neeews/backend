package com.example.neeews.article.service;

import com.example.neeews.article.domain.Article;
import com.example.neeews.article.domain.HtmlText;
import com.example.neeews.article.domain.Importance;
import com.example.neeews.article.domain.PublishedTime;
import com.example.neeews.article.dto.response.ArticleDetailResponse;
import com.example.neeews.article.dto.response.ArticleResponse;
import com.example.neeews.article.dto.response.DailySummaryResponse;
import com.example.neeews.article.dto.response.HeadlineSectionResponse;
import com.example.neeews.article.dto.response.StoryResponse;
import com.example.neeews.article.dto.response.WeeklyEventResponse;
import com.example.neeews.article.repository.ArticleRepository;
import com.example.neeews.articleread.service.ArticleReadService;
import com.example.neeews.bookmark.service.BookmarkService;
import com.example.neeews.rss.domain.NewsSource;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class ArticleService {

    // 분야별로는 꼭 봐야 할 것만 남긴다. 전체 목록은 따로 있다.
    private static final int HEADLINES_PER_CATEGORY = 3;
    // AI/개발은 홈에 별도 섹션이 있어 분야별 주요 기사에서는 뺀다.
    private static final String DEV_CATEGORY = "AI/개발";
    private static final List<String> CATEGORY_ORDER =
            List.of("정치", "경제", "사회", "세계", "IT/과학", "AI/개발", "생활/문화", "연예/문화", "스포츠");

    // 같은 사건을 여러 매체가 쓰면 muni 점수도 나란히 높게 나와 상위 칸이 한 사건으로 채워진다.
    // 제목 문자 bigram이 짧은 쪽 기준으로 이 비율 이상 겹치면 같은 사건으로 본다.
    // 오늘 노출된 제목 80건을 쌍으로 재보니 0.45 이상은 전부 같은 사건이었고, 그 아래로는
    // "잠수사 숨져" / "묘지 작업 중 숨져"처럼 표현만 닮은 다른 사건이 섞이기 시작했다.
    private static final double SAME_EVENT_TITLE_OVERLAP = 0.45;

    // 제목만 보면 매체가 같은 사건을 전혀 다른 표현으로 뽑았을 때 놓친다
    // ("법원 '권혁빈 이혼, 2조5500억 재산분할'" / "스마일게이트 권혁빈 이혼 인용...주식 35% 지급" = 제목 0.36).
    // 그래서 본문 겹침을 보조 조건으로 얹는다. 3일치 HIGH 기사 4,468건으로 재보니
    // 본문 0.50 이상은 6쌍 모두 같은 사건이었고, 0.40~0.50 구간은 "여수 거름 중장비 끼임" /
    // "묘지 석축 작업"(0.454)처럼 사고 기사끼리 어휘만 닮은 다른 사건이 섞여 쓸 수 없다.
    private static final double SAME_EVENT_BODY_OVERLAP = 0.50;

    // 요약문은 사건의 핵심만 남아 매체가 달라도 표현이 비슷해진다. 제목만으로는 아슬하게 놓치던
    // 쌍이 요약문에서는 뚜렷하게 갈린다 — "연락사무소 447억 배상" 두 건이 제목 0.41/요약 0.67,
    // "윤석열 위증 2심" 두 건이 제목 0.44/요약 0.57이었다. 반대로 김승원 청문회를 둘러싼 서로 다른
    // 사건들은 0.15~0.26에 머물러, 0.50이면 둘을 가르는 경계로 충분하다.
    private static final double SAME_EVENT_SUMMARY_OVERLAP = 0.50;

    // 아래 네 값은 제목·요약·본문 겹침을 더한 값(0~3)에 대한 기준이다. 두 기간의 일주일 치(482건, 570건)로 쟀다.
    // 제목은 "공직선거법 위반 혐의 기소" 같은 상투어만으로도 0.45를 넘는다("경남지사 딥페이크"/"양양군수" = 합 0.85).
    // 요약·본문으로 이어진 쌍에는 걸지 않는다. 제목 표현이 제각각인 큰 사건("한준호 학력 논란", 합 0.67~0.90)이 흩어진다.
    private static final double TITLE_MATCH_MIN_EVIDENCE = 1.00;

    // 세 신호가 모두 기준에 조금씩 못 미쳐도 고르게 높으면 같은 사건이다("한동훈 제명 소송" = 0.35+0.40+0.42).
    // 1.13 이상은 전부 같은 사건이었고 1.11부터 "수원시 공무원"/"안동시장" 기소처럼 다른 사건이 섞였다.
    private static final double SAME_EVENT_EVIDENCE = 1.15;

    // 다리 기사 양쪽이 다른 사건이면 평균 0.27~0.61이었고, 연결이 하나뿐인 같은 사건(한동훈 제명 소송)은 0.83이었다.
    private static final double SAME_STORY_AVERAGE_EVIDENCE = 0.70;

    // 통신사 기사를 다른 매체가 거의 그대로 실은 경우다. 한덕수·남경주를 함께 다룬 두 건이 1.85였고, 1.50까지 낮추면 한 사건(한양대 논술 부정행위)이 쪼개졌다.
    private static final double COPIED_ARTICLE_EVIDENCE = 1.60;

    // 본문 전체를 비교하면 정치 공방 기사끼리 같은 배경 설명을 공유해 다른 사건도 0.43까지 올라간다.
    // 사건을 특정하는 정보는 리드 문단에 모여 있어 앞부분만 본다 (위 수치도 이 길이로 측정했다).
    private static final int BODY_PREFIX_LENGTH = 400;
    private static final int HEADLINE_CANDIDATE_LIMIT = HEADLINES_PER_CATEGORY * 4;
    private static final Pattern BRACKET_TAG = Pattern.compile("\\[[^\\]]*\\]");
    private static final Pattern NON_ALPHANUMERIC = Pattern.compile("[^0-9A-Za-z가-힣]");

    private static final int HOT_TOPIC_WINDOW_HOURS = 48;
    private static final int HOT_FALLBACK_WINDOW_HOURS = 72;
    private static final int HOT_ARTICLE_COUNT = 6;
    // 오늘의 뉴스는 건수를 정해 두지 않는다. 기준을 넘긴 사건은 그날 몇 건이든 다 내보낸다.
    // 다만 자정 직후처럼 오늘 치가 거의 없을 땐 화면이 비어 보여, 이 아래면 어제 치까지 이어 붙인다.
    private static final int TODAY_MIN_COUNT = 5;
    // 한 매체만 쓴 일은 그날의 사건이라기보다 그 매체가 고른 기사에 가깝다.
    private static final int MIN_SOURCES_PER_EVENT = 2;
    // 하루 10분 안에 다 읽고 끝나는 목록이 목적이라, 보도한 매체가 많은 사건 몇 개만 남긴다.
    private static final int TODAY_MAX_EVENTS = 5;
    // 달력의 주가 아니라 지금부터 7일을 본다. 달력 주로 자르면 월요일 아침 목록이 거의 비어 있다.
    private static final int WEEKLY_WINDOW_DAYS = 7;
    private static final int WEEKLY_MAX_EVENTS = 10;
    // 하루만 보도된 사건은 타임라인이 한 줄이라 이어지는 이슈로 보지 않는다.
    private static final int STORY_MIN_DAYS = 2;
    // 자정을 사이에 둔 몇 분 차이의 보도가 이틀짜리 이슈로 잡히지 않게 한다.
    private static final long STORY_MIN_SPAN_HOURS = 12;
    private static final int STORY_MAX_COUNT = 5;
    // 같은 사건을 여러 매체가 쓰면 상위 칸이 한 사건으로 채워져, 넉넉히 뽑은 뒤 사건별로 하나씩 고른다.
    private static final int CATEGORY_TOP_CANDIDATE_LIMIT = 30;
    private static final int POPULAR_WINDOW_DAYS = 7;

    private static final String FEED_BREAKING = "breaking";
    private static final String FEED_LATEST = "latest";
    private static final String FEED_HOT = "hot";

    // MySQL ngram 파서의 토큰 크기(ngram_token_size 기본값). 이보다 짧은 글자만 있는 검색어는 인덱스로 찾을 수 없다.
    private static final Pattern FULLTEXT_TERM = Pattern.compile("[\\p{L}\\p{N}]{2,}");
    // FULLTEXT 결과를 제목 일치 우선으로 정렬하려면 매칭 행마다 본 테이블을 읽어야 해서 2만 건에 약 3초가 걸린다.
    // 10만 건 기준으로 1,850건은 약 0.2초라, 정렬 의미(제목 우선)를 지키면서 비용이 감당되는 선을 3,000건으로 잡았다.
    private static final long FULLTEXT_SORT_LIMIT = 3_000;
    // IN ()이 빈 목록이 되면 SQL 오류라, 필터가 없거나 일치하는 값이 없을 때 채우는 자리표시 값
    private static final List<String> NO_FILTER_VALUE = List.of("");

    private final ArticleRepository articleRepository;
    private final BookmarkService bookmarkService;
    private final ArticleReadService articleReadService;
    private final HotTopicService hotTopicService;
    private final HomeFeedCache homeFeedCache;
    private final ArticleCrawler articleCrawler;
    private final TransactionTemplate transactionTemplate;

    @Value("${app.base-url}")
    private String baseUrl;

    @Value("${app.summary.min-score}")
    private double summaryMinScore;

    @Transactional(readOnly = true)
    public List<ArticleResponse> getBreakingArticles(String email) {
        return markRead(homeFeedCache.articles(FEED_BREAKING,
                () -> toResponses(articleRepository.findTop10ByOrderByPublishedAtDesc(), null)), email);
    }

    @Transactional(readOnly = true)
    public List<ArticleResponse> getLatestArticles(String email) {
        return markRead(homeFeedCache.articles(FEED_LATEST,
                () -> toResponses(articleRepository.findTop5ByOrderByPublishedAtDesc(), null)), email);
    }

    @Transactional(readOnly = true)
    public List<HeadlineSectionResponse> getHeadlines(String email) {
        List<HeadlineSectionResponse> sections = homeFeedCache.headlines(this::loadHeadlines);
        if (email == null) return sections;

        List<Long> ids = sections.stream().flatMap(s -> s.getArticles().stream()).map(ArticleResponse::getId).toList();
        Set<Long> readIds = articleReadService.getReadArticleIds(email, ids);
        return sections.stream()
                .map(s -> s.withArticles(s.getArticles().stream().map(a -> a.withRead(readIds.contains(a.getId()))).toList()))
                .toList();
    }

    private List<HeadlineSectionResponse> loadHeadlines() {
        LocalDateTime from = PublishedTime.startOfToday();
        Pageable limit = PageRequest.of(0, HEADLINE_CANDIDATE_LIMIT);

        List<String> categories = new ArrayList<>(articleRepository.findHeadlineCategories(from));
        categories.remove(DEV_CATEGORY);
        categories.sort(Comparator.comparingInt(ArticleService::categoryOrder));

        List<HeadlineSectionResponse> sections = new ArrayList<>();
        for (String category : categories) {
            List<Article> articles = distinctEvents(
                    articleRepository.findHeadlines(category, from, limit), HEADLINES_PER_CATEGORY);
            if (articles.isEmpty()) continue;
            sections.add(HeadlineSectionResponse.of(category, toResponses(articles, null)));
        }
        return List.copyOf(sections);
    }

    private static int categoryOrder(String category) {
        int index = CATEGORY_ORDER.indexOf(category);
        return index < 0 ? CATEGORY_ORDER.size() : index;
    }

    @Transactional(readOnly = true)
    public List<DailySummaryResponse> getDailySummaries() {
        return homeFeedCache.dailySummaries(this::loadDailySummaries);
    }

    private List<DailySummaryResponse> loadDailySummaries() {
        LocalDateTime todayFrom = PublishedTime.startOfToday();

        List<DailySummaryResponse> events = pickEventsSince(todayFrom);
        if (events.size() < TODAY_MIN_COUNT) {
            events = pickEventsSince(todayFrom.minusDays(1));
        }
        return events;
    }

    // 중요도 점수만으로는 "오늘 있었던 일"을 가릴 수 없다. muni는 뉴스 가치가 있는지를 볼 뿐이라
    // 단발 사건사고도 높게 나온다. 여러 매체가 같은 일을 동시에 다뤘다는 사실이 그보다 나은 신호라,
    // 같은 사건을 버리지 않고 묶어 보도한 매체 수를 센다. 조용한 날은 자연히 적게 나온다.
    private List<DailySummaryResponse> pickEventsSince(LocalDateTime from) {
        return clusterByEvent(articleRepository.findSummarizedImportantSince(from, summaryMinScore)).stream()
                .filter(cluster -> sourceCount(cluster) >= MIN_SOURCES_PER_EVENT)
                .sorted(Comparator.comparingLong(ArticleService::sourceCount).reversed())
                .limit(TODAY_MAX_EVENTS)
                .map(cluster -> DailySummaryResponse.of(cluster, sourceCount(cluster)))
                .toList();
    }

    // 트랜잭션을 걸지 않는다. 일주일 치를 묶는 동안 DB 커넥션을 쥐지 않도록, 조회는 리포지토리 메서드의 트랜잭션으로 끝낸다.
    public List<WeeklyEventResponse> getWeeklyEvents(String email) {
        List<WeeklyEventResponse> events = homeFeedCache.weeklyEvents(this::loadWeeklyEvents);
        if (email == null) return events;

        Set<Long> readIds = articleReadService.getReadArticleIds(
                email, events.stream().flatMap(e -> e.getArticleIds().stream()).toList());
        return events.stream()
                .map(e -> e.withRead(e.getArticleIds().stream().anyMatch(readIds::contains)))
                .toList();
    }

    // 며칠에 걸쳐 이어진 사건은 날마다의 보도가 한 묶음으로 모인다. 보도한 매체가 많은 순, 같으면 기사가 많은 순이다.
    private List<WeeklyEventResponse> loadWeeklyEvents() {
        List<Article> candidates = articleRepository.findSummarizedImportantSince(
                PublishedTime.now().minusDays(WEEKLY_WINDOW_DAYS), summaryMinScore);
        Comparator<List<Article>> byCoverage = Comparator.comparingLong(ArticleService::sourceCount);
        return clusterByEvent(candidates).stream()
                .filter(cluster -> sourceCount(cluster) >= MIN_SOURCES_PER_EVENT)
                .sorted(byCoverage.thenComparingInt(List::size).reversed())
                .limit(WEEKLY_MAX_EVENTS)
                .map(cluster -> WeeklyEventResponse.of(cluster, sourceCount(cluster)))
                .toList();
    }

    // 이번 주 꼭 알아야 할 일과 같은 일주일 치 묶음에서, 이틀 이상 이어진 사건만 최근에 움직인 순으로 고른다.
    public List<StoryResponse> getStories() {
        return homeFeedCache.stories(this::loadStories);
    }

    private List<StoryResponse> loadStories() {
        List<Article> candidates = articleRepository.findSummarizedImportantSince(
                PublishedTime.now().minusDays(WEEKLY_WINDOW_DAYS), summaryMinScore);
        Comparator<List<Article>> byLastPublished = Comparator.comparing(ArticleService::lastPublishedAt);
        return clusterByEvent(candidates).stream()
                .filter(cluster -> sourceCount(cluster) >= MIN_SOURCES_PER_EVENT)
                .filter(cluster -> publishedDays(cluster) >= STORY_MIN_DAYS)
                .filter(cluster -> Duration.between(firstPublishedAt(cluster), lastPublishedAt(cluster)).toHours() >= STORY_MIN_SPAN_HOURS)
                .sorted(byLastPublished.reversed())
                .limit(STORY_MAX_COUNT)
                .map(cluster -> StoryResponse.of(cluster, sourceCount(cluster)))
                .toList();
    }

    private static long publishedDays(List<Article> cluster) {
        return cluster.stream().map(a -> a.getPublishedAt().toLocalDate()).distinct().count();
    }

    private static LocalDateTime firstPublishedAt(List<Article> cluster) {
        return cluster.stream().map(Article::getPublishedAt).min(Comparator.naturalOrder()).orElseThrow();
    }

    private static LocalDateTime lastPublishedAt(List<Article> cluster) {
        return cluster.stream().map(Article::getPublishedAt).max(Comparator.naturalOrder()).orElseThrow();
    }

    @Transactional(readOnly = true)
    public List<ArticleResponse> getTopArticlesSince(String category, LocalDateTime since, int limit) {
        List<Article> candidates = articleRepository.findByCategoryAndPublishedAtAfterOrderByAiImportanceScoreDescPublishedAtDesc(
                category, since, PageRequest.of(0, CATEGORY_TOP_CANDIDATE_LIMIT));
        return toResponses(distinctEvents(candidates, limit), null);
    }

    // 점수 높은 순으로 들어오므로 각 묶음의 첫 기사가 그 사건의 대표가 된다.
    // 비그램은 기사마다 한 번만 만든다. 쌍마다 새로 만들면 일주일 치(수백 건)에서 비교 비용이 제곱으로 불어난다.
    // 먼저 겹친 묶음 하나에만 넣으면 같은 사건이 들어온 순서에 따라 여러 묶음으로 갈라져서, 이어진 기사를 모두 한 묶음으로 본다.
    static List<List<Article>> clusterByEvent(List<Article> candidates) {
        EventGraph graph = EventGraph.of(candidates);
        List<Integer> all = IntStream.range(0, candidates.size()).boxed().toList();
        List<List<Article>> events = new ArrayList<>();
        graph.connectedParts(all).forEach(part -> splitAtBridge(graph, part, events));
        return events;
    }

    // 두 사건을 한 기사로 묶은 보도("한덕수 1심 선고…남경주 참여재판도 결론")는 요약이 양쪽 사건과 모두 겹쳐
    // 서로 다른 사건을 한 묶음으로 잇는다. 기사 하나를 빼면 각자 여러 매체가 보도한 덩어리로 갈라지고,
    // 그 덩어리끼리 닮지도 않았으면 거기서 나눈다.
    private static void splitAtBridge(EventGraph graph, List<Integer> cluster, List<List<Article>> events) {
        // 같은 다리 기사를 여러 매체가 실으면 하나만 빼서는 갈라지지 않아 복사본까지 함께 뺀다.
        // 처음부터 함께 빼면 작은 사건은 기사가 통째로 빠져 나눌 덩어리가 남지 않으므로, 하나씩 빼 본 뒤에만 한다.
        Stream<List<Integer>> bridges = Stream.concat(
                cluster.stream().map(List::of),
                cluster.stream().map(i -> graph.withCopies(i, cluster)).filter(copies -> copies.size() > 1));
        List<List<Integer>> parts = bridges
                .map(bridge -> partsWithout(graph, cluster, bridge))
                .filter(split -> split.size() > 1)
                .findFirst()
                .orElse(List.of());
        if (parts.isEmpty()) {
            events.add(graph.articlesAt(cluster));
            return;
        }
        parts.forEach(part -> splitAtBridge(graph, part, events));
    }

    private static List<List<Integer>> partsWithout(EventGraph graph, List<Integer> cluster, List<Integer> bridge) {
        List<Integer> leftovers = new ArrayList<>(bridge);
        List<List<Integer>> parts = new ArrayList<>();
        for (List<Integer> part : graph.connectedParts(cluster.stream().filter(i -> !bridge.contains(i)).toList())) {
            if (sourceCount(graph.articlesAt(part)) < MIN_SOURCES_PER_EVENT) {
                leftovers.addAll(part);
                continue;
            }
            parts.stream()
                    .filter(other -> graph.averageEvidenceBetween(other, part) >= SAME_STORY_AVERAGE_EVIDENCE)
                    .findFirst()
                    .ifPresentOrElse(other -> other.addAll(part), () -> parts.add(part));
        }
        if (parts.size() < 2) return List.of();
        // 한 매체만 남는 자투리를 따로 떼면 매체 수 조건에 걸려 사라지므로, 다리 기사와 함께
        // 점수가 가장 높은 기사가 든 사건(맨 앞 덩어리)에 붙인다.
        parts.get(0).addAll(leftovers);
        parts.forEach(part -> part.sort(Comparator.naturalOrder()));
        return parts;
    }

    private record EventGraph(List<Article> articles, double[][] evidence, boolean[][] linked) {

        static EventGraph of(List<Article> articles) {
            List<EventFeatures> features = articles.stream().map(EventFeatures::of).toList();
            int size = features.size();
            double[][] evidence = new double[size][size];
            boolean[][] linked = new boolean[size][size];
            for (int i = 0; i < size; i++) {
                for (int j = i + 1; j < size; j++) {
                    EventOverlap overlap = features.get(i).overlapWith(features.get(j));
                    evidence[i][j] = evidence[j][i] = overlap.evidence();
                    linked[i][j] = linked[j][i] = overlap.isSameStory();
                }
            }
            return new EventGraph(articles, evidence, linked);
        }

        List<List<Integer>> connectedParts(List<Integer> indexes) {
            Set<Integer> unvisited = new LinkedHashSet<>(indexes);
            List<List<Integer>> parts = new ArrayList<>();
            for (Integer start : indexes) {
                if (!unvisited.remove(start)) continue;
                List<Integer> part = new ArrayList<>(List.of(start));
                for (int k = 0; k < part.size(); k++) {
                    boolean[] neighbors = linked[part.get(k)];
                    List<Integer> found = unvisited.stream().filter(i -> neighbors[i]).toList();
                    found.forEach(unvisited::remove);
                    part.addAll(found);
                }
                part.sort(Comparator.naturalOrder());
                parts.add(part);
            }
            return parts;
        }

        List<Integer> withCopies(int index, List<Integer> cluster) {
            return cluster.stream().filter(i -> i == index || evidence[i][index] >= COPIED_ARTICLE_EVIDENCE).toList();
        }

        double averageEvidenceBetween(List<Integer> a, List<Integer> b) {
            return a.stream()
                    .flatMapToDouble(i -> b.stream().mapToDouble(j -> evidence[i][j]))
                    .average()
                    .orElse(0);
        }

        List<Article> articlesAt(List<Integer> indexes) {
            return indexes.stream().map(articles::get).toList();
        }
    }

    // 한 매체가 같은 사건을 여러 번 써도 한 곳으로 센다. 매체 수가 곧 중요도 신호이기 때문이다.
    private static long sourceCount(List<Article> cluster) {
        return cluster.stream().map(a -> a.getSource().getDisplayName()).distinct().count();
    }

    @Transactional(readOnly = true)
    public List<ArticleResponse> getHotArticles(String email) {
        return markRead(homeFeedCache.articles(FEED_HOT, this::loadHotArticles), email);
    }

    private List<ArticleResponse> loadHotArticles() {
        LocalDateTime fallbackFrom = PublishedTime.now().minusHours(HOT_FALLBACK_WINDOW_HOURS);
        List<Article> articles = pickHotTopicArticles(hotTopicService.getCurrentHotTopics());
        fill(articles, HOT_ARTICLE_COUNT,
                () -> articleRepository.findTop6ByAiImportanceAndPublishedAtAfterOrderByPublishedAtDesc(
                        Importance.HIGH, fallbackFrom));
        // muni 장애로 판정이 밀리면 HIGH만으로는 못 채운다. LOW로 확정된 기사를 올리느니 아직 판정 전인 최신 기사로 남은 칸을 메운다.
        fill(articles, HOT_ARTICLE_COUNT,
                () -> articleRepository.findTop6ByAiImportanceIsNullAndPublishedAtAfterOrderByPublishedAtDesc(
                        fallbackFrom));
        return toResponses(articles, null);
    }

    private void fill(List<Article> target, int limit, Supplier<List<Article>> source) {
        if (target.size() >= limit) return;
        Set<Long> ids = target.stream().map(Article::getId).collect(Collectors.toSet());
        for (Article article : source.get()) {
            if (target.size() >= limit) break;
            if (ids.contains(article.getId()) || isSameEventAsAny(article, target)) continue;
            ids.add(article.getId());
            target.add(article);
        }
    }

    private static List<Article> distinctEvents(List<Article> candidates, int limit) {
        List<Article> picked = new ArrayList<>();
        for (Article candidate : candidates) {
            if (picked.size() >= limit) break;
            if (!isSameEventAsAny(candidate, picked)) picked.add(candidate);
        }
        return picked;
    }

    private static boolean isSameEventAsAny(Article candidate, List<Article> picked) {
        return picked.stream().anyMatch(p -> isSameEvent(candidate, p));
    }

    private static boolean isSameEvent(Article a, Article b) {
        return EventFeatures.of(a).isSameEvent(EventFeatures.of(b));
    }

    private record EventFeatures(Article article, Set<String> title, Set<String> summary, Set<String> body) {

        static EventFeatures of(Article article) {
            return new EventFeatures(article, charBigrams(article.getTitle()), summaryBigrams(article), bodyBigrams(article));
        }

        boolean isSameEvent(EventFeatures other) {
            return overlapWith(other).isSameEvent();
        }

        EventOverlap overlapWith(EventFeatures other) {
            return new EventOverlap(
                    overlapRatio(title, other.title),
                    overlapRatio(summary, other.summary),
                    overlapRatio(body, other.body));
        }
    }

    private record EventOverlap(double title, double summary, double body) {

        double evidence() {
            return title + summary + body;
        }

        boolean isSameEvent() {
            return title >= SAME_EVENT_TITLE_OVERLAP || matchesContent();
        }

        // 요약과 본문이 모두 있는 기사를 묶을 때만 쓴다. 헤드라인처럼 요약이 없으면 합이 낮게 나와 기준이 맞지 않는다.
        boolean isSameStory() {
            return matchesContent()
                    || evidence() >= SAME_EVENT_EVIDENCE
                    || (title >= SAME_EVENT_TITLE_OVERLAP && evidence() >= TITLE_MATCH_MIN_EVIDENCE);
        }

        private boolean matchesContent() {
            return summary >= SAME_EVENT_SUMMARY_OVERLAP || body >= SAME_EVENT_BODY_OVERLAP;
        }
    }

    // 요약이 아직 안 달린 기사는 빈 집합이 되어 이 조건으로는 걸리지 않는다 (헤드라인이 그렇다).
    private static Set<String> summaryBigrams(Article article) {
        return charBigrams(article.getAiSummary());
    }

    private static Set<String> bodyBigrams(Article article) {
        String body = article.getDescription();
        if (body == null) return Set.of();
        return charBigrams(body.length() > BODY_PREFIX_LENGTH ? body.substring(0, BODY_PREFIX_LENGTH) : body);
    }

    // 자카드 대신 짧은 쪽 기준 겹침 비율을 쓴다. 같은 사건이라도 매체마다 제목 길이가 두 배씩
    // 차이 나서, 합집합으로 나누면 제목이 긴 쪽 때문에 값이 절반으로 깎인다.
    private static double overlapRatio(Set<String> a, Set<String> b) {
        if (a.isEmpty() || b.isEmpty()) return 0;
        long common = a.stream().filter(b::contains).count();
        return (double) common / Math.min(a.size(), b.size());
    }

    private static Set<String> charBigrams(String text) {
        if (text == null) return Set.of();
        String cleaned = BRACKET_TAG.matcher(HtmlText.unescape(text)).replaceAll("");
        String normalized = NON_ALPHANUMERIC.matcher(cleaned).replaceAll("").toLowerCase();
        if (normalized.length() < 2) return normalized.isEmpty() ? Set.of() : Set.of(normalized);
        Set<String> bigrams = new HashSet<>();
        for (int i = 0; i < normalized.length() - 1; i++) {
            bigrams.add(normalized.substring(i, i + 2));
        }
        return bigrams;
    }

    // 급상승 주제별 기사 목록을 라운드로빈으로 섞어 여러 이슈가 골고루 노출되게 담는다.
    private List<Article> pickHotTopicArticles(List<String> hotTopics) {
        List<Article> result = new ArrayList<>();
        if (hotTopics.isEmpty()) {
            return result;
        }
        LocalDateTime since = PublishedTime.now().minusHours(HOT_TOPIC_WINDOW_HOURS);
        List<List<Article>> perTopic = hotTopics.stream()
                .map(topic -> articleRepository.findTopByTopicSince(topic, since, PageRequest.of(0, HOT_ARTICLE_COUNT)))
                .toList();
        Set<Long> ids = new HashSet<>();
        int maxSize = perTopic.stream().mapToInt(List::size).max().orElse(0);
        for (int i = 0; i < maxSize && result.size() < HOT_ARTICLE_COUNT; i++) {
            for (List<Article> topicArticles : perTopic) {
                if (i >= topicArticles.size() || result.size() >= HOT_ARTICLE_COUNT) continue;
                Article a = topicArticles.get(i);
                if (ids.contains(a.getId()) || isSameEventAsAny(a, result)) continue;
                ids.add(a.getId());
                result.add(a);
            }
        }
        return result;
    }

    private List<ArticleResponse> toResponses(List<Article> articles, String email) {
        Set<Long> readIds = articleReadService.getReadArticleIds(
                email, articles.stream().map(Article::getId).toList());
        return articles.stream()
                .map(a -> ArticleResponse.from(a, readIds.contains(a.getId())))
                .toList();
    }

    // 캐시된 목록은 모두에게 같은 비로그인 결과라, 로그인 사용자에게만 읽음 표시를 쿼리 한 번으로 덧씌운다.
    private List<ArticleResponse> markRead(List<ArticleResponse> articles, String email) {
        if (email == null) return articles;
        Set<Long> readIds = articleReadService.getReadArticleIds(
                email, articles.stream().map(ArticleResponse::getId).toList());
        return articles.stream().map(a -> a.withRead(readIds.contains(a.getId()))).toList();
    }

    // 크롤링은 외부 사이트를 기다리는 일이라 트랜잭션 밖에서 한다. 안에서 하면 그동안 DB 커넥션을 쥐고 있어
    // 첫 조회가 몰릴 때 풀(기본 10개)이 말라 다른 API까지 멈춘다.
    public ArticleDetailResponse getArticleDetail(Long id, String email) {
        ArticleCrawler.CrawlRequest crawlRequest = transactionTemplate.execute(status -> planCrawl(id));
        ArticleCrawler.CrawlResult crawled = crawlRequest == null ? null : articleCrawler.crawl(crawlRequest);
        ArticleDetailResponse response = transactionTemplate.execute(status -> buildDetail(id, email, crawlRequest, crawled));
        articleRepository.recordView(id, LocalDateTime.now());
        return response;
    }

    private ArticleCrawler.CrawlRequest planCrawl(Long id) {
        Article article = articleRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("기사를 찾을 수 없습니다."));
        boolean needsImage = article.getCachedImagePath() == null;
        boolean needsContent = !article.isContentCrawled();
        if (!needsImage && !needsContent) return null;
        return new ArticleCrawler.CrawlRequest(article.getId(), article.getLink(), article.getSource().getDisplayName(),
                article.getImageUrl(), needsImage, needsContent);
    }

    private ArticleDetailResponse buildDetail(Long id, String email, ArticleCrawler.CrawlRequest crawlRequest,
                                              ArticleCrawler.CrawlResult crawled) {
        Article article = articleRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("기사를 찾을 수 없습니다."));

        boolean needsUrlFix = article.getCachedImagePath() != null && !"none".equals(article.getCachedImagePath())
                && (article.getImageUrl() == null || !article.getImageUrl().contains("?w=800"));
        if (needsUrlFix) {
            article.updateCachedImage(baseUrl + "/api/images/" + article.getCachedImagePath() + "?w=800", article.getCachedImagePath());
        }
        if (crawled != null) {
            applyCrawlResult(article, crawlRequest, crawled);
        }

        articleReadService.markAsRead(id, email);

        List<ArticleResponse> related = getRelated(article);
        boolean isBookmarked = bookmarkService.isBookmarked(id, email);
        return ArticleDetailResponse.of(article, related, isBookmarked, email != null);
    }

    // 같은 기사를 먼저 연 다른 요청이 이미 반영했을 수 있어, 비어 있는 항목만 채운다.
    private void applyCrawlResult(Article article, ArticleCrawler.CrawlRequest request, ArticleCrawler.CrawlResult crawled) {
        if (request.needsImage() && article.getCachedImagePath() == null) {
            if (crawled.imageFilename() != null) {
                article.updateCachedImage(baseUrl + "/api/images/" + crawled.imageFilename() + "?w=800", crawled.imageFilename());
            } else {
                article.updateCachedImage(null, "none"); // 이미지 없음으로 확정, 재시도 방지
            }
        }
        if (request.needsContent() && !article.isContentCrawled()) {
            if (crawled.content() != null) article.updateDescription(crawled.content());
            else article.markContentCrawled();
        }
    }

    @Transactional(readOnly = true)
    public Page<ArticleResponse> getArticlesByCategory(String category, String sort, int page, String email) {
        LocalDateTime now = PublishedTime.now();
        Page<Article> result = "popular".equals(sort)
                ? articleRepository.findByCategoryOrderByPopularity(category,
                        now.minusDays(POPULAR_WINDOW_DAYS), now, PageRequest.of(page - 1, 21))
                : articleRepository.findByCategoryOptional(category,
                        PageRequest.of(page - 1, 21, Sort.by(Sort.Direction.DESC, "publishedAt")));
        return toResponsePage(result, email);
    }

    @Transactional(readOnly = true)
    public Page<ArticleResponse> searchArticles(String q, List<String> categories, List<String> sourceNames, Pageable pageable, String email) {
        Pageable unsorted = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
        boolean hasCategories = categories != null && !categories.isEmpty();
        boolean hasSources = sourceNames != null && !sourceNames.isEmpty();

        if (FULLTEXT_TERM.matcher(q).find()) {
            return toResponsePage(searchByFulltext(q, hasCategories ? categories : List.of(), sourceNames, unsorted), email);
        }

        if (hasCategories && hasSources) {
            List<NewsSource> sources = resolveNewsSources(sourceNames);
            return toResponsePage(articleRepository.searchByKeywordAndSourcesAndCategories(q, sources, categories, unsorted), email);
        }
        if (hasCategories) {
            return toResponsePage(articleRepository.searchByKeywordAndCategories(q, categories, unsorted), email);
        }
        if (hasSources) {
            List<NewsSource> sources = resolveNewsSources(sourceNames);
            return toResponsePage(articleRepository.searchByKeywordAndSources(q, sources, unsorted), email);
        }
        return toResponsePage(articleRepository.searchByKeyword(q, unsorted), email);
    }

    // ngram은 검색어를 2글자 단위로 쪼개 따옴표 구문으로 찾는다. 따옴표로 감싸야 띄어쓰기까지 포함한 부분 문자열 검색(LIKE와 같은 의미)이 된다.
    private Page<Article> searchByFulltext(String q, List<String> categories, List<String> sourceNames, Pageable pageable) {
        boolean anySource = sourceNames == null || sourceNames.isEmpty();
        List<NewsSource> sources = anySource ? List.of() : resolveNewsSources(sourceNames);
        if (!anySource && sources.isEmpty()) return Page.empty(pageable);

        String phrase = "\"" + q.replace('"', ' ').strip() + "\"";
        long matches = articleRepository.countFulltext(phrase);
        if (matches == 0) return Page.empty(pageable);

        boolean anyCategory = categories.isEmpty();
        List<String> categoryFilter = anyCategory ? NO_FILTER_VALUE : categories;
        long total = anyCategory && anySource ? matches : articleRepository.countFulltext(
                phrase, anyCategory, categoryFilter, anySource, anySource ? NO_FILTER_VALUE : sourceNamesOf(sources));

        List<Article> content = matches > FULLTEXT_SORT_LIMIT
                ? articleRepository.searchNewestFirst(q, anyCategory, categoryFilter, anySource,
                        anySource ? List.of(NewsSource.values()[0]) : sources, pageable)
                : articleRepository.searchFulltext(phrase, q, anyCategory, categoryFilter, anySource,
                        anySource ? NO_FILTER_VALUE : sourceNamesOf(sources), pageable);
        return new PageImpl<>(content, pageable, total);
    }

    private List<String> sourceNamesOf(List<NewsSource> sources) {
        return sources.stream().map(NewsSource::name).toList();
    }

    private Page<ArticleResponse> toResponsePage(Page<Article> page, String email) {
        Set<Long> readIds = articleReadService.getReadArticleIds(
                email, page.getContent().stream().map(Article::getId).toList());
        return page.map(a -> ArticleResponse.from(a, readIds.contains(a.getId())));
    }

    private List<NewsSource> resolveNewsSources(List<String> displayNames) {
        return Arrays.stream(NewsSource.values())
                .filter(s -> displayNames.contains(s.getDisplayName()))
                .toList();
    }

    private List<ArticleResponse> getRelated(Article article) {
        List<Article> related = null;
        if (article.getCategory() != null) {
            related = articleRepository.findTop5ByCategoryAndIdNotOrderByPublishedAtDesc(
                    article.getCategory(), article.getId());
        }
        if (related == null || related.isEmpty()) {
            Pageable p = PageRequest.of(0, 5, Sort.by(Sort.Direction.DESC, "publishedAt"));
            related = articleRepository.findBySource(article.getSource(), p)
                    .stream().filter(a -> !a.getId().equals(article.getId())).limit(5).toList();
        }
        return related.stream().map(ArticleResponse::from).toList();
    }
}
