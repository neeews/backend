package com.example.neeews.knowledge.controller;

import com.example.neeews.knowledge.dto.response.KnowledgeCardResponse;
import com.example.neeews.knowledge.service.KnowledgeCardService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/cards")
@RequiredArgsConstructor
public class KnowledgeCardController {

    private final KnowledgeCardService knowledgeCardService;

    @GetMapping
    public ResponseEntity<Map<String, List<KnowledgeCardResponse>>> getRecentCards() {
        return ResponseEntity.ok(Map.of("cards", knowledgeCardService.getRecentCards()));
    }
}
