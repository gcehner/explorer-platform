import assert from "node:assert/strict";
import test from "node:test";

import {
  fetchPublicTourFromBackend,
  parsePublicTourDetail,
  parseManagementPreview,
  parsePublicTourId,
  publicTourHref,
} from "../src/lib/public-tour-detail.ts";
import {
  findPublicCoverPhoto,
  getPublicTourPhotos,
} from "../src/lib/tour-media.ts";

function publishedTour(overrides = {}) {
  return {
    id: 35,
    title: "Objavljena MTB tura",
    mountainRange: "Karavanke",
    countryCode: "SI",
    startLocation: { name: "Izhodišče", latitude: 46.5, longitude: 14.2 },
    shortDescription: "Kratek opis ture.",
    technicalDescription: "Tehnični opis ture.",
    statistics: {
      distanceKm: 31.4,
      totalAscentMeters: 1420,
      totalDescentMeters: 1420,
      lowestPointMeters: 720,
      highestPointMeters: 1810,
    },
    estimatedDuration: { minimumHours: 4, maximumHours: 5.5 },
    tourDate: "2026-08-15",
    technicalDifficulty: "S3",
    physicalDifficulty: 4,
    exposureRating: "E2",
    scenicRating: 5,
    carryingPercentage: 8,
    routeType: "LOOP",
    recommendedBikeTypes: ["ALL_MOUNTAIN"],
    surfaceComposition: [
      { surfaceType: "GRAVEL", percentage: 45 },
      { surfaceType: "SINGLETRACK", percentage: 55 },
    ],
    publicationStatus: "PUBLISHED",
    publishedAt: "2026-08-20T10:30:00Z",
    elevationProfile: [
      { distanceKm: 0, elevationMeters: 720 },
      { distanceKm: 31.4, elevationMeters: 720 },
    ],
    routeGeometry: {
      type: "LineString",
      coordinates: [[14.2, 46.5], [14.3, 46.6]],
    },
    photos: [],
    coverPhotoId: null,
    youtubeVideoId: null,
    ...overrides,
  };
}

test("accepts positive integer route IDs and rejects invalid IDs", () => {
  assert.equal(parsePublicTourId("35"), 35);
  assert.equal(parsePublicTourId("0"), null);
  assert.equal(parsePublicTourId("-1"), null);
  assert.equal(parsePublicTourId("35.5"), null);
  assert.equal(parsePublicTourId("abc"), null);
});

test("builds the canonical public tour card href", () => {
  assert.equal(publicTourHref(35), "/mtb/35");
  assert.throws(() => publicTourHref(0), /positive tour ID/);
});

test("parses representative published-tour data used by the detail page", () => {
  const tour = parsePublicTourDetail(publishedTour());

  assert.equal(tour.title, "Objavljena MTB tura");
  assert.equal(tour.statistics.distanceKm, 31.4);
  assert.equal(tour.routeGeometry.coordinates.length, 2);
  assert.equal(tour.elevationProfile.length, 2);
  assert.deepEqual(tour.recommendedBikeTypes, ["ALL_MOUNTAIN"]);
});

test("keeps optional fields absent without inventing presentation data", () => {
  const tour = parsePublicTourDetail(publishedTour({
    mountainRange: null,
    countryCode: null,
    startLocation: null,
    shortDescription: null,
    technicalDescription: null,
    statistics: null,
    estimatedDuration: null,
    tourDate: null,
    technicalDifficulty: null,
    physicalDifficulty: null,
    exposureRating: null,
    scenicRating: null,
    carryingPercentage: null,
    routeType: null,
    recommendedBikeTypes: [],
    surfaceComposition: [],
    elevationProfile: [],
    routeGeometry: null,
  }));

  assert.equal(tour.startLocation, null);
  assert.equal(tour.statistics, null);
  assert.equal(tour.routeGeometry, null);
  assert.deepEqual(tour.elevationProfile, []);
});

test("drops malformed optional route and profile data without crashing the page", () => {
  const tour = parsePublicTourDetail(publishedTour({
    routeGeometry: { type: "LineString", coordinates: [[181, 46], [14, "bad"]] },
    elevationProfile: [{ distanceKm: "bad", elevationMeters: 900 }],
  }));

  assert.equal(tour.routeGeometry, null);
  assert.deepEqual(tour.elevationProfile, []);
});

test("rejects draft and structurally invalid public responses", () => {
  assert.throws(
    () => parsePublicTourDetail(publishedTour({ publicationStatus: "DRAFT" })),
    /Invalid published tour response/,
  );
  assert.throws(() => parsePublicTourDetail({ id: 35 }), /Invalid published tour response/);
});

test("distinguishes backend 404 from upstream and network failures", async () => {
  const missing = await fetchPublicTourFromBackend(
    "http://backend.example",
    35,
    async () => new Response(null, { status: 404 }),
  );
  const upstreamFailure = await fetchPublicTourFromBackend(
    "http://backend.example",
    35,
    async () => new Response(null, { status: 503 }),
  );
  const networkFailure = await fetchPublicTourFromBackend(
    "http://backend.example",
    35,
    async () => { throw new Error("offline"); },
  );

  assert.deepEqual(missing, { kind: "not-found" });
  assert.equal(upstreamFailure.kind, "error");
  assert.equal(upstreamFailure.status, 503);
  assert.equal(networkFailure.kind, "error");
  assert.equal("status" in networkFailure, false);
});

test("fetches and validates a successful public detail response", async () => {
  const result = await fetchPublicTourFromBackend(
    "http://backend.example",
    35,
    async () => Response.json(publishedTour()),
  );

  assert.equal(result.kind, "success");
  assert.equal(result.tour.id, 35);
});

test("uses only ordered, publicly resolvable tour photos", () => {
  const photos = getPublicTourPhotos([
    { id: 3, imageReference: "photos/private.jpg", caption: "Storage reference", displayOrder: 0 },
    { id: 2, imageReference: "https://media.example/second.jpg", caption: "  Second  ", displayOrder: 2 },
    { id: 1, imageReference: "http://media.example/first.jpg", caption: null, displayOrder: 1 },
    { id: 4, imageReference: "javascript:alert(1)", caption: null, displayOrder: 3 },
  ]);

  assert.deepEqual(photos, [
    { id: 1, url: "http://media.example/first.jpg", caption: null },
    { id: 2, url: "https://media.example/second.jpg", caption: "Second" },
  ]);
  assert.equal(findPublicCoverPhoto(photos, 2)?.id, 2);
  assert.equal(findPublicCoverPhoto(photos, 3), null);
  assert.equal(findPublicCoverPhoto(photos, null), null);
});

test("management preview accepts a real draft shape without relaxing public detail validation", () => {
  const draft = publishedTour({
    title: null, publicationStatus: "DRAFT", publishedAt: null, technicalDescription: null,
    photos: [], startLocation: null,
  });
  const preview = parseManagementPreview(draft, 35);
  assert.equal(preview.title, null);
  assert.equal(preview.startLocation, null);
  assert.equal(preview.routeGeometry.coordinates.length, 2);
  assert.equal(preview.elevationProfile.length, 2);
  assert.throws(() => parseManagementPreview(draft, 32));
  assert.throws(() => parsePublicTourDetail(draft));
  assert.deepEqual(parseManagementPreview(publishedTour(), 35), parsePublicTourDetail(publishedTour()));
});
