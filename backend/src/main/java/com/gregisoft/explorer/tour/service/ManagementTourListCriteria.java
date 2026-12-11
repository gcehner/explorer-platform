package com.gregisoft.explorer.tour.service;

import com.gregisoft.explorer.tour.type.PublicationStatus;

public record ManagementTourListCriteria(
        PublicationStatus status,
        String search,
        Long searchId,
        SortField sort,
        Direction direction,
        int page,
        int pageSize
) {
    public int offset() {
        long offset = (long) (page - 1) * pageSize;
        if (offset > Integer.MAX_VALUE) {
            throw new ManagementTourListException("page is too large.");
        }
        return (int) offset;
    }

    public enum SortField {
        ID("tour.id"),
        TITLE("tour.title"),
        TOUR_DATE("tour.tour_date"),
        DISTANCE("tour.distance_km"),
        TOTAL_ASCENT("tour.total_ascent_m");

        private final String column;

        SortField(String column) {
            this.column = column;
        }

        public String column() {
            return column;
        }
    }

    public enum Direction {
        ASC,
        DESC
    }
}
