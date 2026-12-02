package com.example.neeews.article.repository;

import com.example.neeews.article.domain.Article;
import com.example.neeews.article.domain.Importance;
import com.example.neeews.rss.domain.NewsSource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

public interface ArticleRepository extends JpaRepository<Article, Long> {

    boolean existsByLink(String link);

    java.util.Optional<Article> findByLink(String link);

    Page<Article> findBySource(NewsSource source, Pageable pageable);

    List<Article> findTop10ByOrderByPublishedAtDesc();

    List<Article> findByFetchedAtGreaterThanEqualAndFetchedAtLessThan(LocalDateTime from, LocalDateTime to);

    List<Article> findTop5ByOrderByPublishedAtDesc();

    // 아직 판정 전인 기사는 점수가 NULL이라 DESC 정렬에서 맨 뒤로 간다.
    List<Article> findByCategoryAndPublishedAtAfterOrderByAiImportanceScoreDescPublishedAtDesc(
            String category, LocalDateTime after, Pageable pageable);

    List<Article> findTop6ByAiImportanceAndPublishedAtAfterOrderByPublishedAtDesc(
            Importance aiImportance, LocalDateTime after);

    List<Article> findTop6ByAiImportanceIsNullAndPublishedAtAfterOrderByPublishedAtDesc(LocalDateTime after);

    List<Article> findTop5ByCategoryAndIdNotOrderByPublishedAtDesc(String category, Long id);

    // 핫이슈는 급상승 주제 안에서도 muni가 HIGH로 본 기사만 올린다.
    // 주제 키워드는 전체 기사에서 뽑히므로, 중요도를 안 보면 같은 단어를 쓴 지자체·기업 홍보물이 그대로 올라온다.
    @Query("SELECT a FROM Article a WHERE a.publishedAt >= :since " +
                  "AND a.aiImportance = com.example.neeews.article.domain.Importance.HIGH AND " +
                  "(LOWER(a.title) LIKE LOWER(CONCAT('%', :word, '%')) OR LOWER(a.description) LIKE LOWER(CONCAT('%', :word, '%'))) " +
                  "ORDER BY a.publishedAt DESC")
    List<Article> findTopByTopicSince(@Param("word") String word, @Param("since") LocalDateTime since, Pageable pageable);

    @Query("SELECT a FROM Article a WHERE (:category IS NULL OR a.category = :category)")
    Page<Article> findByCategoryOptional(@Param("category") String category, Pageable pageable);

    // 인기 정렬 1순위는 muni가 매긴 중요도 점수(0~1). 판정 전 기사는 0.5(중립)로 봐서 HIGH 아래, LOW 위에 놓는다.
    // 기존 HN 점수 (조회수+1)/(경과일수+1)^2.0은 로그로 눌러 보조 점수로만 얹고 0.15로 상한을 둔다 —
    // 조회수가 아무리 많아도 중요도 점수 차이(0.15 이상)를 뒤집지 못하게 하려는 것.
    // 최근 :since 이후 기사만 후보로 삼아, 초기 저트래픽 구간에 조회수가 몰린 오래된 기사가 상단을 점유하지 않게 한다.
    // published_at은 한국 시간이라 DB의 NOW()(UTC)와 빼면 9시간 어긋난다. 기준 시각은 호출 쪽에서 같은 시간대로 넘긴다.
    // GREATEST(..., 0): 발행시각이 기준 시각보다 미래로 들어온 기사가 있어도 나이가 음수가 되지 않게 0으로 클램프
    @Query(value = "SELECT * FROM articles a WHERE (:category IS NULL OR a.category = :category) " +
                  "AND a.published_at >= :since " +
                  "ORDER BY COALESCE(a.ai_importance_score, 0.5) + LEAST(LOG10(" +
                  "(a.view_count + 1) / POW(GREATEST(TIMESTAMPDIFF(HOUR, a.published_at, :now), 0) / 24.0 + 1, 2.0) + 1" +
                  ") * 0.05, 0.15) DESC, a.published_at DESC",
           countQuery = "SELECT COUNT(*) FROM articles a WHERE (:category IS NULL OR a.category = :category) AND a.published_at >= :since",
           nativeQuery = true)
    Page<Article> findByCategoryOrderByPopularity(@Param("category") String category, @Param("since") LocalDateTime since,
                                                  @Param("now") LocalDateTime now, Pageable pageable);

