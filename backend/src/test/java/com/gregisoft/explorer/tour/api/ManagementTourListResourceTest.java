package com.gregisoft.explorer.tour.api;

import com.gregisoft.explorer.tour.entity.GpxTrack;
import com.gregisoft.explorer.tour.entity.Tour;
import com.gregisoft.explorer.tour.repository.TourRepository;
import com.gregisoft.explorer.tour.type.BikeType;
import com.gregisoft.explorer.tour.type.ExposureRating;
import com.gregisoft.explorer.tour.type.ImportSourceProvider;
import com.gregisoft.explorer.tour.type.RouteType;
import com.gregisoft.explorer.tour.type.SurfaceType;
import com.gregisoft.explorer.tour.type.TechnicalDifficulty;
import com.gregisoft.explorer.tour.value.DurationRange;
import com.gregisoft.explorer.tour.value.ElevationProfileSample;
import com.gregisoft.explorer.tour.value.StartLocation;
import com.gregisoft.explorer.tour.value.SurfaceShare;
import com.gregisoft.explorer.tour.value.TourStatistics;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.PrecisionModel;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import static com.gregisoft.explorer.test.TestDatabaseSafety.assertUsingIsolatedTestDatabase;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;

@QuarkusTest
class ManagementTourListResourceTest {

    @Inject
    EntityManager entityManager;

    @Inject
    TourRepository repository;

    private long alphaDraftId;
    private long untitledDraftId;
    private long betaPublishedId;

    @BeforeEach
    @Transactional
    void setUp() {
        assertUsingIsolatedTestDatabase(entityManager);
        entityManager.createNativeQuery("update tour set cover_photo_id = null").executeUpdate();
        entityManager.createNativeQuery("delete from tour").executeUpdate();

        Tour alphaDraft = draft("Alpska pot", "12.50", 640);
        alphaDraft.attachGpxTrack(new GpxTrack(
                "alpha.fit.gpx",
                "private/alpha.fit.gpx",
                ImportSourceProvider.GARMIN_CONNECT,
                "123456"
        ));
        repository.persistAndFlush(alphaDraft);
        alphaDraftId = alphaDraft.getId();

        Tour untitledDraft = Tour.createDraft();
        untitledDraft.attachGpxTrack(new GpxTrack(
                "untitled.gpx",
                "private/untitled.gpx"
        ));
        repository.persistAndFlush(untitledDraft);
        untitledDraftId = untitledDraft.getId();

        Tour betaPublished = completeTour("Bela peč", "24.00", 1200);
        betaPublished.publish(OffsetDateTime.of(
                2026, 5, 1, 9, 0, 0, 0, ZoneOffset.UTC
        ));
        repository.persistAndFlush(betaPublished);
        betaPublishedId = betaPublished.getId();

        Tour alphaPublished = completeTour("ALPSKI razgled", "31.00", 1500);
        alphaPublished.publish(OffsetDateTime.of(
                2026, 5, 2, 9, 0, 0, 0, ZoneOffset.UTC
        ));
        repository.persistAndFlush(alphaPublished);
    }

    @Test
    void listsDraftsAndPublishedToursWithGlobalCountsAndLightweightFields() {
        given()
                .when().get("/api/management/tours")
                .then()
                .statusCode(200)
                .contentType(ContentType.JSON)
                .body("items", hasSize(4))
                .body("items.id", contains(
                        (int) (betaPublishedId + 1),
                        (int) betaPublishedId,
                        (int) untitledDraftId,
                        (int) alphaDraftId
                ))
                .body("items[2].title", nullValue())
                .body("items[3].sourceProvider", equalTo("GARMIN_CONNECT"))
                .body("page", equalTo(1))
                .body("pageSize", equalTo(25))
                .body("totalItems", equalTo(4))
                .body("totalPages", equalTo(1))
                .body("counts.all", equalTo(4))
                .body("counts.drafts", equalTo(2))
                .body("counts.published", equalTo(2));
    }

    @Test
    void filtersStatusAndSearchesCaseInsensitivelyByTitleOrExactId() {
        given()
                .queryParam("status", "DRAFT")
                .when().get("/api/management/tours")
                .then().statusCode(200)
                .body("items", hasSize(2))
                .body("totalItems", equalTo(2))
                .body("counts.all", equalTo(4));

        given()
                .queryParam("search", "alps")
                .when().get("/api/management/tours")
                .then().statusCode(200)
                .body("items", hasSize(2));

        given()
                .queryParam("search", Long.toString(untitledDraftId))
                .when().get("/api/management/tours")
                .then().statusCode(200)
                .body("items", hasSize(1))
                .body("items[0].id", equalTo((int) untitledDraftId));
    }

