# Explorer Frontend

The Explorer frontend uses Next.js App Router, React, TypeScript, Tailwind CSS and MapLibre GL JS.

The local management area starts with the complete tour list:

```text
http://localhost:3000/management/tours
```

It supports status filtering, title/ID search, deterministic sorting and server-side pagination.
Both drafts and published tours link to the existing dynamic management page:

```text
http://localhost:3000/management/tours/{id}
```

Each tour opens in view mode. **Uredi** enables the same form for drafts and published tours. **Prekliči** restores the last saved values and **Shrani** sends changed editorial fields through a development-only server action. GPS statistics are read-only. Published tours link to their public detail page with **Javna stran**. Published edits must pass publication validation and keep their original publication timestamp. **Umakni objavo** opens a confirmation dialog and returns the tour to draft after the backend confirms. A draft can be published again through **Objavi**. In View mode, **Predogled** opens the latest saved tour in a separate tab at /management/tours/[id]/preview. It shares the public detail presentation and reads the management endpoint server-side. The preview also supports published tours via its direct URL. It uses uncached data and is marked noindex.

**Objavi** checks the saved draft and lists missing publication requirements. A ready draft requires explicit confirmation. Quarkus performs final validation and sets the publication timestamp. After success, the form stays in View mode and displays the public link. M5 will add photo management within this form.

The management layout, preview route, save action, and publication and unpublication actions reject production access. Keep the unauthenticated management API on a trusted local network.

## Local prerequisites

- Node.js and npm
- Explorer's Quarkus backend running locally
- A tour with a positive integer ID available from `GET http://localhost:8080/api/management/tours/{id}`

The backend URL uses the server-only `EXPLORER_BACKEND_URL` variable. Do not rename it with a `NEXT_PUBLIC_` prefix.

## Public MTB discovery

The public `/mtb` page loads published tour summaries through the narrow same-origin
`GET /api/tours` route handler. The handler forwards only the documented public-list query
parameters to Quarkus; it does not proxy `/api/management`.

The first valid bounds reported by the MapLibre map are serialized as
`west,south,east,north` and remain the fixed geographic scope for list requests during Phase 4A.
Changing the map viewport does not refresh the list yet. Country, technical difficulty, distance
and ascent filters use the corresponding backend parameters. Results use the backend's opaque
cursor and a page size of 24.

Current limitations:

- area or mountain-range filtering is not supported by the public API and remains disabled;
- map clusters, route geometry and viewport-driven refresh remain Phase 4B work.

Published-tour cards on the homepage and `/mtb` link to `/mtb/{id}`. The public detail route loads
only `GET /api/tours/{id}` on the server, returns a genuine 404 for missing or unpublished tours,
and renders the stored route geometry and elevation profile without using the management API.

The homepage `NOVE TURE` section separately requests
`GET /api/tours/latest?limit=6`. These results cover the entire published catalog and never depend
on the homepage map viewport. Homepage statistics remain intentionally unavailable because the
latest six tours are not global aggregates.

## Start on Windows CMD

From the repository root:

```cmd
cd /d C:\Projects\explorer-platform\frontend
copy .env.example .env.local
npm install
npm run dev
```

Then open `http://localhost:3000/management/tours`. You can open any available tour from the list.

To use a different local backend, edit `EXPLORER_BACKEND_URL` in `.env.local`. The browser never receives this value; the Next.js server fetches the tour and passes only the response data to the page.

## Development basemap

Local development uses the OpenFreeMap Liberty style by default:

```text
https://tiles.openfreemap.org/styles/liberty
```

It is an OpenStreetMap-based vector basemap rendered with MapLibre GL JS. MapLibre's attribution control remains enabled so the attribution included by the style is displayed. OpenFreeMap is a development default, not a production tile-provider commitment.

Override the MapLibre-compatible style URL in `.env.local` when needed:

```text
NEXT_PUBLIC_MAP_STYLE_URL=https://tiles.openfreemap.org/styles/liberty
```

Review the provider's current usage terms before deployment: https://openfreemap.org/tos/

## Verification

```cmd
npm run lint
npm test
npm run typecheck
npm run build
```

The production build intentionally serves a 404 for the complete `/management` route tree until
authentication is implemented. This frontend restriction does not secure the unauthenticated
Quarkus management API; keep that API limited to trusted local networks.
