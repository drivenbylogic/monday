package com.monday.app.intelligence.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.monday.app.ai.gateway.AiGateway;
import com.monday.app.ai.model.AiRequest;
import com.monday.app.ai.model.AiResponse;
import com.monday.app.intelligence.entity.Article;
import com.monday.app.intelligence.entity.ArticleSource;
import com.monday.app.intelligence.entity.ArticleSourceId;
import com.monday.app.intelligence.entity.ArticleSummary;
import com.monday.app.intelligence.entity.DailyArticleRanking;
import com.monday.app.intelligence.entity.RssFeed;
import com.monday.app.intelligence.repository.ArticleRepository;
import com.monday.app.intelligence.repository.ArticleSourceRepository;
import com.monday.app.intelligence.repository.ArticleSummaryRepository;
import com.monday.app.intelligence.repository.DailyArticleRankingRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ArticleRankingServiceTest {

    private AiGateway aiGateway;
    private ArticleRepository articleRepository;
    private ArticleSummaryRepository summaryRepository;
    private ArticleSourceRepository articleSourceRepository;
    private DailyArticleRankingRepository rankingRepository;
    private ArticleRankingService service;

    @BeforeEach
    void setUp() {
        aiGateway = mock(AiGateway.class);
        articleRepository = mock(ArticleRepository.class);
        summaryRepository = mock(ArticleSummaryRepository.class);
        articleSourceRepository = mock(ArticleSourceRepository.class);
        rankingRepository = mock(DailyArticleRankingRepository.class);

        service = new ArticleRankingService(
                aiGateway,
                articleRepository,
                summaryRepository,
                articleSourceRepository,
                rankingRepository,
                new ObjectMapper()
        );
    }

    private Article makeArticle(String title, String area) {
        Article a = new Article();
        a.setId(UUID.randomUUID());
        a.setTitle(title);
        a.setCanonicalUrl("https://example.com/" + a.getId());
        a.setOriginalUrl("https://example.com/" + a.getId());
        a.setContentHash(a.getId().toString().replace("-", ""));
        a.setAreaOfInterest(area);
        a.setPublishedAt(OffsetDateTime.now().minusHours(2));
        a.setIsRead(false);
        a.setIsDeleted(false);
        return a;
    }

    private ArticleSummary makeSummary(Article article, String text) {
        ArticleSummary s = new ArticleSummary();
        s.setId(UUID.randomUUID());
        s.setArticle(article);
        s.setSummary(text);
        s.setStatus("SUCCESS");
        return s;
    }

    private ArticleSource makeSource(Article article, String feedName, double quality) {
        RssFeed feed = new RssFeed();
        feed.setId(UUID.randomUUID());
        feed.setName(feedName);
        feed.setSourceQuality(quality);

        ArticleSource src = new ArticleSource();
        src.setId(new ArticleSourceId(article.getId(), feed.getId()));
        src.setArticle(article);
        src.setFeed(feed);
        return src;
    }

    @Test
    void rankDailyArticles_usesHybridAiAndAppliesTopFiveDiversityCap() {
        LocalDate today = LocalDate.of(2026, 12, 23);

        // 3 AI articles (high scores) + 3 non-AI articles (slightly lower scores)
        Article ai1 = makeArticle("AI Breakthrough 1", "ARTIFICIAL_INTELLIGENCE");
        Article ai2 = makeArticle("AI Breakthrough 2", "ARTIFICIAL_INTELLIGENCE");
        Article ai3 = makeArticle("AI Breakthrough 3", "ARTIFICIAL_INTELLIGENCE");
        Article sys1 = makeArticle("Postgres Internals", "SYSTEMS_ARCHITECTURE");
        Article sec1 = makeArticle("Zero-Day Mitigation", "SECURITY_SOVEREIGNTY");
        Article biz1 = makeArticle("Cloud Pricing Shift", "BUSINESS");

        List<Article> candidates = List.of(ai1, ai2, ai3, sys1, sec1, biz1);
        when(articleRepository.findRecentUnreadArticlesForRanking(any())).thenReturn(candidates);

        when(summaryRepository.findLatestSummariesByArticleIdsAndStatus(any(), eq("SUCCESS")))
                .thenReturn(List.of(
                        makeSummary(ai1, "Summary AI 1"),
                        makeSummary(ai2, "Summary AI 2"),
                        makeSummary(ai3, "Summary AI 3"),
                        makeSummary(sys1, "Summary Sys 1"),
                        makeSummary(sec1, "Summary Sec 1"),
                        makeSummary(biz1, "Summary Biz 1")
                ));

        when(articleSourceRepository.findByIdArticleIdIn(any()))
                .thenReturn(List.of(
                        makeSource(ai1, "MIT Tech Review", 0.9),
                        makeSource(ai2, "MIT Tech Review", 0.9),
                        makeSource(ai3, "MIT Tech Review", 0.9),
                        makeSource(sys1, "HN", 0.8),
                        makeSource(sec1, "SecBlog", 0.8),
                        makeSource(biz1, "Stratechery", 0.8)
                ));

        String jsonResponse = """
                {
                  "rankings": [
                    {"articleId": "%s", "importance": 9.8, "usefulness": 9.5, "novelty": 9.0, "rationale": "Major AI shift."},
                    {"articleId": "%s", "importance": 9.4, "usefulness": 9.2, "novelty": 8.8, "rationale": "High impact AI."},
                    {"articleId": "%s", "importance": 9.0, "usefulness": 8.9, "novelty": 8.5, "rationale": "Third AI item."},
                    {"articleId": "%s", "importance": 8.5, "usefulness": 8.6, "novelty": 8.0, "rationale": "Deep DB tuning."},
                    {"articleId": "%s", "importance": 8.2, "usefulness": 8.4, "novelty": 8.0, "rationale": "Actionable security."},
                    {"articleId": "%s", "importance": 7.5, "usefulness": 7.0, "novelty": 7.0, "rationale": "Useful market context."}
                  ]
                }
                """.formatted(ai1.getId(), ai2.getId(), ai3.getId(), sys1.getId(), sec1.getId(), biz1.getId());

        when(aiGateway.generate(any(AiRequest.class))).thenReturn(new AiResponse(jsonResponse));
        when(rankingRepository.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));

        ArticleRankingService.RankingOutcome outcome = service.rankDailyArticles(today, 10000);

        assertEquals(6, outcome.rankedCount());
        assertEquals("HYBRID_AI", outcome.scoringMode());
        assertTrue(outcome.tokensUsed() > 0);

        List<DailyArticleRanking> top5 = outcome.rankings().subList(0, 5);
        long aiCountInTop5 = top5.stream()
                .filter(r -> "ARTIFICIAL_INTELLIGENCE".equals(r.getArticle().getAreaOfInterest()))
                .count();
        assertEquals(2, aiCountInTop5, "Top 5 should enforce max 2 articles per areaOfInterest");
        assertEquals(1, outcome.rankings().get(0).getRank());
        assertEquals(ai1.getId(), outcome.rankings().get(0).getArticle().getId());
        assertEquals(ai3.getId(), outcome.rankings().get(5).getArticle().getId(),
                "3rd AI article should be deferred to rank 6 due to diversity cap");
    }

    @Test
    void rankDailyArticles_fallsBackToDeterministicWhenAiFails() {
        LocalDate today = LocalDate.of(2026, 12, 23);
        Article a1 = makeArticle("High Quality Source Article", "TECHNOLOGY");
        Article a2 = makeArticle("Lower Quality Source Article", "BUSINESS");

        when(articleRepository.findRecentUnreadArticlesForRanking(any())).thenReturn(List.of(a1, a2));
        when(summaryRepository.findLatestSummariesByArticleIdsAndStatus(any(), eq("SUCCESS")))
                .thenReturn(List.of(makeSummary(a1, "Summary 1"), makeSummary(a2, "Summary 2")));
        when(articleSourceRepository.findByIdArticleIdIn(any()))
                .thenReturn(List.of(
                        makeSource(a1, "Feed A", 0.95),
                        makeSource(a2, "Feed B", 0.20)
                ));
        when(aiGateway.generate(any(AiRequest.class))).thenThrow(new RuntimeException("AI timeout"));
        when(rankingRepository.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));

        ArticleRankingService.RankingOutcome outcome = service.rankDailyArticles(today, 10000);

        assertEquals(2, outcome.rankedCount());
        assertEquals("DETERMINISTIC_FALLBACK", outcome.scoringMode());
        assertEquals(0, outcome.tokensUsed());
        assertEquals(a1.getId(), outcome.rankings().get(0).getArticle().getId());
    }
}
