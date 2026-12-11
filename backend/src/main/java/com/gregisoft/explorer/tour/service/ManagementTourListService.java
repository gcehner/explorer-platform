package com.gregisoft.explorer.tour.service;

import com.gregisoft.explorer.tour.api.ManagementTourCountsResponse;
import com.gregisoft.explorer.tour.api.ManagementTourPageResponse;
import com.gregisoft.explorer.tour.repository.TourRepository;
import com.gregisoft.explorer.tour.type.PublicationStatus;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.util.Locale;

@ApplicationScoped
public class ManagementTourListService {

    private static final int DEFAULT_PAGE_SIZE = 25;
    private static final int MAXIMUM_PAGE_SIZE = 100;
    private static final int MAXIMUM_SEARCH_LENGTH = 200;

    private final TourRepository repository;

    public ManagementTourListService(TourRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public ManagementTourPageResponse findTours(
            String status,
            String search,
            String sort,
            String direction,
            String page,
            String pageSize
    ) {
        String normalizedSearch = parseSearch(search);
        ManagementTourListCriteria criteria = new ManagementTourListCriteria(
                parseStatus(status),
                normalizedSearch,
                parseSearchId(normalizedSearch),
                parseSort(sort),
                parseDirection(direction),
                parsePositiveInteger(page, "page", 1, Integer.MAX_VALUE),
                parsePositiveInteger(
                        pageSize,
                        "pageSize",
                        DEFAULT_PAGE_SIZE,
                        MAXIMUM_PAGE_SIZE
                )
        );

        TourRepository.ManagementTourListResult result =
                repository.findManagementTours(criteria);
        int totalPages = result.totalItems() == 0
                ? 0
                : (int) ((result.totalItems() + criteria.pageSize() - 1)
                        / criteria.pageSize());

        return new ManagementTourPageResponse(
                result.items(),
                criteria.page(),
                criteria.pageSize(),
                result.totalItems(),
                totalPages,
                new ManagementTourCountsResponse(
                        result.allCount(),
                        result.draftCount(),
                        result.publishedCount()
                )
        );
    }

    private static PublicationStatus parseStatus(String value) {
        if (value == null) return null;
        try {
            return PublicationStatus.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new ManagementTourListException("status must be DRAFT or PUBLISHED.");
        }
    }

    private static String parseSearch(String value) {
        if (value == null) return null;
        String normalized = value.trim();
        if (normalized.isEmpty()) return null;
        if (normalized.length() > MAXIMUM_SEARCH_LENGTH) {
            throw new ManagementTourListException(
                    "search must contain at most " + MAXIMUM_SEARCH_LENGTH + " characters."
            );
        }
        return normalized;
    }

    private static Long parseSearchId(String value) {
        if (value == null || !value.matches("[1-9][0-9]*")) return null;
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private static ManagementTourListCriteria.SortField parseSort(String value) {
        if (value == null || value.isBlank()) return ManagementTourListCriteria.SortField.ID;
        return switch (value.trim()) {
            case "id" -> ManagementTourListCriteria.SortField.ID;
            case "title" -> ManagementTourListCriteria.SortField.TITLE;
            case "tourDate" -> ManagementTourListCriteria.SortField.TOUR_DATE;
            case "distance" -> ManagementTourListCriteria.SortField.DISTANCE;
            case "totalAscent" -> ManagementTourListCriteria.SortField.TOTAL_ASCENT;
            default -> throw new ManagementTourListException(
                    "Unsupported sort field: " + value.trim() + "."
            );
        };
    }

    private static ManagementTourListCriteria.Direction parseDirection(String value) {
        if (value == null || value.isBlank()) return ManagementTourListCriteria.Direction.DESC;
        try {
            return ManagementTourListCriteria.Direction.valueOf(
                    value.trim().toUpperCase(Locale.ROOT)
            );
        } catch (IllegalArgumentException exception) {
            throw new ManagementTourListException("direction must be asc or desc.");
        }
    }

    private static int parsePositiveInteger(
            String value,
            String fieldName,
            int defaultValue,
            int maximum
    ) {
        if (value == null || value.isBlank()) return defaultValue;
        try {
            int parsed = Integer.parseInt(value.trim());
            if (parsed < 1 || parsed > maximum) {
                throw new ManagementTourListException(
                        fieldName + " must be between 1 and " + maximum + "."
                );
            }
            return parsed;
        } catch (NumberFormatException exception) {
            throw new ManagementTourListException(fieldName + " must be an integer.");
        }
    }
}
