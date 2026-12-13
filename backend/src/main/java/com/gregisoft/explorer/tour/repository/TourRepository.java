package com.gregisoft.explorer.tour.repository;

import com.gregisoft.explorer.tour.api.ManagementTourSummaryResponse;
import com.gregisoft.explorer.tour.entity.Tour;
import com.gregisoft.explorer.tour.service.ManagementTourListCriteria;
import com.gregisoft.explorer.tour.type.ImportSourceProvider;
import com.gregisoft.explorer.tour.type.PublicationStatus;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import jakarta.persistence.LockModeType;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@ApplicationScoped
public class TourRepository {

    private final EntityManager entityManager;

    public TourRepository(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    public void persistAndFlush(Tour tour) {
        entityManager.persist(tour);
        entityManager.flush();
    }

    public Optional<Tour> findById(long id) {
        return Optional.ofNullable(entityManager.find(Tour.class, id));
    }

    // All editorial and publication mutations take the same row lock before reading state.
    public Optional<Tour> findByIdForUpdate(long id) {
        return Optional.ofNullable(entityManager.find(Tour.class, id, LockModeType.PESSIMISTIC_WRITE));
    }

    public Optional<Tour> findPublishedById(long id) {
        return entityManager.createQuery(
                        "select tour from Tour tour "
                                + "where tour.id = :id "
                                + "and tour.publicationStatus = :status",
                        Tour.class
                )
                .setParameter("id", id)
                .setParameter("status", PublicationStatus.PUBLISHED)
                .getResultStream()
                .findFirst();
    }

    public Optional<Tour> findByImportSource(
            ImportSourceProvider sourceProvider,
            String sourceActivityId
    ) {
        return entityManager.createQuery(
                        "select track.tour from GpxTrack track "
                                + "where track.sourceProvider = :sourceProvider "
                                + "and track.sourceActivityId = :sourceActivityId",
                        Tour.class
                )
                .setParameter("sourceProvider", sourceProvider)
                .setParameter("sourceActivityId", sourceActivityId)
                .getResultStream()
                .findFirst();
    }

    public void lockImportSource(ImportSourceProvider sourceProvider, String sourceActivityId) {
        String lockIdentity = sourceProvider.name() + ":" + sourceActivityId;
        entityManager.createNativeQuery(
                        "select pg_advisory_xact_lock(hashtextextended(cast(:identity as text), 0))"
                )
                .setParameter("identity", lockIdentity)
                .getSingleResult();
    }

    public ManagementTourListResult findManagementTours(ManagementTourListCriteria criteria) {
        String predicates = managementPredicates(criteria);
        String direction = criteria.direction().name();
        String orderBy = criteria.sort().column() + " " + direction + " NULLS LAST";
        if (criteria.sort() != ManagementTourListCriteria.SortField.ID) {
            orderBy += ", tour.id " + direction;
        }

        Query itemsQuery = entityManager.createNativeQuery("""
                SELECT
                    tour.id,
                    tour.title,
                    tour.publication_status,
                    tour.tour_date,
                    tour.country_code,
                    tour.mountain_range,
                    tour.distance_km,
                    tour.total_ascent_m,
                    track.source_provider
                FROM tour
                LEFT JOIN gpx_track track ON track.tour_id = tour.id
                """ + predicates + " ORDER BY " + orderBy);
        bindManagementCriteria(itemsQuery, criteria);
        itemsQuery.setFirstResult(criteria.offset());
        itemsQuery.setMaxResults(criteria.pageSize());

        Query countQuery = entityManager.createNativeQuery(
                "SELECT COUNT(*) FROM tour " + predicates
        );
        bindManagementCriteria(countQuery, criteria);
        long totalItems = ((Number) countQuery.getSingleResult()).longValue();

        Object[] countRow = (Object[]) entityManager.createNativeQuery("""
                SELECT
                    COUNT(*),
                    COUNT(*) FILTER (WHERE publication_status = 'DRAFT'),
                    COUNT(*) FILTER (WHERE publication_status = 'PUBLISHED')
                FROM tour
                """).getSingleResult();

        return new ManagementTourListResult(
                rows(itemsQuery).stream().map(TourRepository::toManagementSummary).toList(),
                totalItems,
                ((Number) countRow[0]).longValue(),
                ((Number) countRow[1]).longValue(),
                ((Number) countRow[2]).longValue()
        );
    }

    private static String managementPredicates(ManagementTourListCriteria criteria) {
        StringBuilder sql = new StringBuilder(" WHERE 1 = 1");
        if (criteria.status() != null) {
            sql.append(" AND tour.publication_status = :status");
        }
        if (criteria.search() != null) {
            sql.append(" AND (POSITION(LOWER(:search) IN LOWER(tour.title)) > 0");
            if (criteria.searchId() != null) {
                sql.append(" OR tour.id = :searchId");
            }
            sql.append(")");
        }
        return sql.toString();
    }

    private static void bindManagementCriteria(
            Query query,
            ManagementTourListCriteria criteria
    ) {
        if (criteria.status() != null) {
            query.setParameter("status", criteria.status().name());
        }
        if (criteria.search() != null) {
            query.setParameter("search", criteria.search());
        }
        if (criteria.searchId() != null) {
            query.setParameter("searchId", criteria.searchId());
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Object[]> rows(Query query) {
        return query.getResultList();
    }

    private static ManagementTourSummaryResponse toManagementSummary(Object[] row) {
        return new ManagementTourSummaryResponse(
                ((Number) row[0]).longValue(),
                (String) row[1],
                PublicationStatus.valueOf(row[2].toString()),
                localDate(row[3]),
                (String) row[4],
                (String) row[5],
                (BigDecimal) row[6],
                row[7] == null ? null : ((Number) row[7]).intValue(),
                row[8] == null ? null : ImportSourceProvider.valueOf(row[8].toString())
        );
    }

    private static LocalDate localDate(Object value) {
        if (value == null) return null;
        if (value instanceof LocalDate localDate) return localDate;
        if (value instanceof Date date) return date.toLocalDate();
        throw new IllegalStateException("Unsupported tour_date value: " + value);
    }

    public record ManagementTourListResult(
            List<ManagementTourSummaryResponse> items,
            long totalItems,
            long allCount,
            long draftCount,
            long publishedCount
    ) {
    }
}
