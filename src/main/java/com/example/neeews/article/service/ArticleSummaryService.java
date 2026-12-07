package com.example.neeews.article.service;

import com.example.neeews.article.domain.Article;
import com.example.neeews.article.domain.HtmlText;
import com.example.neeews.article.repository.ArticleRepository;
import com.example.neeews.rss.service.RssFetchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ArticleSummaryService {

    private static final String PROMPT = """
            다음 뉴스 기사를 한국어 한두 문장으로 요약해라. \
            무슨 일이 있었는지만 담고, 요약문 외에 다른 말은 붙이지 마라.

            기사:
            """;

    // 요약할 만한 최소 분량. RSS description만 있는 기사는 평균 79자라 이 아래는 요약해도 원문보다 길어진다.
    static final int MIN_BODY_LENGTH = 300;

    private final ArticleRepository articleRepository;
    private final RssFetchService rssFetchService;
    private final OllamaClient ollamaClient;
    private final HighlightService highlightService;

    @Value("${app.summary.batch-size}")
    private int batchSize;

    @Value("${app.summary.max-input-length}")
    private int maxInputLength;

    public void summarizeBatch() {
        highlightService.refresh();
        List<Article> candidates = highlightService.getUnsummarizedIds().stream()
                .limit(batchSize)
                .flatMap(id -> articleRepository.findById(id).stream())
                .toList();
        if (candidates.isEmpty()) {
            log.info("[요약] 대상 기사 없음");
            return;
        }

        int done = 0;
        for (Article article : candidates) {
            String body = resolveBody(article);
            if (body == null) {
                log.warn("[요약] 본문 확보 실패 id={} source={}", article.getId(), article.getSource());
                continue;
            }

            String summary = ollamaClient.generate(PROMPT + truncate(body));
            if (summary == null) continue;

            applySummary(article.getId(), body, summary);
            done++;
        }
        if (done > 0) highlightService.refresh();
        log.info("[요약] {}건 중 {}건 완료", candidates.size(), done);
    }

    private String resolveBody(Article article) {
        String existing = stripHtml(article.getDescription());
        if (article.isContentCrawled() && isLongEnough(existing)) return existing;

        String crawled = stripHtml(
                rssFetchService.crawlArticleContent(article.getLink(), article.getSource().getDisplayName()));
        if (isLongEnough(crawled)) return crawled;

        return isLongEnough(existing) ? existing : null;
    }

    private boolean isLongEnough(String text) {
        return text != null && text.length() >= MIN_BODY_LENGTH;
    }

    private String stripHtml(String text) {
        if (text == null) return null;
        return HtmlText.unescape(text.replaceAll("<[^>]*>", "")).trim();
    }

    private String truncate(String body) {
        return body.length() > maxInputLength ? body.substring(0, maxInputLength) : body;
    }

    // 요약 1건에 10초 이상 걸려 배치 전체를 한 트랜잭션으로 묶지 않는다.
    // save()가 자체 트랜잭션으로 건별 커밋하므로 여기에 @Transactional을 걸지 않는다.
    private void applySummary(Long articleId, String body, String summary) {
        articleRepository.findById(articleId).ifPresent(article -> {
            if (!article.isContentCrawled()) article.updateDescription(body);
            article.updateAiSummary(summary);
            articleRepository.save(article);
        });
    }
}
