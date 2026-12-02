package com.example.neeews.article.dto.response;

import com.example.neeews.article.domain.Article;
import lombok.Builder;
import lombok.Getter;

import java.util.List;

// 오늘의 뉴스는 기사 카드 목록이 아니라 요약문을 이어 읽는 화면이다. 제목·이미지·출처를 함께 내리면
// 화면이 카드로 그려지므로, 읽을 글(요약·왜 중요·배경)과 눌렀을 때 갈 곳(id)만 남긴다.
@Getter
@Builder
public class DailySummaryResponse {

    private Long id;
    private String summary;
    private String whyImportant;
    private String background;
    private long sourceCount;

    // 묶음은 중요도 점수 높은 순이라 첫 기사가 대표다. 새 기사가 들어와 대표가 바뀌어도 설명이 사라지지 않도록,
    // 설명은 묶음 안에서 설명이 달린 첫 기사에서 가져온다.
    public static DailySummaryResponse of(List<Article> cluster, long sourceCount) {
        Article representative = cluster.get(0);
        Article explained = cluster.stream().filter(Article::hasAiExplanation).findFirst().orElse(null);
        return DailySummaryResponse.builder()
                .id(representative.getId())
                .summary(representative.getAiSummary())
                .whyImportant(explained != null ? explained.getAiWhyImportant() : null)
                .background(explained != null ? explained.getAiBackground() : null)
                .sourceCount(sourceCount)
                .build();
    }
}