    @Query(value = "SELECT a FROM Article a WHERE " +
                  "LOWER(a.title) LIKE LOWER(CONCAT('%', :q, '%')) OR " +
                  "LOWER(a.description) LIKE LOWER(CONCAT('%', :q, '%')) " +
                  "ORDER BY CASE WHEN LOWER(a.title) LIKE LOWER(CONCAT('%', :q, '%')) THEN 0 ELSE 1 END, a.publishedAt DESC",
           countQuery = "SELECT COUNT(a) FROM Article a WHERE " +
                        "LOWER(a.title) LIKE LOWER(CONCAT('%', :q, '%')) OR " +
                        "LOWER(a.description) LIKE LOWER(CONCAT('%', :q, '%'))")
    Page<Article> searchByKeyword(@Param("q") String q, Pageable pageable);

    @Query(value = "SELECT a FROM Article a WHERE " +
                  "(LOWER(a.title) LIKE LOWER(CONCAT('%', :q, '%')) OR LOWER(a.description) LIKE LOWER(CONCAT('%', :q, '%'))) " +
                  "AND a.source IN :sources " +
                  "ORDER BY CASE WHEN LOWER(a.title) LIKE LOWER(CONCAT('%', :q, '%')) THEN 0 ELSE 1 END, a.publishedAt DESC",
           countQuery = "SELECT COUNT(a) FROM Article a WHERE " +
                        "(LOWER(a.title) LIKE LOWER(CONCAT('%', :q, '%')) OR LOWER(a.description) LIKE LOWER(CONCAT('%', :q, '%'))) " +
                        "AND a.source IN :sources")
    Page<Article> searchByKeywordAndSources(@Param("q") String q, @Param("sources") List<NewsSource> sources, Pageable pageable);

    @Query(value = "SELECT a FROM Article a WHERE " +
                  "(LOWER(a.title) LIKE LOWER(CONCAT('%', :q, '%')) OR LOWER(a.description) LIKE LOWER(CONCAT('%', :q, '%'))) " +
                  "AND a.category IN :categories " +
                  "ORDER BY CASE WHEN LOWER(a.title) LIKE LOWER(CONCAT('%', :q, '%')) THEN 0 ELSE 1 END, a.publishedAt DESC",
           countQuery = "SELECT COUNT(a) FROM Article a WHERE " +
                        "(LOWER(a.title) LIKE LOWER(CONCAT('%', :q, '%')) OR LOWER(a.description) LIKE LOWER(CONCAT('%', :q, '%'))) " +
                        "AND a.category IN :categories")
    Page<Article> searchByKeywordAndCategories(@Param("q") String q, @Param("categories") List<String> categories, Pageable pageable);

    @Query(value = "SELECT a FROM Article a WHERE " +
                  "(LOWER(a.title) LIKE LOWER(CONCAT('%', :q, '%')) OR LOWER(a.description) LIKE LOWER(CONCAT('%', :q, '%'))) " +
                  "AND a.source IN :sources AND a.category IN :categories " +
                  "ORDER BY CASE WHEN LOWER(a.title) LIKE LOWER(CONCAT('%', :q, '%')) THEN 0 ELSE 1 END, a.publishedAt DESC",
           countQuery = "SELECT COUNT(a) FROM Article a WHERE " +
                        "(LOWER(a.title) LIKE LOWER(CONCAT('%', :q, '%')) OR LOWER(a.description) LIKE LOWER(CONCAT('%', :q, '%'))) " +
                        "AND a.source IN :sources AND a.category IN :categories")
    Page<Article> searchByKeywordAndSourcesAndCategories(@Param("q") String q, @Param("sources") List<NewsSource> sources, @Param("categories") List<String> categories, Pageable pageable);

