package com.example.neeews.knowledge.dto.response;

import com.example.neeews.knowledge.domain.KnowledgeCard;
import lombok.Builder;
import lombok.Getter;

import java.util.List;

// 개인용 복습 퀴즈라 정답을 숨길 이유가 없다. 정답 번호를 함께 내려 화면에서 바로 채점한다.
@Getter
@Builder
public class QuizQuestionResponse {

    private static final String QUESTION = "다음 설명에 해당하는 용어는?";

    private Long cardId;
    private String question;
    private String description;
    private List<String> options;
    private int answerIndex;
    private Long articleId;

    public static QuizQuestionResponse of(KnowledgeCard card, String maskedDescription, List<String> options) {
        return QuizQuestionResponse.builder()
                .cardId(card.getId())
                .question(QUESTION)
                .description(maskedDescription)
                .options(options)
                .answerIndex(options.indexOf(card.getTerm()))
                .articleId(card.getArticleId())
                .build();
    }
}
