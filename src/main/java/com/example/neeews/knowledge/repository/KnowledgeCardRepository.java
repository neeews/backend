package com.example.neeews.knowledge.repository;

import com.example.neeews.knowledge.domain.KnowledgeCard;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface KnowledgeCardRepository extends JpaRepository<KnowledgeCard, Long> {

    boolean existsByTerm(String term);

    List<KnowledgeCard> findByOrderByCreatedAtDesc(Pageable pageable);

    List<KnowledgeCard> findByCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDesc(
            LocalDateTime from, LocalDateTime to);

    List<KnowledgeCard> findByCreatedAtLessThanOrderByCreatedAtDesc(LocalDateTime to, Pageable pageable);
}
