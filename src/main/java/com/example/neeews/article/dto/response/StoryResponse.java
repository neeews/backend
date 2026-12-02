package com.example.neeews.article.dto.response;

import com.example.neeews.article.domain.Article;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// 며칠에 걸쳐 이어진 사건을 날짜별 한 줄로 보여준다. 그날 기사만 보면 앞뒤 맥락을 놓치기 때문이다.
@Getter
@Builder
public class StoryResponse {

    private Long id;
    private String summary;
    private long sourceCount;
    private List<Entry> timeline;

    @Getter
    @Builder
    public static class Entry {
        private LocalDate date;
        private Long articleId;
        private String title;
        private String summary;
    }

    // 묶음은 중요도 점수 높은 순이라, 날짜마다 처음 나온 기사가 그날의 대표다.
    public static StoryResponse of(List<Article> cluster, long sourceCount) {
        Map<LocalDate, Article> perDay = new LinkedHashMap<>();
        for (Article article : cluster) {
            perDay.putIfAbsent(article.getPublishedAt().toLocalDate(), article);
        }
        List<Entry> timeline = perDay.entrySet().stream()
                .sorted(Map.Entry.comparingByKey(Comparator.naturalOrder()))
                .map(e -> Entry.builder()
                        .date(e.getKey())
                        .articleId(e.getValue().getId())
                        .title(e.getValue().getTitle())
                        .summary(e.getValue().getAiSummary())
                        .build())
                .toList();

        Article representative = cluster.get(0);
        return StoryResponse.builder()
                .id(representative.getId())
                .summary(representative.getAiSummary())
                .sourceCount(sourceCount)
                .timeline(timeline)
                .build();
    }
}
