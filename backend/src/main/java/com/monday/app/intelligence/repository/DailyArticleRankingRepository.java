package com.monday.app.intelligence.repository;

import com.monday.app.intelligence.entity.DailyArticleRanking;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
public interface DailyArticleRankingRepository extends JpaRepository<DailyArticleRanking, UUID> {

    @Query("SELECT r FROM DailyArticleRanking r JOIN FETCH r.article a WHERE r.rankingDate = :rankingDate AND a.isDeleted = false ORDER BY r.rank ASC")
    List<DailyArticleRanking> findByRankingDateWithArticleOrderByRankAsc(@Param("rankingDate") LocalDate rankingDate);

    List<DailyArticleRanking> findByRankingDateAndArticleIdIn(LocalDate rankingDate, Collection<UUID> articleIds);

    @Modifying
    @Query("DELETE FROM DailyArticleRanking r WHERE r.rankingDate = :rankingDate")
    void deleteByRankingDate(@Param("rankingDate") LocalDate rankingDate);

    @Modifying
    @Query("DELETE FROM DailyArticleRanking r WHERE r.rankingDate < :cutoffDate")
    void deleteByRankingDateBefore(@Param("cutoffDate") LocalDate cutoffDate);
}
