package com.monday.app.intelligence.service;

import com.monday.app.intelligence.dto.*;
import com.monday.app.intelligence.entity.*;
import com.monday.app.intelligence.ingestion.ArticleNormalizer;
import com.monday.app.intelligence.ingestion.FeedFetcher;
import com.monday.app.intelligence.ingestion.RssParser;
import com.monday.app.intelligence.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.beans.factory.annotation.Autowired;

@Service
public class IntelligenceCoordinator {

    private static final Logger log = LoggerFactory.getLogger(IntelligenceCoordinator.class);

    private final IntelligenceRunRepository runRepository;
    private final RssFeedRepository feedRepository;
    private final ArticleRepository articleRepository;
    private final ArticleSummaryRepository summaryRepository;
    private final ArticleSourceRepository articleSourceRepository;
    private final FeedManagementService feedService;
    private final FeedFetcher feedFetcher;
    private final RssParser rssParser;
    private final ArticleNormalizer articleNormalizer;
    private final ArticleDeduplicationService deduplicationService;
    private final DeterministicArticleSelector articleSelector;
    private final IntelligenceSummaryService summaryService;
    private final ArticleRankingService articleRankingService;

    @Value("${intelligence.cooldown-hours:6}")
    private long cooldownHours = 6;

    @Value("${intelligence.retention.days:7}")
    private int retentionDays = 7;

    @Value("${intelligence.feed.max-article-age-hours:48}")
    private int maxArticleAgeHours = 48;

    @Value("${intelligence.cost.max-articles-per-node:5}")
    private int maxArticlesPerNode = 5;

    @Value("${intelligence.cost.max-tokens-per-run:50000}")
    private int maxTokensPerRun = 50000;

    @Value("${intelligence.scheduler.zone:Asia/Kolkata}")
    private String schedulerZone = "Asia/Kolkata";

    // Atomic in-memory concurrency guard across threads/requests
    private final AtomicBoolean isExecutionActive = new AtomicBoolean(false);

    public IntelligenceCoordinator(IntelligenceRunRepository runRepository,
                                   RssFeedRepository feedRepository,
                                   ArticleRepository articleRepository,
                                   ArticleSummaryRepository summaryRepository,
                                   ArticleSourceRepository articleSourceRepository,
                                   FeedManagementService feedService,
                                   FeedFetcher feedFetcher,
                                   RssParser rssParser,
                                   ArticleNormalizer articleNormalizer,
                                   ArticleDeduplicationService deduplicationService,
                                   DeterministicArticleSelector articleSelector,
                                   IntelligenceSummaryService summaryService) {
        this(runRepository, feedRepository, articleRepository, summaryRepository, articleSourceRepository,
                feedService, feedFetcher, rssParser, articleNormalizer, deduplicationService,
                articleSelector, summaryService, null);
    }

    @Autowired
    public IntelligenceCoordinator(IntelligenceRunRepository runRepository,
                                   RssFeedRepository feedRepository,
                                   ArticleRepository articleRepository,
                                   ArticleSummaryRepository summaryRepository,
                                   ArticleSourceRepository articleSourceRepository,
                                   FeedManagementService feedService,
                                   FeedFetcher feedFetcher,
                                   RssParser rssParser,
                                   ArticleNormalizer articleNormalizer,
                                   ArticleDeduplicationService deduplicationService,
                                   DeterministicArticleSelector articleSelector,
                                   IntelligenceSummaryService summaryService,
                                   @org.springframework.lang.Nullable ArticleRankingService articleRankingService) {
        this.runRepository = runRepository;
        this.feedRepository = feedRepository;
        this.articleRepository = articleRepository;
        this.summaryRepository = summaryRepository;
        this.articleSourceRepository = articleSourceRepository;
        this.feedService = feedService;
        this.feedFetcher = feedFetcher;
        this.rssParser = rssParser;
        this.articleNormalizer = articleNormalizer;
        this.deduplicationService = deduplicationService;
        this.articleSelector = articleSelector;
        this.summaryService = summaryService;
        this.articleRankingService = articleRankingService;
    }

    public record ExecutionOutcome(
            boolean runExecuted,
            String status,
            String message,
            IntelligenceRun run,
            long cooldownSecondsRemaining,
            OffsetDateTime nextAllowedAt
    ) {}

