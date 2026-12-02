package com.example.neeews.article.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EventExplanationTest {

    @Test
    void 형식대로_온_답을_읽는다() {
        EventExplanation result = EventExplanation.parse("""
                왜 중요: 대출 이자가 그대로 유지돼 가계 부담이 당분간 줄지 않는다.
                배경: 한국은행은 물가와 경기를 보고 기준금리를 정한다.
                용어: 기준금리 | 한국은행이 정하는 금리로 다른 금리의 기준이 된다.
                용어: 물가 | 여러 물건과 서비스 값의 평균 수준이다.
                """);

        assertThat(result.whyImportant()).isEqualTo("대출 이자가 그대로 유지돼 가계 부담이 당분간 줄지 않는다.");
        assertThat(result.background()).isEqualTo("한국은행은 물가와 경기를 보고 기준금리를 정한다.");
        assertThat(result.terms()).extracting(EventExplanation.Term::name).containsExactly("기준금리", "물가");
    }

    @Test
    void 마크다운_번호_굵은글씨와_이어진_줄을_처리한다() {
        EventExplanation result = EventExplanation.parse("""
                1. **왜 중요한가:** 수출 기업의 비용이 늘어난다.
                2. **배경 상식:** 관세는 수입품에 붙는 세금이다.
                2024년부터 협상이 이어져 왔다.
                - 용어: "관세" - 수입품에 매기는 세금
                """);

        assertThat(result.whyImportant()).isEqualTo("수출 기업의 비용이 늘어난다.");
        assertThat(result.background()).isEqualTo("관세는 수입품에 붙는 세금이다. 2024년부터 협상이 이어져 왔다.");
        assertThat(result.terms()).containsExactly(new EventExplanation.Term("관세", "수입품에 매기는 세금"));
    }

    @Test
    void 왜_중요나_배경이_없으면_실패로_본다() {
        assertThat(EventExplanation.parse("왜 중요: 중요하다.\n용어: A | 설명")).isNull();
        assertThat(EventExplanation.parse("그냥 요약만 했습니다.")).isNull();
        assertThat(EventExplanation.parse(null)).isNull();
    }

    @Test
    void 핵심_용어_머리_아래_목록을_카드로_읽고_배경에_붙이지_않는다() {
        EventExplanation result = EventExplanation.parse("""
                왜 중요: 가계 대출 부담이 커진다.
                배경: 금리는 돈을 빌리는 값이다.
                핵심 용어:
                - 기준금리(Base Rate) | 한국은행이 정하는 금리
                - 가계부채: 가정이 진 빚
                """);

        assertThat(result.background()).isEqualTo("금리는 돈을 빌리는 값이다.");
        assertThat(result.terms()).containsExactly(
                new EventExplanation.Term("기준금리(Base Rate)", "한국은행이 정하는 금리"),
                new EventExplanation.Term("가계부채", "가정이 진 빚"));
    }

    @Test
    void 용어는_최대_3개까지만_받는다() {
        EventExplanation result = EventExplanation.parse("""
                왜 중요: 가
                배경: 나
                용어: A | 1번 설명
                용어: B | 2번 설명
                용어: C | 3번 설명
                용어: D | 4번 설명
                """);

        assertThat(result.terms()).hasSize(3);
    }
}
