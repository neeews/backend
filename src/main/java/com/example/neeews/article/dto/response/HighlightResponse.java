package com.example.neeews.article.dto.response;

import com.example.neeews.article.domain.Article;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;

// 요약은 30분마다 배치가 채우므로 막 올라온 기사는 summary가 null일 수 있다. 그때도 보여줄 수 있게 제목을 함께 내린다.
@Getter
@Builder(toBuilder = true)
public class HighlightResponse {

    private Long id;
    private String title;
    private String summary;
    private String whyImportant;
    private String background;
    private String category;
    private String source;
    private LocalDateTime publishedAt;
    private int sourceCount;
    private boolean isRead;

    public static HighlightResponse of(Article article, int sourceCount) {
        return HighlightResponse.builder()
                .id(article.getId())
                .title(article.getTitle())
                .summary(article.getAiSummary())
                .whyImportant(article.getAiWhyImportant())
                .background(article.getAiBackground())
                .category(article.getCategory())
                .source(article.getSource().getDisplayName())
                .publishedAt(article.getPublishedAt())
                .sourceCount(sourceCount)
                .build();
    }

    public HighlightResponse withRead(boolean isRead) {
        return toBuilder().isRead(isRead).build();
    }
}
