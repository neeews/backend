package com.example.neeews.knowledge.service;

import com.example.neeews.knowledge.domain.KnowledgeCard;
import com.example.neeews.knowledge.dto.response.KnowledgeCardResponse;
import com.example.neeews.knowledge.repository.KnowledgeCardRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeCardService {

    private static final int MAX_TERM_LENGTH = 30;
    private static final int MIN_EXPLANATION_LENGTH = 5;
    private static final int MAX_EXPLANATION_LENGTH = 500;
    private static final int RECENT_CARD_COUNT = 30;

    private final KnowledgeCardRepository knowledgeCardRepository;

    // 같은 용어는 처음 설명만 남긴다. 사건마다 다시 만들면 카드 목록이 같은 용어로 채워진다.
    @Transactional
    public boolean saveIfNew(String term, String explanation, Long articleId) {
        if (term == null || explanation == null) return false;
        String cleanTerm = term.strip().replaceAll("\\s+", " ");
        String cleanExplanation = explanation.strip();
        if (cleanTerm.isEmpty() || cleanTerm.length() > MAX_TERM_LENGTH) return false;
        if (cleanExplanation.length() < MIN_EXPLANATION_LENGTH) return false;
        if (knowledgeCardRepository.existsByTerm(cleanTerm)) return false;

        knowledgeCardRepository.save(KnowledgeCard.builder()
                .term(cleanTerm)
                .explanation(cleanExplanation.length() > MAX_EXPLANATION_LENGTH
                        ? cleanExplanation.substring(0, MAX_EXPLANATION_LENGTH) : cleanExplanation)
                .articleId(articleId)
                .build());
        return true;
    }

    @Transactional(readOnly = true)
    public List<KnowledgeCardResponse> getRecentCards() {
        return knowledgeCardRepository.findByOrderByCreatedAtDesc(PageRequest.of(0, RECENT_CARD_COUNT)).stream()
                .map(KnowledgeCardResponse::from)
                .toList();
    }
}