    @Test
    void sortsAndPaginatesDeterministicallyWithMatchingCounts() {
        given()
                .queryParam("sort", "distance")
                .queryParam("direction", "asc")
                .queryParam("pageSize", 2)
                .queryParam("page", 1)
                .when().get("/api/management/tours")
                .then().statusCode(200)
                .body("items.id", contains((int) alphaDraftId, (int) betaPublishedId))
                .body("totalItems", equalTo(4))
                .body("totalPages", equalTo(2));

        given()
                .queryParam("sort", "distance")
                .queryParam("direction", "asc")
                .queryParam("pageSize", 2)
                .queryParam("page", 2)
                .when().get("/api/management/tours")
                .then().statusCode(200)
                .body("items", hasSize(2));

        given()
                .queryParam("page", 99)
                .when().get("/api/management/tours")
                .then().statusCode(200)
                .body("items", hasSize(0))
                .body("totalItems", equalTo(4));
    }

    @Test
    void rejectsInvalidParametersAndReturnsEmptySearchSeparatelyFromFailure() {
        given().queryParam("status", "ARCHIVED")
                .when().get("/api/management/tours")
                .then().statusCode(400)
                .body("message", equalTo("status must be DRAFT or PUBLISHED."));

        given().queryParam("sort", "publishedAt")
                .when().get("/api/management/tours")
                .then().statusCode(400);

        given().queryParam("pageSize", 101)
                .when().get("/api/management/tours")
                .then().statusCode(400);

        given().queryParam("page", Integer.MAX_VALUE)
                .when().get("/api/management/tours")
                .then().statusCode(400)
                .body("message", equalTo("page is too large."));

        given().queryParam("search", "neobstoječa tura")
                .when().get("/api/management/tours")
                .then().statusCode(200)
                .body("items", hasSize(0))
                .body("totalItems", equalTo(0))
                .body("counts.all", equalTo(4));
    }

    @Test
    void publicApiStillExcludesDraftTours() {
        given()
                .when().get("/api/tours/{id}", alphaDraftId)
                .then().statusCode(404);
    }

    private static Tour draft(String title, String distance, int ascent) {
        Tour tour = Tour.createDraft();
        tour.setTitle(title);
        tour.setStatistics(new TourStatistics(
                new BigDecimal(distance), ascent, ascent, 500, 1700
        ));
        tour.setTourDate(LocalDate.of(2026, 4, 1));
        return tour;
    }

    private static Tour completeTour(String title, String distance, int ascent) {
        Tour tour = Tour.createDraft();
        tour.setIdentity(title, "Karavanke", "SI");
        tour.setStartLocation(new StartLocation(
                "Izhodišče",
                new BigDecimal("46.4000000"),
                new BigDecimal("14.2000000")
        ));
        tour.setDescriptions("Kratek opis.", "Tehnični opis.");
        tour.setStatistics(new TourStatistics(
                new BigDecimal(distance), ascent, ascent, 500, 1700
        ));
        tour.setEstimatedDuration(new DurationRange(
                new BigDecimal("3.0"),
                new BigDecimal("4.0")
        ));
        tour.setTourDate(LocalDate.of(2026, 4, 2));
        tour.setRouteGeometry(lineString());
        tour.setDifficulty(TechnicalDifficulty.S2, 3, ExposureRating.E2, 4, 0);
        tour.setRouteType(RouteType.LOOP);
        tour.replaceRecommendedBikeTypes(Set.of(BikeType.ALL_MOUNTAIN));
        tour.replaceSurfaceComposition(List.of(
                new SurfaceShare(SurfaceType.GRAVEL, 100)
        ));
        tour.setElevationProfile(List.of(
                new ElevationProfileSample(new BigDecimal("0.000"), 500),
                new ElevationProfileSample(new BigDecimal(distance), 500)
        ));
        tour.attachGpxTrack(new GpxTrack(
                title + ".gpx",
                "private/" + title + ".gpx"
        ));
        return tour;
    }

    private static LineString lineString() {
        GeometryFactory factory = new GeometryFactory(new PrecisionModel(), 4326);
        return factory.createLineString(new Coordinate[]{
                new Coordinate(14.2, 46.4),
                new Coordinate(14.3, 46.5)
        });
    }
}
