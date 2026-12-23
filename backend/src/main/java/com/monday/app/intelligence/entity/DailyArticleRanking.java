package com.monday.app.intelligence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "daily_article_rankings")
public class DailyArticleRanking {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "ranking_date", nullable = false)
    private LocalDate rankingDate;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "article_id", nullable = false)
    private Article article;

    @Column(nullable = false)
    private Integer rank;

    @Column(name = "final_score", nullable = false, precision = 6, scale = 4)
    private BigDecimal finalScore;

    @Column(name = "importance_score", precision = 4, scale = 2)
    private BigDecimal importanceScore;

    @Column(name = "usefulness_score", precision = 4, scale = 2)
    private BigDecimal usefulnessScore;

    @Column(name = "novelty_score", precision = 4, scale = 2)
    private BigDecimal noveltyScore;

    @Column(name = "source_score", precision = 4, scale = 2)
    private BigDecimal sourceScore;

    @Column(name = "freshness_score", precision = 4, scale = 2)
    private BigDecimal freshnessScore;

    @Column(columnDefinition = "TEXT")
    private String rationale;

    @Column(name = "scoring_mode", nullable = false, length = 30)
    private String scoringMode = "HYBRID_AI";

    @Column(length = 100)
    private String model;

    @Column(name = "ranked_at", nullable = false)
    private OffsetDateTime rankedAt = OffsetDateTime.now();

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public LocalDate getRankingDate() { return rankingDate; }
    public void setRankingDate(LocalDate rankingDate) { this.rankingDate = rankingDate; }
    public Article getArticle() { return article; }
    public void setArticle(Article article) { this.article = article; }
    public Integer getRank() { return rank; }
    public void setRank(Integer rank) { this.rank = rank; }
    public BigDecimal getFinalScore() { return finalScore; }
    public void setFinalScore(BigDecimal finalScore) { this.finalScore = finalScore; }
    public BigDecimal getImportanceScore() { return importanceScore; }
    public void setImportanceScore(BigDecimal importanceScore) { this.importanceScore = importanceScore; }
    public BigDecimal getUsefulnessScore() { return usefulnessScore; }
    public void setUsefulnessScore(BigDecimal usefulnessScore) { this.usefulnessScore = usefulnessScore; }
    public BigDecimal getNoveltyScore() { return noveltyScore; }
    public void setNoveltyScore(BigDecimal noveltyScore) { this.noveltyScore = noveltyScore; }
    public BigDecimal getSourceScore() { return sourceScore; }
    public void setSourceScore(BigDecimal sourceScore) { this.sourceScore = sourceScore; }
    public BigDecimal getFreshnessScore() { return freshnessScore; }
    public void setFreshnessScore(BigDecimal freshnessScore) { this.freshnessScore = freshnessScore; }
    public String getRationale() { return rationale; }
    public void setRationale(String rationale) { this.rationale = rationale; }
    public String getScoringMode() { return scoringMode; }
    public void setScoringMode(String scoringMode) { this.scoringMode = scoringMode; }
    public String getModel() { return model; }
    public void setModel(String model) { this.model = model; }
    public OffsetDateTime getRankedAt() { return rankedAt; }
    public void setRankedAt(OffsetDateTime rankedAt) { this.rankedAt = rankedAt; }
}
