package com.example.neeews.article.service;

import com.example.neeews.article.domain.Article;
import com.example.neeews.rss.domain.NewsSource;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ArticleServiceClusterTest {

    private static Article article(long id, NewsSource source, String title, String summary) {
        return Article.builder().id(id).source(source).title(title).aiSummary(summary).build();
    }

    private static final Article ROUNDUP = article(1, NewsSource.YONHAP,
            "'헌법재판관 미임명' 한덕수 1심 선고…남경주 참여재판도 결론",
            "한덕수 전 총리가 헌법재판관 미임명 혐의로 징역 5년을 선고받았으며, 뮤지컬 배우 남경주 씨의 성폭행 혐의 국민참여재판도 진행 중이다.");
    private static final Article HAN_1 = article(2, NewsSource.DONGA,
            "‘헌법재판관 미임명’ 한덕수 1심 징역 3년 선고",
            "한덕수 전 국무총리가 국회 헌법재판관 임명을 거부하고 부실 검증을 한 혐의로 징역 3년을 선고받았다.");
    private static final Article HAN_2 = article(3, NewsSource.HANI_POLITICS,
            "한덕수 ‘헌법재판관 미임명’ 1심 징역 3년 선고",
            "한덕수 전 국무총리가 헌법재판관 미임명 및 졸속 지명 혐의로 징역 3년을 선고받았다.");
    private static final Article NAM_1 = article(4, NewsSource.KHAN,
            "'제자 성폭행 혐의' 남경주에 징역 5년 구형…\"위력으로 간음\"",
            "뮤지컬 배우 남경주씨가 제자 성폭행 혐의로 징역 5년을 구형받고, 피해자 보호와 관련된 강력한 처벌을 요구받았다.");
    private static final Article NAM_2 = article(5, NewsSource.CHOSUN_POLITICS,
            "'제자 성폭행 혐의' 남경주에 징역 5년 구형…\"죄질 불량\"",
            "뮤지컬 배우 남경주 씨가 제자 성폭행 혐의로 징역 5년을 구형받고 국민참여재판이 진행 중이다.");

    @Test
    void 두_사건을_함께_다룬_기사가_서로_다른_사건을_한_묶음으로_잇지_않는다() {
        List<List<Article>> events = ArticleService.clusterByEvent(List.of(ROUNDUP, HAN_1, HAN_2, NAM_2, NAM_1));

        assertThat(events).containsExactly(List.of(ROUNDUP, HAN_1, HAN_2), List.of(NAM_2, NAM_1));
    }

    @Test
    void 다리_기사에만_닿은_한_매체짜리_기사는_버리지_않고_앞쪽_사건에_붙인다() {
        Article onlyNearRoundup = article(6, NewsSource.SBS_ECONOMY, "남경주 참여재판도 결론", null);

        List<List<Article>> events = ArticleService.clusterByEvent(
                List.of(ROUNDUP, HAN_1, HAN_2, NAM_2, NAM_1, onlyNearRoundup));

        assertThat(events).containsExactly(List.of(ROUNDUP, HAN_1, HAN_2, onlyNearRoundup), List.of(NAM_2, NAM_1));
    }

    @Test
    void 한쪽이_한_매체뿐이면_다리_기사로_보지_않고_그대로_묶는다() {
        List<List<Article>> events = ArticleService.clusterByEvent(List.of(ROUNDUP, HAN_1, HAN_2, NAM_2));

        assertThat(events).hasSize(1);
        assertThat(events.get(0)).containsExactly(ROUNDUP, HAN_1, HAN_2, NAM_2);
    }

    @Test
    void 다리_기사가_없는_같은_사건_묶음은_그대로다() {
        List<List<Article>> events = ArticleService.clusterByEvent(List.of(HAN_1, HAN_2, NAM_1, NAM_2));

        assertThat(events).containsExactly(List.of(HAN_1, HAN_2), List.of(NAM_1, NAM_2));
    }
}