    /**
     * Checks the 6-hour generation cooldown status.
     */
    public IntelligenceStatusDto getStatus() {
        Optional<IntelligenceRun> lastRunOpt = runRepository.findFirstByOrderByStartedAtDesc();
        OffsetDateTime now = OffsetDateTime.now();
        boolean running = isExecutionActive.get();

        OffsetDateTime lastGeneratedAt = null;
        OffsetDateTime nextAllowedAt = null;
        long cooldownSecondsRemaining = 0;
        boolean canGenerate = true;
        String lastRunStatus = "IDLE";
        Long durationMs = 0L;
        Integer tokensUsed = 0;
        BigDecimal estimatedCost = BigDecimal.ZERO;

        if (lastRunOpt.isPresent()) {
            IntelligenceRun lastRun = lastRunOpt.get();
            lastGeneratedAt = lastRun.getStartedAt();
            lastRunStatus = lastRun.getStatus();
            durationMs = lastRun.getDurationMs();
            tokensUsed = lastRun.getTokensUsed();
            estimatedCost = lastRun.getEstimatedCost();

            Duration elapsed = Duration.between(lastGeneratedAt, now);
            long cooldownTotalSeconds = cooldownHours * 3600;

            if (elapsed.getSeconds() < cooldownTotalSeconds) {
                cooldownSecondsRemaining = cooldownTotalSeconds - elapsed.getSeconds();
                nextAllowedAt = lastGeneratedAt.plusSeconds(cooldownTotalSeconds);
                canGenerate = false;
            } else {
                nextAllowedAt = now;
                canGenerate = !running;
            }
        }

        if (running) {
            canGenerate = false;
        }

        int activeNodes = feedRepository.findByIsEnabledTrue().size();
        long totalArticles = articleRepository.count();

        return new IntelligenceStatusDto(
                canGenerate,
                running,
                lastGeneratedAt,
                nextAllowedAt,
                Math.max(0, cooldownSecondsRemaining),
                activeNodes,
                totalArticles,
                retentionDays,
                lastRunStatus,
                durationMs,
                tokensUsed,
                estimatedCost
        );
    }

    /**
     * Purges articles and associated summaries older than the specified hours.
     * Preserves bookmarked articles.
     */
    @Transactional
    public int purgeOldArticles(int hours) {
        try {
            OffsetDateTime cutoff = OffsetDateTime.now().minusHours(hours);
            articleRepository.deleteOldArticleSources(cutoff);
            articleRepository.deleteOldArticleSummaries(cutoff);
            articleRepository.deleteOldArticleClassifications(cutoff);
            articleRepository.deleteOldDailySelections(cutoff);
            articleRepository.clearOldArticleDuplicateRefs(cutoff);
            int deleted = articleRepository.deleteArticlesOlderThan(cutoff);
            log.info("Purged {} intelligence articles older than {} hours (cutoff: {})", deleted, hours, cutoff);
            return deleted;
        } catch (Exception e) {
            log.error("Failed to purge old articles older than {} hours: {}", hours, e.getMessage(), e);
            return 0;
        }
    }

    /**
     * Triggers a manual generation run from the UI.
     * Enforces the 6-hour cooldown: if last generation occurred < 6 hours ago,
     * it blocks the generation and returns cooldown status.
     */
    public ExecutionOutcome triggerManualGeneration() {
        int purged = purgeOldArticles(48);
        IntelligenceStatusDto status = getStatus();
        if (!status.canGenerate()) {
            String reason = status.isRunning()
                    ? "Pipeline is currently executing another run."
                    : "Cooldown active: manual regeneration is only allowed every 6 hours."
                      + (purged > 0 ? " (Cleaned up " + purged + " older articles)." : "");
            log.info("Manual generation request rejected. {}", reason);
            return new ExecutionOutcome(
                    false,
                    status.isRunning() ? "RUNNING" : "COOLDOWN_ACTIVE",
                    reason,
                    null,
                    status.cooldownSecondsRemaining(),
                    status.nextAllowedAt()
            );
        }

        return executePipeline("MANUAL");
    }

    /**
     * Executes the daily scheduled generation run (scheduled at 6:00 AM IST).
     */
    public ExecutionOutcome triggerScheduledGeneration() {
        log.info("Starting scheduled intelligence generation pipeline run");
        return executePipeline("SCHEDULED");
    }

