package com.example.neeews.article.service;

import com.example.neeews.article.domain.HtmlText;
import com.example.neeews.article.dto.ArticleDigest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

// 같은 일을 다룬 매체가 몇 곳인지로 기사의 순위를 매긴다. muni 점수만 쓰면 사건·재판 기사가 위를 채워,
// 8개 매체가 쓴 "LG엔솔 사이버공격으로 생산 중단"(0.90)이 한두 매체만 쓴 판결 기사(0.93)에 밀려 빠졌다.
// 기사를 사건별로 묶지 않고 기사마다 직접 닮은 기사만 센다. 묶으면 닮은 기사를 타고 다른 사건까지 한 덩어리가 된다.
final class CoverageRanking {

    // 제목 겹침 + 본문 앞부분 겹침(0~2). 제목만 보면 "공직선거법 위반 혐의 기소" 같은 상투어로 다른 일이 이어진다.
    private static final double SAME_NEWS_OVERLAP = 0.80;
    private static final double MIN_TITLE_OVERLAP = 0.30;
    // 화면에서 같은 일이 두 번 보이는 쪽이 하나 덜 보이는 쪽보다 나빠, 고를 때는 더 느슨한 기준으로 겹침을 거른다.
    private static final double REPEATED_OVERLAP = 0.60;
    private static final double REPEATED_SINGLE_OVERLAP = 0.40;

    // 여러 매체가 똑같이 싣지만 읽을 소식은 아닌 글이다. "[경제계 인사] KT"는 9개 매체로 일주일 치 1위였다.
    private static final Pattern NOTICE_TITLE = Pattern.compile(
            "^\\s*[\\[<(【][^\\])>】]*(인사(?!청문|이트)|부고|부음|사진|포토|화보|영상|쇼츠|자막뉴스|랭킹뉴스|날씨|운세|전문(?!가|기자|위원)|오늘의)[^\\])>】]*[\\])>】]");
    // 이미 만든 요약·설명을 먼저 쓰고, 없으면 본문이 짧아 요약하지 못하는 기사를 피한다.
    // 준비된 정도가 같으면 최신 기사를 쓴다. 판결이 확정된 뒤에도 전날 쓴 "내일 선고" 기사가 나온 적이 있다.
    private static final Comparator<ArticleDigest> BY_READINESS = Comparator.comparing(ArticleDigest::summarized)
            .thenComparing(ArticleDigest::summarizable)
            .thenComparing(ArticleDigest::explained)
            .thenComparing(ArticleDigest::publishedAt)
            .reversed();

    private static final Pattern HTML_TAG = Pattern.compile("<[^>]*>");
    private static final Pattern BRACKET_TAG = Pattern.compile("\\[[^\\]]*\\]");
    private static final Pattern NON_ALPHANUMERIC = Pattern.compile("[^0-9A-Za-z가-힣]");

    private final List<Entry> ranked;

    private CoverageRanking(List<Entry> ranked) {
        this.ranked = ranked;
    }

    static CoverageRanking of(List<ArticleDigest> articles) {
        Map<String, Integer> bigramIds = new HashMap<>();
        List<Entry> entries = articles.stream()
                .filter(a -> !NOTICE_TITLE.matcher(a.title()).find())
                .map(a -> new Entry(a, bigrams(a.title(), bigramIds), bigrams(a.lead(), bigramIds)))
                .filter(e -> e.title.length > 0)
                .toList();
        linkSameNews(entries);
        entries.forEach(Entry::countSources);
        Comparator<Entry> byCoverage = Comparator.comparingInt(e -> e.sourceCount);
        return new CoverageRanking(entries.stream()
                .sorted(byCoverage.thenComparingInt(e -> e.related.size())
                        .thenComparingDouble(e -> e.article.score()).reversed())
                .toList());
    }