    // MATCH ... AGAINST는 JPQL로 표현할 수 없어 native를 쓴다. 인덱스는 migrations/20261001_article_fulltext_ngram.sql.
    // 필터가 없을 땐 anyXxx=true로 조건을 끄고, IN이 빈 목록이 되지 않게 호출 쪽에서 자리표시 값을 채운다.
    @Query(value = "SELECT a.* FROM articles a " +
                  "WHERE MATCH(a.title, a.description) AGAINST (:phrase IN BOOLEAN MODE) " +
                  "AND (:anyCategory = TRUE OR a.category IN (:categories)) " +
                  "AND (:anySource = TRUE OR a.source IN (:sources)) " +
                  "ORDER BY CASE WHEN LOWER(a.title) LIKE LOWER(CONCAT('%', :q, '%')) THEN 0 ELSE 1 END, a.published_at DESC",
           nativeQuery = true)
    List<Article> searchFulltext(@Param("phrase") String phrase, @Param("q") String q,
                                 @Param("anyCategory") boolean anyCategory, @Param("categories") List<String> categories,
                                 @Param("anySource") boolean anySource, @Param("sources") List<String> sources,
                                 Pageable pageable);

    // 필터 없는 건수는 인덱스만으로 세어져 본 테이블을 읽지 않는다.
    @Query(value = "SELECT COUNT(*) FROM articles a WHERE MATCH(a.title, a.description) AGAINST (:phrase IN BOOLEAN MODE)",
           nativeQuery = true)
    long countFulltext(@Param("phrase") String phrase);

    @Query(value = "SELECT COUNT(*) FROM articles a " +
                  "WHERE MATCH(a.title, a.description) AGAINST (:phrase IN BOOLEAN MODE) " +
                  "AND (:anyCategory = TRUE OR a.category IN (:categories)) " +
                  "AND (:anySource = TRUE OR a.source IN (:sources))",
           nativeQuery = true)
    long countFulltext(@Param("phrase") String phrase,
                       @Param("anyCategory") boolean anyCategory, @Param("categories") List<String> categories,
                       @Param("anySource") boolean anySource, @Param("sources") List<String> sources);

    // 흔한 검색어용: FULLTEXT 결과를 전부 정렬하는 대신 최신순 인덱스를 따라가며 앞쪽 몇 건만 찾는다.
    @Query("SELECT a FROM Article a WHERE " +
           "(LOWER(a.title) LIKE LOWER(CONCAT('%', :q, '%')) OR LOWER(a.description) LIKE LOWER(CONCAT('%', :q, '%'))) " +
           "AND (:anyCategory = TRUE OR a.category IN :categories) " +
           "AND (:anySource = TRUE OR a.source IN :sources) " +
           "ORDER BY a.publishedAt DESC")
    List<Article> searchNewestFirst(@Param("q") String q,
                                    @Param("anyCategory") boolean anyCategory, @Param("categories") List<String> categories,
                                    @Param("anySource") boolean anySource, @Param("sources") List<NewsSource> sources,
                                    Pageable pageable);

    // 엔티티로 viewCount++ 하면 동시 조회가 서로의 증가분을 덮어써 인기 기사일수록 조회수가 유실된다.
    @Modifying
    @Transactional
    @Query("UPDATE Article a SET a.viewCount = a.viewCount + 1, a.lastViewedAt = :now WHERE a.id = :id")
    void recordView(@Param("id") Long id, @Param("now") LocalDateTime now);

    // 설명 생성은 LLM 응답을 수십 초 기다린다. 미리 읽은 엔티티를 save하면 그사이 바뀐 조회수·이미지 캐시를 옛 값으로 덮으므로 세 컬럼만 바꾼다.
    @Modifying
    @Transactional
    @Query("UPDATE Article a SET a.aiWhyImportant = :whyImportant, a.aiBackground = :background, a.aiExplainedAt = :now " +
           "WHERE a.id = :id AND a.aiWhyImportant IS NULL")
    int updateAiExplanation(@Param("id") Long id, @Param("whyImportant") String whyImportant,
                            @Param("background") String background, @Param("now") LocalDateTime now);

    @Query("SELECT a FROM Article a WHERE a.cachedImagePath IS NOT NULL AND a.lastViewedAt < :threshold")
    List<Article> findExpiredCachedImages(@Param("threshold") LocalDateTime threshold);

    @Query("SELECT a.category, COUNT(a) FROM Article a GROUP BY a.category ORDER BY COUNT(a) DESC")
    List<Object[]> findCategoryStats();

