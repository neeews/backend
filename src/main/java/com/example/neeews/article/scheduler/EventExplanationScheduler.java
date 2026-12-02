package com.example.neeews.article.scheduler;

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
public class EventExplanationScheduler {

    private final EventExplanationService eventExplanationService;

    // 매시 10분 요약 배치가 끝난 뒤에 돌아야 새로 요약된 사건까지 설명이 붙는다.
    @Scheduled(cron = "0 25 * * * *")
    public void explain() {
        try {
            eventExplanationService.explainTodayEvents();
        } catch (Exception e) {
            log.error("[사건 설명] 배치 실행 실패", e);
        }
    }
}