    // 일주일 치는 쌍이 6천만 개라 하나씩 비교하지 않는다. 제목 글자쌍마다 그 글자쌍이 든 기사를 적어 두고,
    // 거기서 제목이 어느 정도 겹친 기사만 본문까지 비교한다.
    private static void linkSameNews(List<Entry> entries) {
        Map<Integer, List<Integer>> byBigram = new HashMap<>();
        for (int i = 0; i < entries.size(); i++) {
            for (int bigram : entries.get(i).title) {
                byBigram.computeIfAbsent(bigram, k -> new ArrayList<>()).add(i);
            }
        }
        int[] common = new int[entries.size()];
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            Arrays.fill(common, 0);
            for (int bigram : entry.title) {
                for (int j : byBigram.get(bigram)) common[j]++;
            }
            for (int j = i + 1; j < entries.size(); j++) {
                if (common[j] == 0) continue;
                Entry other = entries.get(j);
                double title = (double) common[j] / Math.min(entry.title.length, other.title.length);
                if (title < MIN_TITLE_OVERLAP || title + overlap(entry.lead, other.lead) < SAME_NEWS_OVERLAP) continue;
                entry.related.add(other);
                other.related.add(entry);
            }
        }
    }

    // already에 든 소식과 같은 일은 건너뛰고, 새로 고른 것만 돌려준다.
    List<Pick> pick(int limit, int maxPerCategory, int minSources, Predicate<String> category, List<Pick> already) {
        List<Pick> picked = new ArrayList<>();
        Map<String, Integer> perCategory = new HashMap<>();
        List<Pick> shown = new ArrayList<>(already);
        for (Entry entry : ranked) {
            if (picked.size() >= limit || entry.sourceCount < minSources) break;
            String own = entry.article.category();
            if (!category.test(own) || perCategory.getOrDefault(own, 0) >= maxPerCategory) continue;
            if (entry.isMisfiled() || isRepeated(entry, shown)) continue;
            Pick pick = new Pick(entry, mostReady(entry, shown));
            shown.add(pick);
            picked.add(pick);
            perCategory.merge(own, 1, Integer::sum);
        }
        return picked;
    }

    private static boolean isRepeated(Entry entry, List<Pick> picks) {
        return picks.stream().flatMap(p -> Stream.of(p.entry, p.representative)).anyMatch(other -> {
            double title = overlap(entry.title, other.title);
            double lead = overlap(entry.lead, other.lead);
            return title >= REPEATED_SINGLE_OVERLAP || lead >= REPEATED_SINGLE_OVERLAP || title + lead >= REPEATED_OVERLAP;
        });
    }

    // 새 기사가 들어올 때마다 1위 기사가 바뀌면 이미 만든 요약·설명을 버리게 된다. 같은 일을 다룬 기사 중 준비된 것을 먼저 쓴다.
    // 두 가지 일에 걸친 기사로 바꾸면 이미 보여준 일이 다시 나올 수 있어, 바꿀 기사도 겹침을 거른다.
    private static Entry mostReady(Entry entry, List<Pick> shown) {
        return Stream.concat(Stream.of(entry), entry.related.stream())
                .filter(e -> e.article.category().equals(entry.article.category()) && !isRepeated(e, shown))
                .min(Comparator.comparing(e -> e.article, BY_READINESS))
                .orElse(entry);
    }

    // 자카드 대신 짧은 쪽 기준 겹침 비율을 쓴다. 매체마다 제목 길이가 두 배씩 차이 나서, 합집합으로 나누면 값이 절반으로 깎인다.
    private static double overlap(int[] a, int[] b) {
        if (a.length == 0 || b.length == 0) return 0;
        int common = 0;
        for (int i = 0, j = 0; i < a.length && j < b.length; ) {
            if (a[i] == b[j]) {
                common++;
                i++;
                j++;
            } else if (a[i] < b[j]) {
                i++;
            } else {
                j++;
            }
        }
        return (double) common / Math.min(a.length, b.length);
    }

    private static int[] bigrams(String text, Map<String, Integer> ids) {
        if (text == null) return new int[0];
        String plain = BRACKET_TAG.matcher(HtmlText.unescape(HTML_TAG.matcher(text).replaceAll(""))).replaceAll("");
        String normalized = NON_ALPHANUMERIC.matcher(plain).replaceAll("").toLowerCase();
        List<Integer> found = new ArrayList<>();
        for (int i = 0; i + 1 < normalized.length(); i++) {
            String bigram = normalized.substring(i, i + 2);
            Integer id = ids.get(bigram);
            if (id == null) {
                id = ids.size();
                ids.put(bigram, id);
            }
            found.add(id);
        }
        return found.stream().mapToInt(Integer::intValue).sorted().distinct().toArray();
    }

    record Pick(Entry entry, Entry representative) {

        ArticleDigest article() {
            return representative.article;
        }

        int sourceCount() {
            return entry.sourceCount;
        }
    }

    private static final class Entry {

        private final ArticleDigest article;
        private final int[] title;
        private final int[] lead;
        private final List<Entry> related = new ArrayList<>();
        private int sourceCount;

        private Entry(ArticleDigest article, int[] title, int[] lead) {
            this.article = article;
            this.title = title;
            this.lead = lead;
        }

        // 한 매체가 같은 일을 여러 번 써도 한 곳으로 센다.
        private void countSources() {
            sourceCount = (int) withRelated().map(a -> a.source().getDisplayName()).distinct().count();
        }

        // 조선일보 경제 피드에 대통령 기사가 오는 것처럼, 피드의 분야와 기사 내용이 다른 경우가 있다.
        // 같은 일을 다룬 기사가 다른 분야에 더 많으면 피드 쪽 분류가 어긋난 것으로 본다.
        private boolean isMisfiled() {
            Map<String, Long> counts = withRelated().collect(Collectors.groupingBy(ArticleDigest::category, Collectors.counting()));
            long own = counts.get(article.category());
            return counts.values().stream().anyMatch(count -> count > own);
        }

        private Stream<ArticleDigest> withRelated() {
            return Stream.concat(Stream.of(article), related.stream().map(e -> e.article));
        }
    }
}
