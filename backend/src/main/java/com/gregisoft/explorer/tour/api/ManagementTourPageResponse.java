package com.gregisoft.explorer.tour.api;

import java.util.List;

public record ManagementTourPageResponse(
        List<ManagementTourSummaryResponse> items,
        int page,
        int pageSize,
        long totalItems,
        int totalPages,
        ManagementTourCountsResponse counts
) {
    public ManagementTourPageResponse {
        items = List.copyOf(items);
    }
}
