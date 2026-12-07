package com.example.neeews.article.service;

import com.example.neeews.article.dto.ArticleDigest;
import com.example.neeews.article.service.CoverageRanking.Pick;
import com.example.neeews.rss.domain.NewsSource;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CoverageRankingTest {

    private static final String HACK_LEAD = "LG에너지솔루션이 사이버 공격을 받아 국내외 공장 가동을 멈췄다고 밝혔다.";
    private static final ArticleDigest HACK_1 = article(1, NewsSource.KHAN_ECONOMY, "LG엔솔 사이버공격에 글로벌 생산 중단", HACK_LEAD, 0.80);
    private static final ArticleDigest HACK_2 = article(2, NewsSource.YONHAP_ECONOMY, "LG엔솔, 사이버공격으로 글로벌 생산 중단", HACK_LEAD, 0.81);
    private static final ArticleDigest HACK_3 = article(3, NewsSource.SBS_ECONOMY, "사이버공격 받은 LG엔솔 생산 중단", HACK_LEAD, 0.82);
    private static final ArticleDigest TRIAL = article(4, NewsSource.DONGA_SOCIETY, "과수원서 대마 재배한 일당 검거",
            "경찰이 과수원에서 대마를 기른 혐의로 세 명을 붙잡았다.", 0.95);

    private static ArticleDigest article(long id, NewsSource source, String title, String lead, double score) {
        return new ArticleDigest(id, source, source.getCategory(), title, lead, score, LocalDateTime.of(2026, 12, 7, 10, 0), true, false, false);
    }

    private static List<Long> ids(List<Pick> picks) {
        return picks.stream().map(p -> p.article().id()).toList();
    }

    @Test
    void 점수가_낮아도_여러_매체가_다룬_일이_먼저_나오고_같은_일은_한_번만_나온다() {
        List<Pick> picks = CoverageRanking.of(List.of(TRIAL, HACK_1, HACK_2, HACK_3)).pick(5, 5, 1, c -> true, List.of());

        assertThat(ids(picks)).containsExactly(3L, 4L);
        assertThat(picks.get(0).sourceCount()).isEqualTo(3);
    }

    @Test
    void 같은_매체가_여러_번_쓴_일은_한_매체로_센다() {
        ArticleDigest again = article(5, NewsSource.SBS_SOCIETY, "사이버공격 받은 LG엔솔 생산 중단", HACK_LEAD, 0.70);

        assertThat(CoverageRanking.of(List.of(HACK_3, again)).pick(5, 5, 2, c -> true, List.of())).isEmpty();
    }

    @Test
    void 제목의_상투어만_겹친_다른_일은_같은_일로_세지_않는다() {
        ArticleDigest deepfake = article(11, NewsSource.YONHAP_SOCIETY, "경남지사 딥페이크 의혹 10명 공직선거법 위반 혐의 기소",
                "경남지사 후보 캠프의 영상 제작에 가담한 열 명이 재판에 넘겨졌다.", 0.9);
        ArticleDigest other = article(12, NewsSource.KHAN_SOCIETY, "양양군수 공직선거법 위반 혐의 기소",
                "김정중 군수가 유권자 장례식장에서 조의금을 낸 일로 법정에 선다.", 0.9);

        assertThat(CoverageRanking.of(List.of(deepfake, other)).pick(5, 5, 2, c -> true, List.of())).isEmpty();
    }

    @Test
    void 피드_분야가_어긋난_기사는_그_분야에_올리지_않는다() {
        ArticleDigest misfiled = article(6, NewsSource.ETNEWS, "LG엔솔 사이버공격에 글로벌 생산 중단", HACK_LEAD, 0.99);

        CoverageRanking ranking = CoverageRanking.of(List.of(misfiled, HACK_1, HACK_2, HACK_3));

        assertThat(ranking.pick(5, 5, 1, "IT/과학"::equals, List.of())).isEmpty();
        assertThat(ranking.pick(5, 5, 1, "경제"::equals, List.of())).hasSize(1);
    }

    @Test
    void 이미_보여준_일과_인사_공지는_고르지_않는다() {
        ArticleDigest notice = article(7, NewsSource.CHOSUN_ECONOMY, "[경제계 인사] KT", "KT 임원 인사", 0.6);
        CoverageRanking ranking = CoverageRanking.of(List.of(HACK_1, HACK_2, TRIAL, notice));
        List<Pick> shown = ranking.pick(1, 1, 2, c -> true, List.of());

        assertThat(ids(ranking.pick(5, 5, 1, c -> true, shown))).containsExactly(4L);
    }

    @Test
    void 같은_일을_다룬_기사_중_요약이_준비된_기사를_보여준다() {
        ArticleDigest summarized = new ArticleDigest(8L, NewsSource.HANKYUNG, "경제", "LG엔솔 사이버공격에 글로벌 생산 중단",
                HACK_LEAD, 0.5, LocalDateTime.of(2026, 12, 7, 9, 0), true, true, false);

        assertThat(ids(CoverageRanking.of(List.of(HACK_1, HACK_2, summarized)).pick(1, 1, 2, c -> true, List.of())))
                .containsExactly(8L);
    }

    @Test
    void 본문이_짧아_요약할_수_없는_기사_대신_같은_일을_다룬_다른_기사를_보여준다() {
        ArticleDigest tooShort = new ArticleDigest(9L, NewsSource.HANKYUNG, "경제", "LG엔솔 사이버공격에 글로벌 생산 중단",
                HACK_LEAD, 0.99, LocalDateTime.of(2026, 12, 7, 9, 0), false, false, false);

        assertThat(ids(CoverageRanking.of(List.of(tooShort, HACK_1)).pick(1, 1, 2, c -> true, List.of())))
                .containsExactly(1L);
    }

    @Test
    void 두_가지_일을_함께_다룬_기사는_한_번만_보여준다() {
        ArticleDigest first = article(21, NewsSource.YONHAP_ECONOMY, "가나다라마바사아", "거너더러머버서어", 0.9);
        ArticleDigest second = article(22, NewsSource.KHAN_ECONOMY, "자차카타파하고노", "저처커터퍼허구누", 0.8);
        ArticleDigest both = new ArticleDigest(23L, NewsSource.HANKYUNG, "경제", "가나다라마 자차카타파", "거너더러머버서어 저처커터퍼허구누",
                0.5, LocalDateTime.of(2026, 12, 7, 9, 0), true, true, false);
        CoverageRanking ranking = CoverageRanking.of(List.of(first, second, both));
        List<Pick> today = ranking.pick(1, 5, 1, c -> true, List.of());

        assertThat(ids(today)).containsExactly(23L);
        assertThat(ids(ranking.pick(5, 5, 1, c -> true, today))).doesNotContain(23L);
    }

    @Test
    void 인사청문회_기사는_인사_공지로_보지_않는다() {
        ArticleDigest hearing = article(24, NewsSource.KHAN_POLITICS, "[인사청문회] 장관 후보자 재산 공방", "국회에서 청문회가 열렸다.", 0.9);

        assertThat(ids(CoverageRanking.of(List.of(hearing)).pick(5, 5, 1, c -> true, List.of()))).containsExactly(24L);
    }

    @Test
    void 요약이_준비된_기사가_여럿이면_최신_기사를_보여준다() {
        ArticleDigest older = new ArticleDigest(31L, NewsSource.HANKYUNG, "경제", "LG엔솔 사이버공격에 글로벌 생산 중단",
                HACK_LEAD, 0.9, LocalDateTime.of(2026, 12, 6, 9, 0), true, true, false);
        ArticleDigest newer = new ArticleDigest(32L, NewsSource.KHAN_ECONOMY, "경제", "LG엔솔 사이버공격에 글로벌 생산 중단",
                HACK_LEAD, 0.5, LocalDateTime.of(2026, 12, 7, 9, 0), true, true, false);

        assertThat(ids(CoverageRanking.of(List.of(older, newer)).pick(1, 1, 2, c -> true, List.of()))).containsExactly(32L);
    }
}
