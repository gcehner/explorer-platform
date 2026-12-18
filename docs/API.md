# Public API

Management GPX imports accept optional `sourceProvider` and `sourceActivityId` metadata. Both values
must be present together. Garmin imports use `GARMIN_CONNECT` and a canonical positive decimal
activity ID. A new import returns HTTP 201; an already imported source returns HTTP 200 with the
existing `{ "tourId": ..., "status": ... }` response without changing that tour.

The CLI can perform a pre-download duplicate check with:

```text
GET /api/management/imports/gpx/sources/GARMIN_CONNECT/{activityId}
```

The endpoint returns HTTP 200 with the existing import response or HTTP 404 when the source identity
has not been imported. Database uniqueness remains authoritative for concurrent requests.

## MTB tour discovery

### List latest published tours

```text
GET /api/tours/latest?limit=6
```

Returns the newest published MTB tours across the entire catalog. This endpoint is independent of
map bounds and discovery filters. Results use the existing lightweight public tour summary DTO and
are ordered deterministically by `publishedAt DESC, id DESC`.

`limit` is optional, defaults to 6, and must be an integer from 1 through 12. The response is not
cursor-paginated:

```json
{
  "items": []
}
```

Drafts are excluded. Invalid limits return HTTP 400 using the standard
`{ "message": "..." }` error body.

### List published tours

```text
GET /api/tours
```

The endpoint returns lightweight summaries of published MTB tours whose stored route midpoint is
inside the requested geographic viewport. Draft tours are never returned. The endpoint does not
return route geometry, elevation profiles, GPX storage data or photo storage references.

#### Query parameters

`bbox` is required and uses longitude/latitude order:

```text
bbox=west,south,east,north
```

The box is inclusive: a discovery point on its boundary is included. Values must be finite,
longitudes must be between `-180` and `180`, latitudes between `-90` and `90`, south must be less
than north, and west must be less than east.

Discovery endpoints do not currently support antimeridian-crossing boxes. Frontends must clamp map bounds to the valid
longitude/latitude ranges and must not send a wrapped box where west is greater than east.

Optional filters:

| Parameter | Format |
| --- | --- |
| `countryCode` | ISO 3166-1 alpha-2 code; normalized to uppercase |
| `technicalDifficulty` | Comma-separated S0-S5 values, for example `S2,S3` |
| `distanceMinKm` | Non-negative decimal |
| `distanceMaxKm` | Non-negative decimal |
| `ascentMinMeters` | Non-negative integer |
| `ascentMaxMeters` | Non-negative integer |
| `pageSize` | 1-50; default 24 |
| `cursor` | Opaque cursor returned by the preceding page |

Minimum values must not exceed their corresponding maximum values.

Example:

```text
GET /api/tours?bbox=13.2,45.9,14.7,46.8&technicalDifficulty=S2,S3&pageSize=24
```

#### Response

```json
{
  "items": [
    {
      "id": 123,
      "title": "Published tour title",
      "mountainRange": "Editorial geographic area",
      "countryCode": "SI",
      "shortDescription": "Published short description.",
      "startLocation": {
        "name": "Start location",
        "latitude": 46.1234567,
        "longitude": 14.1234567
      },
      "distanceKm": 35.60,
      "totalAscentMeters": 1650,
      "estimatedDuration": {
        "minimumHours": 5.0,
        "maximumHours": 6.5
      },
      "technicalDifficulty": "S4",
      "physicalDifficulty": 5,
      "exposureRating": "E3",
      "carryingPercentage": 15,
      "routeType": "POINT_TO_POINT",
      "publishedAt": "2026-01-15T10:30:00Z"
    }
  ],
  "nextCursor": "opaque-value-or-null",
  "hasMore": true
}
```

Results use fixed ordering by `publishedAt DESC, id DESC`. No exact total-count query is executed.

The cursor contains a version, publication boundary, tour ID, first-page snapshot timestamp and a
SHA-256 fingerprint of the normalized bounding box and filters. It is Base64URL encoded so clients
must treat it as opaque. Encoding is not a cryptographic integrity guarantee; cursor contents do not
grant access and all values are validated and bound as SQL parameters. A cursor cannot be reused
with a different bounding box or filters.

