package com.example.neeews.article.scheduler;

import com.example.neeews.article.service.ArticleSummaryService;
import com.example.neeews.article.service.EventExplanationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.summary.enabled", havingValue = "true")
public class ArticleSummaryScheduler {

    private final ArticleSummaryService articleSummaryService;
    private final EventExplanationService eventExplanationService;

    // 중요도 판정(매시 5분·35분, 1~2분 걸림)이 끝난 뒤에 돌아, 새로 오른 기사가 30분 안에 요약·설명까지 갖춘다.
    // 설명은 요약을 함께 읽으므로 요약이 끝난 직후 이어서 만든다.
    @Scheduled(cron = "0 10/30 * * * *")
    public void summarizeAndExplain() {
        try {
            articleSummaryService.summarizeBatch();
        } catch (Exception e) {
            log.error("[요약] 배치 실행 실패", e);
        }
        try {
            eventExplanationService.explainTodayEvents();
        } catch (Exception e) {
            log.error("[사건 설명] 배치 실행 실패", e);
        }
    }
}
