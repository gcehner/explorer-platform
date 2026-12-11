import assert from "node:assert/strict";
import test from "node:test";

import { isManagementAccessAllowed } from "../src/lib/management-access.ts";
import {
  buildManagementTourQuery,
  fetchManagementTourPage,
  managementStatusLabel,
  managementTourHref,
  managementTourListHref,
  parseManagementQuery,
  parseManagementTourPage,
} from "../src/lib/management-tour-list.ts";

function response(overrides = {}) {
  return {
    items: [
      {
        id: 42,
        title: null,
        publicationStatus: "DRAFT",
        tourDate: null,
        countryCode: null,
        mountainRange: null,
        distanceKm: 18.4,
        totalAscentMeters: 910,
        sourceProvider: "GARMIN_CONNECT",
      },
      {
        id: 32,
        title: "Objavljena tura",
        publicationStatus: "PUBLISHED",
        tourDate: "2026-05-01",
        countryCode: "SI",
        mountainRange: "Karavanke",
        distanceKm: 24,
        totalAscentMeters: 1200,
        sourceProvider: null,
      },
    ],
    page: 1,
    pageSize: 25,
    totalItems: 2,
    totalPages: 1,
    counts: { all: 2, drafts: 1, published: 1 },
    ...overrides,
  };
}

test("parses management pages while preserving missing draft fields", () => {
  const page = parseManagementTourPage(response());
  assert.equal(page.items[0].title, null);
  assert.equal(page.items[0].tourDate, null);
  assert.equal(page.items[0].sourceProvider, "GARMIN_CONNECT");
  assert.deepEqual(page.counts, { all: 2, drafts: 1, published: 1 });
});

test("builds backend and page query parameters for filters, sort and pagination", () => {
  const query = {
    status: "DRAFT",
    search: "  alpska  ",
    sort: "distance",
    direction: "asc",
    page: 2,
    pageSize: 25,
  };
  assert.equal(
    buildManagementTourQuery(query),
    "status=DRAFT&search=alpska&sort=distance&direction=asc&page=2&pageSize=25",
  );
  assert.equal(
    managementTourListHref(query),
    "/management/tours?status=DRAFT&search=alpska&sort=distance&direction=asc&page=2&pageSize=25",
  );
});

test("normalizes invalid browser parameters to safe list defaults", () => {
  assert.deepEqual(
    parseManagementQuery({ status: "ARCHIVED", page: "zero", pageSize: "-5" }),
    { page: 1, pageSize: 25 },
  );
});

test("provides management navigation and Slovenian status labels", () => {
  assert.equal(managementTourHref(42), "/management/tours/42");
  assert.throws(() => managementTourHref(0), /positive tour ID/);
  assert.equal(managementStatusLabel("DRAFT"), "Osnutek");
  assert.equal(managementStatusLabel("PUBLISHED"), "Objavljena");
});

test("distinguishes valid empty results from backend and response failures", async () => {
  const empty = await fetchManagementTourPage(
    "http://backend.example",
    { search: "missing" },
    async () => Response.json(response({ items: [], totalItems: 0, totalPages: 0 })),
  );
  const unavailable = await fetchManagementTourPage(
    "http://backend.example",
    {},
    async () => { throw new Error("offline"); },
  );
  const invalid = await fetchManagementTourPage(
    "http://backend.example",
    {},
    async () => Response.json({ items: [] }),
  );

  assert.equal(empty.kind, "success");
  assert.equal(empty.kind === "success" ? empty.page.totalItems : -1, 0);
  assert.equal(unavailable.kind, "error");
  assert.match(unavailable.message, /ni dosegljiv/);
  assert.equal(invalid.kind, "error");
  assert.match(invalid.message, /neveljaven odgovor/);
});

test("disables management routes in production", () => {
  assert.equal(isManagementAccessAllowed("development"), true);
  assert.equal(isManagementAccessAllowed("test"), true);
  assert.equal(isManagementAccessAllowed("production"), false);
});