    List<Article> findByTitleContaining(String keyword);

    // 오늘의 뉴스는 요약문 자체가 본문이라 요약이 달린 기사만 후보다.
    // HIGH 컷(0.5)은 하루 1,500건이 넘어 요약 배치가 따라잡지 못한다. 그래서 노출 기준은
    // HIGH 여부가 아니라 app.summary.min-score로 따로 잡은 더 높은 점수 컷을 쓴다.
    @Query("SELECT a FROM Article a WHERE a.publishedAt >= :from " +
           "AND a.aiSummary IS NOT NULL " +
           "AND a.aiImportanceScore >= :minScore " +
           "ORDER BY a.aiImportanceScore DESC, a.publishedAt DESC")
    List<Article> findSummarizedImportantSince(@Param("from") LocalDateTime from,
                                               @Param("minScore") double minScore);

    // 본문이 짧은 기사를 걸러내지 않으면 배치가 멈춘다. 요약에 실패한 기사는 aiSummary가 NULL로 남고,
    // 점수가 최상위면 다음 시간에도 정렬 맨 앞에 다시 뽑혀 자리를 영구 점거한다(실제로 7건이 8칸 중 7칸을 막고 있었다).
    // 중요도 판정이 이미 원문 크롤링을 시도해 본문을 저장하므로, 그러고도 짧으면 크롤링해도 안 나오는 기사다.
    @Query("SELECT a FROM Article a WHERE a.publishedAt >= :from " +
           "AND a.aiSummary IS NULL " +
           "AND a.aiImportanceScore >= :minScore " +
           "AND LENGTH(a.description) >= :minBodyLength " +
           "ORDER BY a.aiImportanceScore DESC, a.publishedAt DESC")
    List<Article> findUnsummarizedImportant(@Param("from") LocalDateTime from,
                                            @Param("minScore") double minScore,
                                            @Param("minBodyLength") int minBodyLength,
                                            Pageable pageable);

    // 아직 아무도 라벨을 안 매긴 기사 — AI 자동 라벨링 대상 조회용
    @Query("SELECT a FROM Article a WHERE NOT EXISTS " +
           "(SELECT 1 FROM ArticleImportanceLabel l WHERE l.article = a) " +
           "ORDER BY a.publishedAt DESC")
    List<Article> findUnlabeled(Pageable pageable);

    // 특정 라벨러가 그 회차에 아직 안 매긴 기사. 다른 사람/AI가 매겼는지는 따지지 않는다.
    @Query("SELECT a FROM Article a WHERE NOT EXISTS " +
           "(SELECT 1 FROM ArticleImportanceLabel l WHERE l.article = a " +
           " AND l.labeledBy = :labeledBy AND l.round = :round) " +
           "ORDER BY a.publishedAt DESC")
    List<Article> findUnlabeledBy(@Param("labeledBy") String labeledBy,
                                  @Param("round") int round,
                                  Pageable pageable);

    // 위와 같되 AI가 이미 매긴 기사만 — 시드 라벨이 사람 판단과 얼마나 맞는지 재는 대조군
    @Query("SELECT a FROM Article a WHERE NOT EXISTS " +
           "(SELECT 1 FROM ArticleImportanceLabel l WHERE l.article = a " +
           " AND l.labeledBy = :labeledBy AND l.round = :round) " +
           "AND EXISTS (SELECT 1 FROM ArticleImportanceLabel s WHERE s.article = a " +
           "            AND s.origin = com.example.neeews.article.domain.LabelOrigin.AI) " +
           "ORDER BY a.publishedAt DESC")
    List<Article> findUnlabeledByWithAiLabel(@Param("labeledBy") String labeledBy,
                                             @Param("round") int round,
                                             Pageable pageable);

