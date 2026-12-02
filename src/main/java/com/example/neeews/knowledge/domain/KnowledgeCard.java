package com.example.neeews.knowledge.domain;

import com.example.neeews.article.domain.PublishedTime;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "knowledge_cards", indexes = {
        @Index(name = "idx_knowledge_card_term", columnList = "term", unique = true),
        @Index(name = "idx_knowledge_card_created_at", columnList = "createdAt")
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Builder
@AllArgsConstructor
public class KnowledgeCard {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String term;

    @Column(nullable = false, length = 500)
    private String explanation;

    // 용어가 처음 나온 기사. 카드에서 원래 사건으로 돌아갈 수 있게 남긴다.
    private Long articleId;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    // 주간 퀴즈가 한국 시간 기준 최근 7일로 카드를 고르므로 생성 시각도 한국 시간으로 남긴다.
    @PrePersist
    void onCreate() {
        this.createdAt = PublishedTime.now();
    }
}
