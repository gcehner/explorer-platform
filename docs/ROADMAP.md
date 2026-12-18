# Roadmap

## Milestone 1 — Foundation

* [ ] Create Quarkus backend
* [ ] Create Next.js frontend
* [ ] Create Java CLI
* [ ] Configure PostgreSQL
* [ ] Configure Docker Compose
* [ ] Add database migrations
* [ ] Add basic CI workflow

## Milestone 2 — Tour Core

* [ ] Implement user model
* [ ] Implement tour model
* [ ] Implement publication lifecycle
* [ ] Add public tour API
* [ ] Add basic tour list page
* [ ] Add tour detail page

## Milestone 3 — CLI GPX Import

* [ ] Upload GPX and normalized data from the CLI through the backend API
* [ ] Store the original GPX through the backend
* [ ] Parse track points in the CLI
* [ ] Calculate tour statistics in the CLI
* [ ] Extract the tour date from GPX timestamps in the CLI
* [ ] Generate the elevation profile in the CLI
* [ ] Generate normalized route geometry in the CLI
* [ ] Generate a downloadable public GPX in the CLI
* [ ] Validate and persist normalized GPX-derived data in the backend

## Milestone 4 — Garmin CLI

* [ ] Authenticate with Garmin Connect
* [ ] Download activity by ID
* [ ] Import downloaded activity into backend
* [ ] Detect duplicate imports
* [ ] Support batch import
* [ ] Create tour draft from activity

## Milestone 5 — Map and Search

* [ ] Display all published tours on a map
* [ ] Display route geometry
* [ ] Filter by region
* [ ] Filter by difficulty
* [ ] Add text search

## Milestone 6 — Photos and Content

* [ ] Upload photos through CLI
* [ ] Generate optimized image variants
* [ ] Select hero image
* [ ] Add ordered gallery
* [ ] Add structured technical descriptions

## Future

### Management interface

* [x] M1 — Tour list, status/search filters, sorting and pagination
* [ ] M2 — Draft tour editing
* [x] M3 — Preview and publication controls
* [x] M4 — Published-tour editing and unpublication
* [ ] M5 — Photo management
  * [x] M5.1 — Private photo storage and processing foundation. See [Photo storage and processing](PHOTO_STORAGE.md).
  * [x] M5.2 — Photo database metadata, API, and media serving.
  * [ ] M5.3–M5.4 — Management UI, public gallery and non-destructive focal point editor.
* [ ] M6 — Tour deletion
* [ ] M7 — Authentication and authorization

* [ ] Multiple users
* [ ] Private tours
* [ ] Additional import providers
* [ ] Mobile application