    /**
     * Orchestrates the 5-stage intelligence pipeline atomically.
     */
    public synchronized ExecutionOutcome executePipeline(String triggerType) {
        if (!isExecutionActive.compareAndSet(false, true)) {
            log.warn("Attempted to start pipeline while an execution is already running");
            IntelligenceStatusDto status = getStatus();
            return new ExecutionOutcome(false, "ALREADY_RUNNING", "Another pipeline run is currently active",
                    null, status.cooldownSecondsRemaining(), status.nextAllowedAt());
        }

        OffsetDateTime startedAt = OffsetDateTime.now();
        purgeOldArticles(48);
        IntelligenceRun run = new IntelligenceRun();
        run.setRunDate(LocalDate.now());
        run.setStartedAt(startedAt);
        run.setStatus("RUNNING");
        run.setTriggerType(triggerType);
        run = runRepository.save(run);

        int cumulativeTokens = 0;
        BigDecimal cumulativeCost = BigDecimal.ZERO;
        int cumulativeSummaries = 0;
        boolean budgetLimited = false;

        try {
            List<RssFeed> enabledFeeds = feedRepository.findByIsEnabledTrue();
            run.setFeedsAttempted(enabledFeeds.size());

            OffsetDateTime poolCutoff = startedAt.minusDays(retentionDays);
            List<Article> recentPool = new ArrayList<>(articleRepository.findRecentArticles(poolCutoff));

            Map<RssFeed, List<Article>> selectedPerNode = new LinkedHashMap<>();

            // Stage 1 & 2 & 3 & 4: Fetch, Clean, Deduplicate
            for (RssFeed feed : enabledFeeds) {
                try {
                    feed.setLastAttemptedAt(OffsetDateTime.now());

                    FeedFetcher.FetchResult fetchResult = feedFetcher.fetchWithCache(
                            feed.getFeedUrl(), feed.getEtag(), feed.getLastModifiedHeader()
                    );

                    if (fetchResult.notModified()) {
                        log.info("Feed {} unchanged (304 Not Modified)", feed.getName());
                        feedService.updateFetchMetadata(
                                feed.getId(), true, "NOT_MODIFIED", null, null,
                                fetchResult.etag(), fetchResult.lastModified()
                        );
                        run.setFeedsSucceeded(run.getFeedsSucceeded() + 1);
                        continue;
                    }

                    RawRssFeed rawFeed = rssParser.parse(fetchResult.body());
                    List<Article> nodeCandidates = new ArrayList<>();

                    if (rawFeed.items() != null) {
                        OffsetDateTime ingestCutoff = startedAt.minusHours(maxArticleAgeHours);
                        int nodeLimit = feed.getArticleLimit() != null && feed.getArticleLimit() > 0
                                ? Math.min(feed.getArticleLimit(), maxArticlesPerNode)
                                : maxArticlesPerNode;

                        record NormalizedEntry(Article article, String guid) {}
                        List<NormalizedEntry> freshEntries = new ArrayList<>();

                        for (RawRssItem rawItem : rawFeed.items()) {
                            run.setArticlesSeen(run.getArticlesSeen() + 1);

                            Article normalized = articleNormalizer.normalize(rawItem, feed.getAreaOfInterest());
                            if (normalized == null) continue;

                            // Skip old articles at fetch/ingestion time before persisting
                            if (normalized.getPublishedAt() != null && normalized.getPublishedAt().isBefore(ingestCutoff)) {
                                continue;
                            }

                            freshEntries.add(new NormalizedEntry(normalized, rawItem.guid()));
                        }

                        // Sort newest-first and enforce per-node articleLimit during fetch
                        freshEntries.sort((e1, e2) -> {
                            OffsetDateTime t1 = e1.article().getPublishedAt() != null ? e1.article().getPublishedAt() : e1.article().getFirstSeenAt();
                            OffsetDateTime t2 = e2.article().getPublishedAt() != null ? e2.article().getPublishedAt() : e2.article().getFirstSeenAt();
                            return t2.compareTo(t1);
                        });

                        int cappedCount = Math.min(freshEntries.size(), nodeLimit);
                        for (int i = 0; i < cappedCount; i++) {
                            NormalizedEntry entry = freshEntries.get(i);
                            ArticleDeduplicationService.DeduplicationResult dedupResult =
                                    deduplicationService.deduplicateAndPersist(entry.article(), feed, entry.guid(), recentPool);

                            if (dedupResult != null) {
                                if (dedupResult.isNew()) {
                                    run.setArticlesNew(run.getArticlesNew() + 1);
                                    recentPool.add(dedupResult.article());
                                } else if (dedupResult.isDuplicate()) {
                                    run.setArticlesDeduplicated(run.getArticlesDeduplicated() + 1);
                                }
                                nodeCandidates.add(dedupResult.article());
                            }
                        }
                    }

                    feedService.updateFetchMetadata(
                            feed.getId(), true, "SUCCESS", null, null,
                            fetchResult.etag(), fetchResult.lastModified()
                    );
                    run.setFeedsSucceeded(run.getFeedsSucceeded() + 1);

                    // Stage 5: Deterministic Selection for this node
                    List<Article> selected = articleSelector.selectEligibleArticlesForNode(feed, nodeCandidates);
                    selectedPerNode.put(feed, selected);
                    run.setArticlesSelected(run.getArticlesSelected() + selected.size());

                } catch (Exception e) {
                    log.error("Failed to process feed node '{}' ({}): {}", feed.getName(), feed.getFeedUrl(), e.getMessage());
                    feedService.updateFetchMetadata(
                            feed.getId(), false, "FETCH_ERROR", "ERROR", e.getMessage(), null, null
                    );
                    run.setFeedsFailed(run.getFeedsFailed() + 1);
                }
            }

            // Post-fetch purge: After new articles are fetched, existing unsaved articles older than 48 hours are deleted
            int postFetchPurged = purgeOldArticles(48);
            log.info("Post-fetch clean up: purged {} existing unsaved articles older than 48 hours", postFetchPurged);

            // Stage 6: AI Summarization with strict cost budget
            for (Map.Entry<RssFeed, List<Article>> entry : selectedPerNode.entrySet()) {
                for (Article article : entry.getValue()) {
                    // Check if already summarized within this run by a previous feed
                    Optional<ArticleSummary> existingSummary = summaryService.findExistingValidSummary(article);
                    if (existingSummary.isPresent()) {
                        run.setSummariesSkipped(run.getSummariesSkipped() + 1);
                        continue;
                    }

                    IntelligenceSummaryService.SummarizationResult summaryResult =
                            summaryService.summarizeArticle(article, cumulativeTokens, cumulativeSummaries);

                    if (summaryResult.budgetExceeded()) {
                        budgetLimited = true;
                        run.setSummariesDeferred(run.getSummariesDeferred() + 1);
                    } else if (summaryResult.summary() != null) {
                        if ("SUCCESS".equalsIgnoreCase(summaryResult.summary().getStatus())) {
                            if (summaryResult.isNewSummary()) {
                                run.setSummariesGenerated(run.getSummariesGenerated() + 1);
                                cumulativeSummaries++;
                                cumulativeTokens += summaryResult.tokensUsed();
                                cumulativeCost = cumulativeCost.add(summaryResult.estimatedCost());
                            } else {
                                run.setSummariesSkipped(run.getSummariesSkipped() + 1);
                            }
                        } else {
                            run.setSummariesFailed(run.getSummariesFailed() + 1);
                        }
                    }
                }
            }

            // Stage 7: Daily Ranking of Unread Summarized Articles (last 24h)
            if (articleRankingService != null) {
                try {
                    LocalDate rankingDate = LocalDate.now(ZoneId.of(schedulerZone));
                    int remainingBudget = Math.max(0, maxTokensPerRun - cumulativeTokens);
                    ArticleRankingService.RankingOutcome rankingOutcome =
                            articleRankingService.rankDailyArticles(rankingDate, remainingBudget);
                    cumulativeTokens += rankingOutcome.tokensUsed();
                    cumulativeCost = cumulativeCost.add(rankingOutcome.estimatedCost());
                    log.info("Stage 7 daily ranking completed: {} articles ranked ({})",
                            rankingOutcome.rankedCount(), rankingOutcome.scoringMode());
                } catch (Exception e) {
                    log.warn("Stage 7 daily ranking failed (non-fatal): {}", e.getMessage());
                }
            }

            // Determine final run status
            if (budgetLimited) {
                run.setStatus("BUDGET_LIMITED");
            } else if (run.getFeedsFailed() > 0) {
                run.setStatus("PARTIAL");
            } else {
                run.setStatus("COMPLETED");
            }

        } catch (Exception e) {
            log.error("Intelligence pipeline encountered a fatal error", e);
            run.setStatus("FAILED");
            run.setFailureMessage(e.getMessage());
        } finally {
            OffsetDateTime completedAt = OffsetDateTime.now();
            run.setCompletedAt(completedAt);
            run.setDurationMs(Duration.between(startedAt, completedAt).toMillis());
            run.setTokensUsed(cumulativeTokens);
            run.setEstimatedCost(cumulativeCost);
            run = runRepository.save(run);
            isExecutionActive.set(false);
        }

        log.info("Intelligence pipeline finished with status {} in {} ms. Discovered: {}, Selected: {}, Summarized: {}, Cost: ${}",
                run.getStatus(), run.getDurationMs(), run.getArticlesSeen(), run.getArticlesSelected(),
                run.getSummariesGenerated(), run.getEstimatedCost());

        IntelligenceStatusDto newStatus = getStatus();
        return new ExecutionOutcome(
                true,
                run.getStatus(),
                "Pipeline completed with status " + run.getStatus(),
                run,
                newStatus.cooldownSecondsRemaining(),
                newStatus.nextAllowedAt()
        );
    }
}