New tours published after the first page's snapshot are excluded from later pages in that pagination
session. Clients must discard the cursor whenever the viewport or filters change.

#### Errors

Invalid query parameters and cursors return HTTP 400:

```json
{
  "message": "Invalid bounding box; expected west,south,east,north."
}
```

The existing `GET /api/tours/{id}` endpoint remains the public detail endpoint and returns 404 for
missing or unpublished tours.

### Discover tours for a map

```text
GET /api/tours/map?bbox=west,south,east,north&zoom=9
```

The endpoint returns a GeoJSON `FeatureCollection` containing bounded cluster or tour-point
features. `bbox` and integer `zoom` are required. Zoom must be from `0` through `22`, inclusive.
The geographic inclusion rule, inclusive bbox boundaries, antimeridian limitation and normalized
filter values are identical to `GET /api/tours`.

The following optional filters are supported:

- `countryCode`
- `technicalDifficulty` (comma-separated, for example `S2,S3`)
- `distanceMinKm` and `distanceMaxKm`
- `ascentMinMeters` and `ascentMaxMeters`

Pagination parameters are not accepted because the complete map representation is bounded by
adaptive aggregation instead.

Example cluster response:

```json
{
  "type": "FeatureCollection",
  "metadata": {
    "zoom": 9,
    "mode": "CLUSTERS",
    "cellSizeMeters": 22013.864,
    "aggregationAttempt": 0,
    "featureCount": 1,
    "featureCap": 1000
  },
  "features": [
    {
      "type": "Feature",
      "geometry": {
        "type": "Point",
        "coordinates": [14.05, 46.30]
      },
      "properties": {
        "kind": "cluster",
        "count": 12,
        "clusterKey": "z9:a0:141:474",
        "bounds": [13.98, 46.21, 14.12, 46.39]
      }
    }
  ]
}
```

The example values are illustrative. Cluster coordinates are the average of actual member points,
so they remain inside the requested rectangular viewport. Cluster `bounds` describe the exact
longitude/latitude extent of member discovery points, not the full grid cell. A single-member
cluster therefore has equal west/east and south/north values.

Tour features contain only lightweight marker data:

```json
{
  "type": "Feature",
  "geometry": {
    "type": "Point",
    "coordinates": [14.05, 46.30]
  },
  "properties": {
    "kind": "tour",
    "tourId": 123,
    "title": "Published tour title",
    "technicalDifficulty": "S3"
  }
}
```

#### Zoom and density policy

- Zoom `0-9`: cluster features only, including cells containing one tour.
- Zoom `10-11`: multi-tour cells are clusters; single-tour cells are tour features.
- Zoom `12-22`: individual tours are returned when their number fits the feature cap. If not, the
  endpoint falls back to cluster-only aggregation.

The initial globally anchored Web Mercator grid targets approximately 72 screen pixels per cell.
The production feature cap is 1,000. If a result exceeds the cap, the server doubles the cell size
and reaggregates in PostgreSQL, for at most 12 deterministic attempts. Features are never silently
truncated. A still-unrepresentable request returns HTTP 422 and asks the client to use a smaller
viewport or more restrictive filters.

`metadata.mode` is `CLUSTERS`, `MIXED` or `TOURS`. `cellSizeMeters` and `aggregationAttempt` expose
the actual aggregation used. Cluster keys are stable for the same zoom, aggregation attempt,
catalog state and filters; clients must treat them as opaque presentation identifiers.

Invalid bbox, zoom or filters return HTTP 400 using the same minimal `{ "message": "..." }` body
as list discovery. The response never contains route geometry, elevation profiles, GPX references
or storage paths.

### Discover route geometry for a map

```text
GET /api/tours/geometry?bbox=west,south,east,north&zoom=13
```

The endpoint returns published MTB route segments as a GeoJSON `FeatureCollection` for MapLibre
visualization. It is available only at integer zoom levels `12-22`. `bbox` and `zoom` are required.
The optional country, technical-difficulty, distance and ascent filters are identical to the list
and map endpoints. Cursor pagination is not supported.