    // 위와 같되 AI가 손대지 않은 기사만 — 오염 없는 정답지를 만들 때
    @Query("SELECT a FROM Article a WHERE NOT EXISTS " +
           "(SELECT 1 FROM ArticleImportanceLabel l WHERE l.article = a " +
           " AND l.labeledBy = :labeledBy AND l.round = :round) " +
           "AND NOT EXISTS (SELECT 1 FROM ArticleImportanceLabel s WHERE s.article = a " +
           "                AND s.origin = com.example.neeews.article.domain.LabelOrigin.AI) " +
           "ORDER BY a.publishedAt DESC")
    List<Article> findUnlabeledByWithoutAiLabel(@Param("labeledBy") String labeledBy,
                                                @Param("round") int round,
                                                Pageable pageable);

    // 한 기사에 라벨이 여러 건(AI·사람) 달릴 수 있으므로 DISTINCT 로 중복 행을 막는다
    @Query("SELECT DISTINCT a FROM Article a JOIN ArticleImportanceLabel l ON l.article = a " +
           "WHERE l.label = :label ORDER BY a.publishedAt DESC")
    Page<Article> findByLabel(@Param("label") Importance label, Pageable pageable);

    @Query("SELECT a FROM Article a WHERE a.aiImportance IS NULL AND a.publishedAt >= :from " +
           "AND a.category IS NOT NULL ORDER BY a.publishedAt DESC")
    List<Article> findUnjudged(@Param("from") LocalDateTime from, Pageable pageable);

    @Query("SELECT DISTINCT a.category FROM Article a " +
           "WHERE a.aiImportance = com.example.neeews.article.domain.Importance.HIGH " +
           "AND a.publishedAt >= :from AND a.category IS NOT NULL")
    List<String> findHeadlineCategories(@Param("from") LocalDateTime from);

    @Query("SELECT a FROM Article a WHERE a.category = :category AND a.publishedAt >= :from " +
           "AND a.aiImportance = com.example.neeews.article.domain.Importance.HIGH " +
           "ORDER BY a.aiImportanceScore DESC, a.publishedAt DESC")
    List<Article> findHeadlines(@Param("category") String category,
                                @Param("from") LocalDateTime from,
                                Pageable pageable);

    long countByAiImportanceIsNullAndPublishedAtAfter(LocalDateTime from);

    long countByFetchedAtAfter(LocalDateTime from);

    long countByAiSummarizedAtAfter(LocalDateTime from);

    @Query("SELECT MAX(a.fetchedAt) FROM Article a")
    LocalDateTime findLastFetchedAt();

    @Query("SELECT MAX(a.aiImportanceAt) FROM Article a")
    LocalDateTime findLastImportanceJudgedAt();

    @Query("SELECT MAX(a.aiSummarizedAt) FROM Article a")
    LocalDateTime findLastSummarizedAt();

    // 요약 배치가 실제로 집어갈 수 있는 밀린 건수. 조건을 findUnsummarizedImportant와 맞춰야
    // "밀렸다"는 수치가 배치의 실제 대상과 어긋나지 않는다.
    @Query("SELECT COUNT(a) FROM Article a WHERE a.publishedAt >= :from " +
           "AND a.aiSummary IS NULL " +
           "AND a.aiImportanceScore >= :minScore " +
           "AND LENGTH(a.description) >= :minBodyLength")
    long countSummaryBacklog(@Param("from") LocalDateTime from,
                             @Param("minScore") double minScore,
                             @Param("minBodyLength") int minBodyLength);

    @Query("SELECT COUNT(a) FROM Article a WHERE a.publishedAt >= :from " +
           "AND a.aiSummary IS NOT NULL " +
           "AND a.aiImportanceScore >= :minScore")
    long countSummarizedImportantSince(@Param("from") LocalDateTime from,
                                       @Param("minScore") double minScore);

    // 본문 확보에 실패한 기사는 상세 조회가 재시도 방지로 contentCrawled를 세워두기도 한다.
    // 크롤러를 고친 뒤 그 기사까지 다시 긁으려면 플래그만 볼 게 아니라 본문 길이도 함께 봐야 한다.
    @Query("SELECT a FROM Article a WHERE a.source = :source AND a.publishedAt >= :after " +
           "AND (a.contentCrawled = false OR LENGTH(a.description) < :minLength) " +
           "ORDER BY a.publishedAt DESC")
    List<Article> findMissingContent(@Param("source") NewsSource source,
                                     @Param("after") LocalDateTime after,
                                     @Param("minLength") int minLength,
                                     Pageable pageable);
}
