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

    @Test
    void 제목의_상투어만_겹친_다른_사건은_묶지_않는다() {
        Article deepfake1 = article(11, NewsSource.YONHAP,
                "'경남지사 선거 딥페이크 의혹' 10명 공직선거법 위반 혐의 기소",
                "경남지사 후보 캠프의 딥페이크 영상 제작 의혹으로 10명이 재판에 넘겨졌다.");
        Article deepfake2 = article(12, NewsSource.KHAN,
                "'경남지사 선거 딥페이크 의혹' 12명 송치…박완수 지사 불송치",
                "경남지사 후보 캠프의 딥페이크 영상 제작 의혹으로 12명이 송치됐다.");
        Article other = article(13, NewsSource.CHOSUN_POLITICS,
                "김정중 강원 양양군수, 공직선거법 위반 혐의 기소",
                "양양군수가 유권자 장례식장에서 조의금을 낸 혐의로 재판을 받게 됐다.");

        List<List<Article>> events = ArticleService.clusterByEvent(List.of(deepfake1, deepfake2, other));

        assertThat(events).containsExactly(List.of(deepfake1, deepfake2), List.of(other));
    }

    @Test
    void 먼저_따로_생긴_묶음도_나중_기사가_이으면_한_사건으로_합친다() {
        Article first = article(21, NewsSource.YONHAP, "세종 중학교 흉기난동", "가나다라마바사아");
        Article second = article(22, NewsSource.KHAN, "교직원 스토킹 전직 공무원", "자차카타파하거너");
        Article linking = article(23, NewsSource.DONGA, "범행 동기 조사", "가나다라마바사아 자차카타파하거너");

        assertThat(ArticleService.clusterByEvent(List.of(first, second))).hasSize(2);
        assertThat(ArticleService.clusterByEvent(List.of(first, second, linking)))
                .containsExactly(List.of(first, second, linking));
    }

    @Test
    void 기사_하나로만_이어져도_양쪽이_충분히_닮았으면_나누지_않는다() {
        // 앞 두 건과 뒤 두 건은 제목·요약이 0.4씩 겹쳐(합 0.8) 직접 이어지지는 않지만 같은 사건으로 볼 만큼 닮았다.
        Article suit1 = article(31, NewsSource.YONHAP, "가나다라마바사아자차카", "거너더러머버서어저처커");
        Article suit2 = article(32, NewsSource.KHAN, "가나다라마바사아자차카", "거너더러머버서어저처커");
        Article notice1 = article(33, NewsSource.DONGA, "가나다라마고노도로모보", "거너더러머구누두루무부");
        Article notice2 = article(34, NewsSource.CHOSUN_POLITICS, "가나다라마고노도로모보", "거너더러머구누두루무부");
        Article bridge = article(35, NewsSource.HANI_POLITICS, "제명 소송", "거너더러머버서어저처커 거너더러머구누두루무부");

        assertThat(ArticleService.clusterByEvent(List.of(suit1, suit2, notice1, notice2))).hasSize(2);
        assertThat(ArticleService.clusterByEvent(List.of(suit1, suit2, notice1, notice2, bridge)))
                .containsExactly(List.of(suit1, suit2, notice1, notice2, bridge));
    }

    @Test
    void 두_사건을_함께_다룬_기사를_여러_매체가_실어도_사건을_잇지_않는다() {
        Article copied = article(7, NewsSource.SBS_ECONOMY, ROUNDUP.getTitle(), ROUNDUP.getAiSummary());

        assertThat(ArticleService.clusterByEvent(List.of(HAN_1, HAN_2, NAM_2, NAM_1, ROUNDUP, copied)))
                .containsExactly(List.of(HAN_1, HAN_2, ROUNDUP, copied), List.of(NAM_2, NAM_1));
    }

    @Test
    void 세_덩어리로_갈라지면_닮은_덩어리끼리만_한_사건으로_남긴다() {
        Article suit1 = article(31, NewsSource.YONHAP, "가나다라마바사아자차카", "거너더러머버서어저처커");
        Article suit2 = article(32, NewsSource.KHAN, "가나다라마바사아자차카", "거너더러머버서어저처커");
        Article notice1 = article(33, NewsSource.DONGA, "가나다라마고노도로모보", "거너더러머구누두루무부");
        Article notice2 = article(34, NewsSource.CHOSUN_POLITICS, "가나다라마고노도로모보", "거너더러머구누두루무부");
        Article other1 = article(36, NewsSource.YONHAP, "기니디리미비시이지치키", "그느드르므브스으즈츠크");
        Article other2 = article(37, NewsSource.KHAN, "기니디리미비시이지치키", "그느드르므브스으즈츠크");
        Article bridge = article(35, NewsSource.HANI_POLITICS, "제명 소송",
                "거너더러머버서어저처커 거너더러머구누두루무부 그느드르므브스으즈츠크");

        assertThat(ArticleService.clusterByEvent(List.of(suit1, suit2, notice1, notice2, other1, other2, bridge)))
                .containsExactly(List.of(suit1, suit2, notice1, notice2, bridge), List.of(other1, other2));
    }
}
