package com.example.neeews.knowledge.service;

import com.example.neeews.knowledge.domain.KnowledgeCard;
import com.example.neeews.knowledge.dto.response.QuizQuestionResponse;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class WeeklyQuizServiceTest {

    private static KnowledgeCard card(long id, String term, String explanation) {
        return KnowledgeCard.builder().id(id).term(term).explanation(explanation).build();
    }

    private static final List<KnowledgeCard> CARDS = IntStream.rangeClosed(1, 8)
            .mapToObj(i -> card(i, "용어" + i, "용어" + i + "는 " + i + "번째 설명이다."))
            .toList();

    @Test
    void 최대_5문제를_4지선다로_만들고_정답_번호가_맞다() {
        List<QuizQuestionResponse> questions = WeeklyQuizService.buildQuestions(CARDS, CARDS, 42);

        assertThat(questions).hasSize(5);
        for (QuizQuestionResponse q : questions) {
            assertThat(q.getOptions()).hasSize(4).doesNotHaveDuplicates();
            String answer = CARDS.stream().filter(c -> c.getId().equals(q.getCardId())).findFirst().orElseThrow().getTerm();
            assertThat(q.getOptions().get(q.getAnswerIndex())).isEqualTo(answer);
            assertThat(q.getDescription()).doesNotContain(answer).contains("○○");
        }
    }

    @Test
    void 같은_날에는_같은_문제가_나온다() {
        List<QuizQuestionResponse> first = WeeklyQuizService.buildQuestions(CARDS, CARDS, 7);
        List<QuizQuestionResponse> second = WeeklyQuizService.buildQuestions(CARDS, CARDS, 7);

        assertThat(first).extracting(QuizQuestionResponse::getCardId)
                .containsExactlyElementsOf(second.stream().map(QuizQuestionResponse::getCardId).toList());
    }

    @Test
    void 오답_보기가_3개_안_되면_문제를_만들지_않는다() {
        List<KnowledgeCard> few = CARDS.subList(0, 3);

        assertThat(WeeklyQuizService.buildQuestions(few, few, 1)).isEmpty();
    }

    @Test
    void 띄어쓰기만_다른_용어는_오답_보기로_쓰지_않고_설명에서도_가린다() {
        List<KnowledgeCard> cards = List.of(
                card(1, "기준금리", "기준 금리는 한국은행이 정한다."),
                card(2, "기준 금리", "중복 카드"),
                card(3, "환율", "두 나라 돈의 교환 비율"),
                card(4, "물가", "물건값의 평균"),
                card(5, "관세", "수입품에 붙는 세금"));

        QuizQuestionResponse question = WeeklyQuizService.buildQuestions(List.of(cards.get(0)), cards, 3).get(0);

        assertThat(question.getOptions()).containsExactlyInAnyOrder("기준금리", "환율", "물가", "관세");
        assertThat(question.getDescription()).isEqualTo("○○는 한국은행이 정한다.");
    }

    @Test
    void 영문_용어는_대소문자와_상관없이_가린다() {
        assertThat(WeeklyQuizService.mask("gdp는 국내총생산(GDP)이다.", "GDP")).isEqualTo("○○는 국내총생산(○○)이다.");
    }
}
