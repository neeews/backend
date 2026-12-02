package com.example.neeews.article.controller;

import com.example.neeews.article.dto.response.ArticleDetailResponse;
import com.example.neeews.article.dto.response.ArticleResponse;
import com.example.neeews.article.dto.response.DailySummaryResponse;
import com.example.neeews.article.dto.response.HeadlineSectionResponse;
import com.example.neeews.article.dto.response.StoryResponse;
import com.example.neeews.article.dto.response.WeeklyEventResponse;
import com.example.neeews.article.service.ArticleService;
import com.example.neeews.security.AuthUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import org.springframework.data.domain.Page;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/articles")
@RequiredArgsConstructor
public class ArticleController {

    private final ArticleService articleService;

    @GetMapping
    public ResponseEntity<Map<String, Object>> getArticles(
            @RequestParam(required = false) String category,
            @RequestParam(defaultValue = "latest") String sort,
            @RequestParam(defaultValue = "1") int page,
            Authentication authentication
    ) {
        String email = AuthUtils.resolveEmail(authentication);
        Page<ArticleResponse> result = articleService.getArticlesByCategory(category, sort, page, email);
        return ResponseEntity.ok(Map.of(
                "articles", result.getContent(),
                "total", result.getTotalElements(),
                "page", page
        ));
    }

    @GetMapping("/breaking")
    public ResponseEntity<Map<String, List<ArticleResponse>>> getBreaking(Authentication authentication) {
        String email = AuthUtils.resolveEmail(authentication);
        return ResponseEntity.ok(Map.of("articles", articleService.getBreakingArticles(email)));
    }

    @GetMapping("/latest")
    public ResponseEntity<Map<String, List<ArticleResponse>>> getLatest(Authentication authentication) {
        String email = AuthUtils.resolveEmail(authentication);
        return ResponseEntity.ok(Map.of("articles", articleService.getLatestArticles(email)));
    }

    @GetMapping("/hot")
    public ResponseEntity<Map<String, List<ArticleResponse>>> getHot(Authentication authentication) {
        String email = AuthUtils.resolveEmail(authentication);
        return ResponseEntity.ok(Map.of("articles", articleService.getHotArticles(email)));
    }

    @GetMapping("/headlines")
    public ResponseEntity<Map<String, List<HeadlineSectionResponse>>> getHeadlines(
            Authentication authentication) {
        String email = AuthUtils.resolveEmail(authentication);
        return ResponseEntity.ok(Map.of("sections", articleService.getHeadlines(email)));
    }

    @GetMapping("/today")
    public ResponseEntity<Map<String, List<DailySummaryResponse>>> getDailySummaries() {
        return ResponseEntity.ok(Map.of("articles", articleService.getDailySummaries()));
    }

    @GetMapping("/weekly")
    public ResponseEntity<Map<String, List<WeeklyEventResponse>>> getWeeklyEvents(Authentication authentication) {
        String email = AuthUtils.resolveEmail(authentication);
        return ResponseEntity.ok(Map.of("events", articleService.getWeeklyEvents(email)));
    }

    @GetMapping("/stories")
    public ResponseEntity<Map<String, List<StoryResponse>>> getStories() {
        return ResponseEntity.ok(Map.of("stories", articleService.getStories()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ArticleDetailResponse> getDetail(
            @PathVariable Long id,
            Authentication authentication
    ) {
        String email = AuthUtils.resolveEmail(authentication);
        return ResponseEntity.ok(articleService.getArticleDetail(id, email));
    }

}