Tour membership is determined only from the generated discovery point and the original inclusive
requested bbox. A separately padded clipping box never adds tours. The clipping box expands the
bbox width and height by 20% on every side, then clamps longitude to `[-180, 180]` and latitude to
the Web Mercator range `[-85.05112878, 85.05112878]`. A selected tour with no non-empty,
non-degenerate linear segment inside that clipping box is omitted from the features.

Example response:

```json
{
  "type": "FeatureCollection",
  "metadata": {
    "zoom": 13,
    "simplificationToleranceMeters": 28.664,
    "tourCount": 2,
    "vertexCount": 1475
  },
  "features": [
    {
      "type": "Feature",
      "geometry": {
        "type": "LineString",
        "coordinates": [
          [14.05, 46.30],
          [14.06, 46.31]
        ]
      },
      "properties": {
        "tourId": 123
      }
    }
  ]
}
```

Both `LineString` and `MultiLineString` geometries are returned because viewport clipping can split
a route into disconnected segments. Coordinates use `[longitude, latitude]` order.

PostgreSQL clips the stored EPSG:4326 line with `ST_ClipByBox2D`, extracts linear components,
transforms them to EPSG:3857, and applies `ST_SimplifyPreserveTopology`. The tolerance targets 1.5
screen pixels:

```text
toleranceMeters = 1.5 * 40075016.68557849 / (256 * 2^zoom)
```

EPSG:3857 scale distortion increases at high latitudes. The result is intentionally suitable only
for visual rendering; it must not be used for navigation, measurement or GPX export. Original
stored geometry and GPX data are unchanged.

The production limits are 50 selected tours and 50,000 returned vertices. The server checks at
most 51 matching tours before doing spatial geometry processing. PostGIS calculates the simplified
vertex budget before serializing GeoJSON. Tours and coordinates are never truncated or dropped to
fit a successful response. Exceeding either limit returns:

```json
{
  "code": "GEOMETRY_TOO_DENSE",
  "message": "Too many route geometries for this viewport. Display clusters or zoom in."
}
```

The status is HTTP 422, allowing clients to keep displaying cluster or point features. Missing or
invalid bbox, zoom or filters return HTTP 400. Antimeridian-crossing boxes remain unsupported.

## Management tour list

```text
GET /api/management/tours
```

This unauthenticated endpoint is intended only for the trusted local management interface. It must
not be exposed to untrusted networks. It returns lightweight rows for both `DRAFT` and `PUBLISHED`
tours and never loads route geometry, elevation samples or photo collections.

Supported query parameters:

- `status`: `DRAFT` or `PUBLISHED`; omitted means both.
- `search`: case-insensitive title substring, or an exact decimal tour ID.
- `sort`: `id`, `title`, `tourDate`, `distance` or `totalAscent`.
- `direction`: `asc` or `desc`.
- `page`: one-based page number; defaults to `1`.
- `pageSize`: `1-100`; defaults to `25`.

The default order is `id desc`, used as the available proxy for import recency because the current
schema has no creation timestamp. Every other sort uses tour ID as a stable secondary key.

The response contains `items`, one-based `page`, `pageSize`, `totalItems`, `totalPages`, and global
`counts` for all tours, drafts and published tours. A row contains only ID, title, publication
status, tour date, country, mountain range, distance, ascent and optional import source provider.
Garmin activity IDs and storage references are not returned. Invalid parameters return HTTP 400
with `{ "message": "..." }`.

## Management editorial updates and publication

```text
PATCH /api/management/tours/{id}
POST  /api/management/tours/{id}/publish
POST  /api/management/tours/{id}/unpublish
```

All three operations return HTTP 200 with the authoritative management tour detail
and HTTP 404 for an unknown tour. PATCH preserves its existing editable fields,
presence rules, and complete replacements for nested objects and collections.
Drafts may remain incomplete. Published updates retain status and publication time.
They must pass the same domain checks as publication. An invalid update returns
HTTP 422 and rolls back all changes.

Unpublish is idempotent and sets status to `DRAFT` with `publishedAt: null`.
The tour and its associations remain available through management. Fresh public
detail, discovery, latest, map, and geometry requests exclude it. Publishing the
draft again assigns a new UTC timestamp. Repeating publish on an already published
tour preserves its current timestamp.

