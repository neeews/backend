package com.example.neeews.article.service;

import com.example.neeews.article.domain.Article;
import com.example.neeews.article.domain.HtmlText;
import com.example.neeews.article.dto.response.HighlightResponse;
import com.example.neeews.article.repository.ArticleRepository;
import com.example.neeews.knowledge.service.KnowledgeCardService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

// 오늘의 기사마다 "왜 중요한가"와 "배경 상식"을 붙이고, 설명에 나온 용어를 상식 카드로 모은다.
// 한 건에 요약보다 두세 배 오래 걸려, 첫 화면에 나오는 오늘의 기사에만 만든다.
@Slf4j
@Service
@RequiredArgsConstructor
public class EventExplanationService {

    private static final String PROMPT = """
            너는 시사 상식을 쉽게 풀어 주는 해설가다. 아래 뉴스를 읽고 정확히 다음 형식으로만 한국어로 답해라.
            왜 중요: 이 일이 우리 생활이나 사회에 왜 중요한지 한두 문장
            배경: 이 일을 이해하는 데 필요한 배경 지식 두세 문장
            용어: 뉴스에 나온 핵심 용어 | 중학생도 이해할 수 있는 한 문장 설명
            용어 줄은 1~3개만 쓰고, 형식 밖의 말은 붙이지 마라.

            제목: %s
            요약: %s
            본문: %s
            """;
    // 왜 중요·배경·용어 세 개를 합치면 요약(200토큰)보다 두세 배 길다.
    private static final int MAX_OUTPUT_TOKENS = 600;
    private static final int MAX_BODY_LENGTH = 800;

    private final HighlightService highlightService;
    private final ArticleRepository articleRepository;
    private final OllamaClient ollamaClient;
    private final KnowledgeCardService knowledgeCardService;

    public void explainTodayEvents() {
        List<Long> targets = highlightService.getToday(null).stream()
                .filter(event -> event.getWhyImportant() == null)
                .map(HighlightResponse::getId)
                .toList();
        if (targets.isEmpty()) {
            log.info("[사건 설명] 대상 사건 없음");
            return;
        }

        int done = 0;
        int cards = 0;
        for (Long articleId : targets) {
            Article article = articleRepository.findById(articleId).orElse(null);
            if (article == null || article.hasAiExplanation()) continue;

            EventExplanation explanation = EventExplanation.parse(ollamaClient.generate(buildPrompt(article), MAX_OUTPUT_TOKENS));
            if (explanation == null) {
                log.warn("[사건 설명] 형식에 맞는 답을 받지 못함 id={}", articleId);
                continue;
            }

            if (articleRepository.updateAiExplanation(articleId, explanation.whyImportant(),
                    explanation.background(), LocalDateTime.now()) == 0) continue;
            done++;
            for (EventExplanation.Term term : explanation.terms()) {
                if (knowledgeCardService.saveIfNew(term.name(), term.description(), articleId)) cards++;
            }
        }
        if (done > 0) highlightService.refresh();
        log.info("[사건 설명] {}건 중 {}건 완료, 새 상식 카드 {}개", targets.size(), done, cards);
    }

    private String buildPrompt(Article article) {
        String body = article.getDescription() == null ? ""
                : HtmlText.unescape(article.getDescription().replaceAll("<[^>]*>", "")).strip();
        if (body.length() > MAX_BODY_LENGTH) body = body.substring(0, MAX_BODY_LENGTH);
        String summary = article.getAiSummary() == null ? "" : article.getAiSummary();
        return PROMPT.formatted(article.getTitle(), summary, body);
    }
}
