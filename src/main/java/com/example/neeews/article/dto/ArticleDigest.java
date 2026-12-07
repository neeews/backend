package com.example.neeews.article.dto;

import com.example.neeews.rss.domain.NewsSource;

import java.time.LocalDateTime;

// 보도 매체 수를 셀 때만 쓰는 최소 정보. 일주일 치가 1만 건이 넘어 본문 전체를 담은 엔티티로 읽으면 메모리를 크게 쓴다.
public record ArticleDigest(Long id, NewsSource source, String category, String title, String lead,
                            double score, LocalDateTime publishedAt, boolean summarizable, boolean summarized, boolean explained) {
}