## Tour photo API

Photo management applies to both DRAFT and PUBLISHED tours. The local management API is
unauthenticated. Restrict its network access to trusted users until M7.

| Method and path | Request | Success |
| --- | --- | --- |
| `GET /api/management/tours/{id}/photos` | — | 200 with `{coverPhotoId, photos}` |
| `POST /api/management/tours/{id}/photos` | One multipart file part named `file` | 201 with photo metadata |
| `PATCH /api/management/tours/{id}/photos/{photoId}` | Object with any of `caption`, `focalPointX`, `focalPointY` | 200 with photo metadata |
| `DELETE /api/management/tours/{id}/photos/{photoId}` | — | 204 |
| `PUT /api/management/tours/{id}/photos/order` | `{"photoIds":[12,9]}` with the complete current gallery | 200 with updated gallery |
| `PUT /api/management/tours/{id}/cover-photo` | `{"photoId":12}` or `{"photoId":null}` | 200 with updated gallery |

New photos append to the gallery. The first upload to an empty gallery becomes its cover.
Clearing a cover while photos remain keeps it clear on subsequent uploads. Deleting the cover
clears it, and reordering preserves it. A reorder must contain each current photo exactly once.
Deletes and reorders compact positions starting at zero. Photos and a cover are optional for
publication. Photo writes preserve tour publication status and timestamp.

Each management photo contains `id`, `caption`, `displayOrder`, `focalPointX`, `focalPointY`,
`variants` (`large`, `medium`, `thumbnail` relative API URLs), `legacy`, `originalFilename`,
`originalMimeType`, `originalSizeBytes`, `originalWidth`, `originalHeight`, `originalSha256`,
`createdAt` (UTC), and `originalDownloadUrl`. The dimensions describe the orientation-corrected
full-sized primary image before resizing. Focal points are relative to that orientation, with
`(0,0)` at top left and `(1,1)` at bottom right. Each coordinate defaults to `0.5` and must be
a finite number in the inclusive range. PATCH leaves omitted properties alone, clears captions
on `null` (or blank text), and validates captions against the 500-character limit. It never rewrites
image files. Legacy photos have null original metadata and no managed media URLs.

Photo endpoints use `{"message":"..."}` for application errors. Invalid shapes or unknown fields
return 400, missing tours and mismatched or missing photos return 404, stale or incomplete
reorder membership returns 409, size and image resource limits return 413, and invalid images
or editorial values return 422. Busy or unavailable image processing returns 503. Quarkus may
return a framework response for multipart or transport errors. A 500 after DELETE can mean the
record was committed as deleted but its files need reconciliation. Refresh the gallery before
retrying. An upload with an unconfirmed database outcome should also be checked before retrying.

### Media responses

- `GET` and `HEAD /api/management/tours/{id}/photos/{photoId}/{variant}` support `original`,
  `large`, `medium`, and `thumbnail`.
- `GET` and `HEAD /api/tours/{id}/photos/{photoId}/{variant}` serve only `large`, `medium`,
  and `thumbnail` for a photo belonging to a PUBLISHED tour.

Responses use the detected original MIME type or `image/webp`, include `Content-Length`,
and use `Cache-Control: no-store`. Original downloads use an attachment disposition with
an encoded filename. Public requests for originals, draft or deleted photos, unrecognized
variants, and missing or incomplete bundles return 404. Already downloaded copies cannot be
revoked.

Tour detail adds focal points, dimensions and variant links to each photo and retains
`coverPhotoId`. For managed images the compatibility field `imageReference` is the medium
API URL. Legacy absolute HTTP(S) display URLs without credentials, query, or fragment may
still appear in that compatibility field. Legacy filesystem references are never serialized.
Latest and discovery list responses add a nullable `coverPhoto` with `id`, two focal coordinates
and three variant URLs. Public responses omit original metadata and storage keys.

A trusted local operator can call `GET /api/management/photo-reconciliation` only with
photo maintenance enabled. See [storage and recovery](PHOTO_STORAGE.md).
