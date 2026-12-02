package com.example.neeews.knowledge.dto.response;

import com.example.neeews.knowledge.domain.KnowledgeCard;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;

@Getter
@Builder
public class KnowledgeCardResponse {

    private Long id;
    private String term;
    private String explanation;
    private Long articleId;
    private LocalDateTime createdAt;

    public static KnowledgeCardResponse from(KnowledgeCard card) {
        return KnowledgeCardResponse.builder()
                .id(card.getId())
                .term(card.getTerm())
                .explanation(card.getExplanation())
                .articleId(card.getArticleId())
                .createdAt(card.getCreatedAt())
                .build();
    }
}
