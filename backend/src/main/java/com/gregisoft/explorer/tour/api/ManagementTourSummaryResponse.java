package com.gregisoft.explorer.tour.api;

import com.gregisoft.explorer.tour.type.ImportSourceProvider;
import com.gregisoft.explorer.tour.type.PublicationStatus;

import java.math.BigDecimal;
import java.time.LocalDate;

public record ManagementTourSummaryResponse(
        Long id,
        String title,
        PublicationStatus publicationStatus,
        LocalDate tourDate,
        String countryCode,
        String mountainRange,
        BigDecimal distanceKm,
        Integer totalAscentMeters,
        ImportSourceProvider sourceProvider
) {
}
