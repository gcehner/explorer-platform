package com.gregisoft.explorer.tour.api;

import com.gregisoft.explorer.tour.entity.Photo;
import com.gregisoft.explorer.tour.entity.Tour;
import com.gregisoft.explorer.tour.photo.DeterministicPhotoProcessor;
import com.gregisoft.explorer.tour.service.PhotoReconciliation;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static com.gregisoft.explorer.test.TestDatabaseSafety.assertUsingIsolatedTestDatabase;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;

@QuarkusTest
@QuarkusTestResource(PhotoResourceTest.MediaRoot.class)
class PhotoResourceTest {
    private static final String PUBLISHED_AT = "2026-01-15T10:30:00Z";
    private static final String SINGLE_MEDIA = "/photos/";
    private static final long FILE_LIMIT = 31_457_280;
    @Inject EntityManager em;
    @Inject PhotoReconciliation reconciliation;
    private long draft;
    private long published;
    private byte[] image;

    @BeforeEach
    @Transactional
    void prepare() throws Exception {
        assertUsingIsolatedTestDatabase(em);
        // Keep fixtures independent of other integration tests, including their published listings.
        em.createNativeQuery("update tour set cover_photo_id = null").executeUpdate();
        em.createNativeQuery("delete from tour").executeUpdate();
        draft = ((Number) em.createNativeQuery("insert into tour default values returning id").getSingleResult()).longValue();
        published = ((Number) em.createNativeQuery("""
                insert into tour (title, publication_status, published_at, route_geometry)
                values ('Photo API test', 'PUBLISHED', cast(:published as timestamptz),
                    ST_GeomFromText('LINESTRING(13.5 46.4,13.6 46.5)', 4326)) returning id
                """).setParameter("published", PUBLISHED_AT).getSingleResult()).longValue();
        var png = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), "png", png);
        image = png.toByteArray();
    }

    @Test
    void uploadPreservesOriginalAndGatesMediaOnPublicationAndOwnership() throws Exception {
        String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(image));
        String filename = "črni greben.png";
        // Encode the multipart headers explicitly; RestAssured's multipart client substitutes non-ASCII bytes.
        var body = new ByteArrayOutputStream();
        body.write(("--m52-filename\r\nContent-Disposition: form-data; name=\"file\"; filename=\""
                + filename + "\"\r\nContent-Type: image/png\r\n\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        body.write(image);
        body.write("\r\n--m52-filename--\r\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        var uploaded = given().contentType("multipart/form-data; boundary=m52-filename")
                .body(body.toByteArray()).post(mgmt(draft) + "/photos");
        uploaded.then().statusCode(201).header("Cache-Control", equalTo("no-store"))
                .body("originalFilename", equalTo(filename)).body("originalMimeType", equalTo("image/png")).body("originalSha256", equalTo(sha))
                .body("originalWidth", equalTo(1)).body("originalHeight", equalTo(1))
                .body("originalSizeBytes", equalTo(image.length)).body("focalPointX", equalTo(0.5f))
                .body("focalPointY", equalTo(0.5f)).body("createdAt", notNullValue());
        long first = uploaded.jsonPath().getLong("id");
        assertArrayEquals(image, Files.readAllBytes(bundle(first).resolve("original.png")));
        try (var files = Files.list(bundle(first))) {
            assertEquals(4, files.count());
        }
        String media = mgmt(draft) + SINGLE_MEDIA + first;
        var original = given().get(media + "/original");
        original.then().statusCode(200).contentType("image/png")
                .header("Content-Length", equalTo(Integer.toString(image.length)))
                .header("Content-Disposition", containsString("filename*=UTF-8''%C4%8Drni%20greben.png"))
                .header("Cache-Control", equalTo("no-store"));
        assertArrayEquals(image, original.asByteArray());
        given().head(media + "/original").then().statusCode(200)
                .header("Content-Length", equalTo(Integer.toString(image.length)));
        given().get(publicMedia(draft, first, "large")).then().statusCode(404);
        given().get(publicMedia(published, first, "large")).then().statusCode(404);
        given().get(mgmt(published) + SINGLE_MEDIA + first + "/original").then().statusCode(404);

        long live = upload(published, "land.png", image).then().statusCode(201).extract().jsonPath().getLong("id");
        for (String variant : List.of("large", "medium", "thumbnail")) {
            var response = given().get(publicMedia(published, live, variant));
            response.then().statusCode(200).contentType("image/webp")
                    .header("Cache-Control", equalTo("no-store"))
                    .header("Content-Length", equalTo(Integer.toString(DeterministicPhotoProcessor.WEBP.length)));
            assertArrayEquals(DeterministicPhotoProcessor.WEBP, response.asByteArray());
        }
        given().get(publicMedia(published, live, "original")).then().statusCode(404);
        given().get(publicMedia(published, live, "foreign")).then().statusCode(404);
        given().get("/api/tours/" + published).then().statusCode(200)
                .body("publicationStatus", equalTo("PUBLISHED")).body("publishedAt", equalTo(PUBLISHED_AT))
                .body("photos[0].variants.large", equalTo(publicMedia(published, live, "large")))
                .body("photos[0]", not(hasKey("originalFilename"))).body("photos[0]", not(hasKey("originalSha256")))
                .body("photos[0].imageReference", startsWith("/api/tours/"));
        given().get("/api/tours/latest").then().statusCode(200)
                .body("items[0].coverPhoto.id", equalTo((int) live));
        given().queryParam("bbox", "13,46,14,47").get("/api/tours").then().statusCode(200)
                .body("items[0].coverPhoto.variants.medium", equalTo(publicMedia(published, live, "medium")));
        given().post(mgmt(published) + "/unpublish").then().statusCode(200);
        given().get(publicMedia(published, live, "large")).then().statusCode(404);
        given().get(mgmt(published) + SINGLE_MEDIA + live + "/original").then().statusCode(200);
    }

    @Test
    void managesCoverReorderingAndDeletionWithoutPromotingAnotherPhoto() {
        long first = add(draft);
        long second = add(draft);
        long foreign = add(published);
        gallery(draft).then().body("coverPhotoId", equalTo((int) first))
                .body("photos.displayOrder", contains(0, 1));
        cover(draft, "{\"photoId\":null}").then().statusCode(200).body("coverPhotoId", nullValue());
        long third = add(draft);
        gallery(draft).then().body("coverPhotoId", nullValue());
        cover(draft, "{\"photoId\":" + foreign + "}").then().statusCode(404);
        cover(draft, "{\"photoId\":" + second + "}").then().statusCode(200).body("coverPhotoId", equalTo((int) second));
        for (List<Long> invalid : List.of(List.of(first, first, third), List.of(first, third),
                List.of(first, third, foreign))) {
            order(draft, invalid).then().statusCode(409);
        }
        order(draft, List.of(third, second, first)).then().statusCode(200)
                .body("photos.id", contains((int) third, (int) second, (int) first))
                .body("coverPhotoId", equalTo((int) second));
        assertEquals(List.of((int) third, (int) second, (int) first), gallery(draft).jsonPath().getList("photos.id"));
        given().delete(mgmt(draft) + SINGLE_MEDIA + foreign).then().statusCode(404);
        Path nonCover = bundle(third);
        given().delete(mgmt(draft) + SINGLE_MEDIA + third).then().statusCode(204);
        assertFalse(Files.exists(nonCover));
        gallery(draft).then().body("coverPhotoId", equalTo((int) second)).body("photos.displayOrder", contains(0, 1));
        Path selected = bundle(second);
        given().delete(mgmt(draft) + SINGLE_MEDIA + second).then().statusCode(204);
        assertFalse(Files.exists(selected));
        gallery(draft).then().body("coverPhotoId", nullValue()).body("photos.displayOrder", contains(0));
        given().delete(mgmt(draft) + SINGLE_MEDIA + first).then().statusCode(204);
        gallery(draft).then().body("photos", empty());
        long reset = add(draft);
        gallery(draft).then().body("coverPhotoId", equalTo((int) reset)).body("photos[0].displayOrder", equalTo(0));
    }

    @Test
    void validatesRequestAndAppliesPresenceAwareMetadataPatch() throws Exception {
        upload(Long.MAX_VALUE, "photo.png", image).then().statusCode(404);
        upload(draft, "invalid.png", new byte[]{1, 2, 3}).then().statusCode(422);
        given().multiPart("file", "a.png", image).multiPart("other", "b.png", image)
                .post(mgmt(draft) + "/photos").then().statusCode(400);
        given().multiPart("other", "a.png", image).post(mgmt(draft) + "/photos").then().statusCode(400);
        given().multiPart("file", "over.png", new byte[(int) FILE_LIMIT + 1])
                .post(mgmt(draft) + "/photos").then().statusCode(413);
        long photo = add(draft);
        var path = bundle(photo).resolve("large.webp");
        var modified = Files.getLastModifiedTime(path);
        patch(draft, photo, "{\"caption\":\"Ridge\",\"focalPointX\":0,\"focalPointY\":1}").then()
                .statusCode(200).body("caption", equalTo("Ridge")).body("focalPointX", equalTo(0f)).body("focalPointY", equalTo(1f));
        for (String invalid : List.of("-0.01", "1.01", "null", "\"NaN\"", "1e309")) {
            patch(draft, photo, "{\"caption\":\"Uncommitted\",\"focalPointY\":" + invalid + "}").then().statusCode(422);
        }
        patch(draft, photo, "{\"originalSha256\":\"changed\"}").then().statusCode(400);
        patch(draft, photo, Map.of("caption", "x".repeat(501))).then().statusCode(422);
        patch(published, photo, "{\"caption\":null}").then().statusCode(404);
        gallery(draft).then().body("photos[0].caption", equalTo("Ridge"));
        patch(draft, photo, "{\"caption\":null}").then().statusCode(200).body("caption", nullValue())
                .body("focalPointX", equalTo(0f)).body("focalPointY", equalTo(1f));
        assertEquals(modified, Files.getLastModifiedTime(path));
    }

    @Test
    void concurrentUploadsAppendUnderOneLock() throws Exception {
        // Configure two slots in this test so both files reach database serialization.
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> add(draft));
            var second = pool.submit(() -> add(draft));
            assertNotEquals(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));
        }
        var result = gallery(draft);
        result.then().statusCode(200).body("photos.displayOrder", contains(0, 1));
        assertEquals(result.jsonPath().getInt("photos[0].id"), result.jsonPath().getInt("coverPhotoId"));
    }

    @Test
    void failedCommitCompensatesUploadAndFailedDeletionRetainsFiles() throws Exception {
        Path directory = MediaRoot.root.resolve("tours").resolve(Long.toString(draft));
        failAtCommit("INSERT");
        try {
            upload(draft, "rollback.png", image).then().statusCode(500);
            gallery(draft).then().body("photos", empty()).body("coverPhotoId", nullValue());
            try (var files = Files.list(directory)) {
                assertEquals(0, files.count());
            }
        } finally {
            removeFailure();
        }
        long photo = add(draft);
        Path stored = bundle(photo);
        failAtCommit("DELETE");
        try {
            given().delete(mgmt(draft) + SINGLE_MEDIA + photo).then().statusCode(500);
            assertTrue(Files.isRegularFile(stored.resolve("original.png")));
            gallery(draft).then().body("coverPhotoId", equalTo((int) photo));
        } finally {
            removeFailure();
        }
    }

    @Test
    void reportsOrphanAndLegacyAndProtectsIncompleteBundles() throws Exception {
        long missing = add(draft);
        Path incomplete = bundle(missing);
        byte[] lost = Files.readAllBytes(incomplete.resolve("medium.webp"));
        Files.delete(incomplete.resolve("medium.webp"));
        given().get(mgmt(draft) + SINGLE_MEDIA + missing + "/large").then().statusCode(404);
        assertTrue(reconciliation.inspect().missingOrIncompletePhotoIds().contains(missing));

        long legacy = legacyPhoto();
        gallery(published).then().body("photos[0].legacy", is(true)).body("photos[0].originalSha256", nullValue());
        given().get("/api/tours/" + published).then().body("photos[0].imageReference", equalTo(""));
        given().get(mgmt(published) + SINGLE_MEDIA + legacy + "/original").then().statusCode(404);
        assertTrue(reconciliation.inspect().legacyPhotoIds().contains(legacy));
        given().get("/api/management/photo-reconciliation").then().statusCode(404);

        given().delete(mgmt(draft) + SINGLE_MEDIA + missing).then().statusCode(500)
                .body("message", containsString("media cleanup failed"));
        gallery(draft).then().body("photos", empty());
        Files.write(incomplete.resolve("medium.webp"), lost);
        String key = MediaRoot.root.relativize(incomplete).toString().replace('\\', '/');
        Path stale = Files.createDirectory(MediaRoot.root.resolve(".staging/upload-stale-for-test"));
        Files.setLastModifiedTime(stale, java.nio.file.attribute.FileTime.from(java.time.Instant.EPOCH));
        var report = reconciliation.inspect();
        assertTrue(report.orphanBundleKeys().contains(key));
        assertTrue(report.staleStagingEntries().contains("upload-stale-for-test"));
        assertTrue(Files.exists(incomplete.resolve("original.png")));
    }

    @Transactional
    long legacyPhoto() {
        Tour tour = em.find(Tour.class, published);
        Photo photo = new Photo("C:/private/legacy.jpg", "Existing", 0);
        tour.addPhoto(photo);
        em.persist(photo);
        return photo.getId();
    }

    @Transactional
    void failAtCommit(String operation) {
        assertUsingIsolatedTestDatabase(em);
        em.createNativeQuery("""
                create function m52_test_reject_photo() returns trigger language plpgsql
                as $$ begin raise exception 'test forces photo commit failure'; end $$;
                """).executeUpdate();
        em.createNativeQuery("create constraint trigger m52_test_photo_failure after " + operation
                + " on tour_photo deferrable initially deferred for each row execute function m52_test_reject_photo()")
                .executeUpdate();
    }

    @Transactional
    void removeFailure() {
        assertUsingIsolatedTestDatabase(em);
        em.createNativeQuery("drop trigger m52_test_photo_failure on tour_photo").executeUpdate();
        em.createNativeQuery("drop function m52_test_reject_photo()").executeUpdate();
    }

    private Path bundle(long photo) {
        return MediaRoot.root.resolve((String) em.createNativeQuery("select image_reference from tour_photo where id = :id")
                .setParameter("id", photo).getSingleResult());
    }

    private Response upload(long tour, String filename, byte[] bytes) {
        return given().multiPart("file", filename, bytes, "image/png").post(mgmt(tour) + "/photos");
    }

    private long add(long tour) {
        return upload(tour, "test.png", image).then().statusCode(201).extract().jsonPath().getLong("id");
    }

    private static Response gallery(long tour) { return given().get(mgmt(tour) + "/photos"); }
    private static Response cover(long tour, String body) { return given().contentType("application/json").body(body).put(mgmt(tour) + "/cover-photo"); }
    private static Response patch(long tour, long photo, Object body) { return given().contentType("application/json").body(body).patch(mgmt(tour) + SINGLE_MEDIA + photo); }
    private static Response order(long tour, List<Long> ids) { return given().contentType("application/json").body(Map.of("photoIds", ids)).put(mgmt(tour) + "/photos/order"); }
    private static String mgmt(long tour) { return "/api/management/tours/" + tour; }
    private static String publicMedia(long tour, long photo, String variant) { return "/api/tours/" + tour + SINGLE_MEDIA + photo + "/" + variant; }

    public static class MediaRoot implements QuarkusTestResourceLifecycleManager {
        static Path root;

        @Override public Map<String, String> start() {
            try {
                root = Files.createTempDirectory("explorer-m52-test-").toRealPath();
                return Map.of("explorer.photos.storage-root", root.toString(), "explorer.photos.max-concurrent", "2");
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }

        @Override public void stop() {
            if (root == null) return;
            try (var entries = Files.walk(root)) {
                for (Path path : entries.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(path);
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }
    }
}
