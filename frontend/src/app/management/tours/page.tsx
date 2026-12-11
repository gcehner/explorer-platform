import type { Metadata } from "next";
import Link from "next/link";

import {
  managementStatusLabel,
  managementTourHref,
  managementTourListHref,
  parseManagementQuery,
  type ManagementTourListQuery,
  type ManagementTourSort,
} from "@/lib/management-tour-list";
import { getManagementTours, TourApiError } from "@/lib/tour-api";
import { formatCountry, formatDecimal, formatInteger } from "@/lib/tour-format";

export const metadata: Metadata = {
  title: "Upravljanje tur",
};

export const instant = false;

function queryHref(
  query: ManagementTourListQuery,
  changes: Partial<ManagementTourListQuery>,
): string {
  return managementTourListHref({ ...query, ...changes });
}

function SortLink({
  field,
  label,
  query,
}: Readonly<{
  field: ManagementTourSort;
  label: string;
  query: ManagementTourListQuery;
}>) {
  const active = (query.sort ?? "id") === field;
  const currentDirection = query.direction ?? "desc";
  const direction = active && currentDirection === "asc" ? "desc" : "asc";
  return (
    <Link
      className={`inline-flex rounded py-1 font-semibold underline-offset-4 hover:underline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--color-mtb-dark)] ${active ? "text-[var(--color-mtb-dark)] underline" : "text-stone-600"}`}
      href={queryHref(query, { sort: field, direction, page: 1 })}
      aria-label={`${label}, razvrsti ${direction === "asc" ? "naraščajoče" : "padajoče"}`}
    >
      {label}
    </Link>
  );
}

function formatDate(value: string | null): string {
  if (!value) return "—";
  return new Intl.DateTimeFormat("sl-SI", {
    dateStyle: "medium",
    timeZone: "UTC",
  }).format(new Date(`${value}T00:00:00Z`));
}

export default async function ManagementToursPage({
  searchParams,
}: Readonly<{
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}>) {
  const query = parseManagementQuery(await searchParams);

  let result;
  try {
    result = await getManagementTours(query);
  } catch (error) {
    const message = error instanceof TourApiError
      ? error.message
      : error instanceof Error
        ? error.message
        : "Pri nalaganju tur je prišlo do nepričakovane napake.";
    return (
      <main className="mx-auto flex min-h-[calc(100vh-64px)] w-[min(760px,92vw)] items-center py-10">
        <section className="w-full rounded-2xl border border-red-200 bg-white p-7 shadow-[var(--surface-shadow)]">
          <p className="text-sm font-bold tracking-wide text-red-700 uppercase">Seznama ni mogoče naložiti</p>
          <h1 className="mt-2 text-3xl font-bold">Upravljanje tur</h1>
          <p className="mt-4 leading-7 text-stone-600">{message}</p>
          <Link className="mt-6 inline-flex rounded-lg bg-[var(--color-mtb-dark)] px-4 py-2.5 font-semibold text-white" href={managementTourListHref(query)}>
            Poskusi znova
          </Link>
        </section>
      </main>
    );
  }

  const hasCriteria = Boolean(query.status || query.search);
  const location = (countryCode: string | null, mountainRange: string | null) => {
    const parts = [
      countryCode ? formatCountry(countryCode) : null,
      mountainRange,
    ].filter(Boolean);
    return parts.length ? parts.join(" / ") : "—";
  };

  return (
    <main className="mx-auto w-[min(1500px,96vw)] py-7 sm:py-9">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <p className="text-sm font-bold tracking-[0.1em] text-[var(--color-mtb)] uppercase">Lokalno upravljanje</p>
          <h1 className="mt-1 text-3xl font-bold tracking-[-0.025em] sm:text-4xl">Upravljanje tur</h1>
          <p className="mt-2 text-stone-600">Pregled uvoženih osnutkov in objavljenih MTB tur.</p>
        </div>
        <span className="rounded-full border border-amber-300 bg-amber-50 px-3 py-1.5 text-sm font-semibold text-amber-900">
          Samo lokalni razvoj
        </span>
      </div>

      <section className="mt-6 rounded-2xl border border-[var(--color-border)] bg-white p-4 shadow-[var(--surface-shadow)] sm:p-5" aria-label="Filtri tur">
        <div className="flex flex-wrap gap-2">
          {[
            { label: "Vse", status: undefined },
            { label: "Osnutki", status: "DRAFT" as const },
            { label: "Objavljene", status: "PUBLISHED" as const },
          ].map((filter) => {
            const active = query.status === filter.status || (!query.status && !filter.status);
            return (
              <Link
                key={filter.label}
                className={`rounded-lg px-4 py-2 text-sm font-semibold ${active ? "bg-[var(--color-mtb-dark)] text-white" : "border border-[var(--color-border)] text-stone-700 hover:bg-stone-50"}`}
                href={queryHref(query, { status: filter.status, page: 1 })}
                aria-current={active ? "page" : undefined}
              >
                {filter.label}
              </Link>
            );
          })}
        </div>
        <form className="mt-4 flex flex-col gap-3 sm:flex-row" action="/management/tours" method="get" role="search">
          {query.status ? <input type="hidden" name="status" value={query.status} /> : null}
          {query.sort ? <input type="hidden" name="sort" value={query.sort} /> : null}
          {query.direction ? <input type="hidden" name="direction" value={query.direction} /> : null}
          <input type="hidden" name="pageSize" value={query.pageSize} />
          <label className="sr-only" htmlFor="management-tour-search">Poišči turo</label>
          <input
            id="management-tour-search"
            name="search"
            type="search"
            defaultValue={query.search ?? ""}
            placeholder="Poišči turo ..."
            className="min-h-11 min-w-0 flex-1 rounded-lg border border-[var(--color-border)] bg-white px-4 text-base outline-none focus:border-[var(--color-mtb)] focus:ring-2 focus:ring-[var(--color-mtb)]/20"
          />
          <button className="min-h-11 rounded-lg bg-[var(--color-mtb-dark)] px-5 font-semibold text-white hover:bg-[#274710]" type="submit">Poišči</button>
          {hasCriteria ? (
            <Link className="inline-flex min-h-11 items-center justify-center rounded-lg border border-[var(--color-border)] px-5 font-semibold text-stone-700 hover:bg-stone-50" href="/management/tours">
              Počisti
            </Link>
          ) : null}
        </form>
      </section>

      <section className="mt-6 overflow-hidden rounded-2xl border border-[var(--color-border)] bg-white shadow-[var(--surface-shadow)]" aria-labelledby="tour-table-title">
        <div className="border-b border-[var(--color-border)] px-5 py-4">
          <h2 id="tour-table-title" className="text-xl font-bold">Ture</h2>
        </div>
        {result.items.length ? (
          <div className="max-w-full overflow-x-auto">
            <table className="w-full min-w-[1120px] border-collapse text-left text-sm">
              <thead className="bg-[#f7f8f5]">
                <tr className="border-b border-[var(--color-border)]">
                  <th className="px-4 py-3" aria-sort={(query.sort ?? "id") === "id" ? (query.direction ?? "desc") === "asc" ? "ascending" : "descending" : "none"}><SortLink field="id" label="ID" query={query} /></th>
                  <th className="px-4 py-3" aria-sort={query.sort === "title" ? query.direction === "asc" ? "ascending" : "descending" : "none"}><SortLink field="title" label="Naziv ture" query={query} /></th>
                  <th className="px-4 py-3" aria-sort={query.sort === "tourDate" ? query.direction === "asc" ? "ascending" : "descending" : "none"}><SortLink field="tourDate" label="Datum ture" query={query} /></th>
                  <th className="px-4 py-3 font-semibold text-stone-600">Država / Gorovje</th>
                  <th className="px-4 py-3" aria-sort={query.sort === "distance" ? query.direction === "asc" ? "ascending" : "descending" : "none"}><SortLink field="distance" label="Razdalja" query={query} /></th>
                  <th className="px-4 py-3" aria-sort={query.sort === "totalAscent" ? query.direction === "asc" ? "ascending" : "descending" : "none"}><SortLink field="totalAscent" label="Vzpon" query={query} /></th>
                  <th className="px-4 py-3 font-semibold text-stone-600">Vir</th>
                  <th className="px-4 py-3 font-semibold text-stone-600">Status</th>
                  <th className="px-4 py-3 font-semibold text-stone-600">Dejanja</th>
                </tr>
              </thead>
              <tbody>
                {result.items.map((tour) => {
                  const title = tour.title?.trim() || "Neimenovana tura";
                  return (
                    <tr key={tour.id} className="border-b border-stone-100 last:border-0 hover:bg-[#fafbf8]">
                      <td className="px-4 py-4 font-mono text-stone-500">{tour.id}</td>
                      <td className="px-4 py-4"><Link className="font-semibold text-[var(--color-mtb-dark)] hover:underline" href={managementTourHref(tour.id)}>{title}</Link></td>
                      <td className="px-4 py-4 whitespace-nowrap">{formatDate(tour.tourDate)}</td>
                      <td className="px-4 py-4">{location(tour.countryCode, tour.mountainRange)}</td>
                      <td className="px-4 py-4 whitespace-nowrap">{tour.distanceKm === null ? "—" : `${formatDecimal(tour.distanceKm)} km`}</td>
                      <td className="px-4 py-4 whitespace-nowrap">{tour.totalAscentMeters === null ? "—" : `${formatInteger(tour.totalAscentMeters)} m`}</td>
                      <td className="px-4 py-4">{tour.sourceProvider === "GARMIN_CONNECT" ? "Garmin Connect" : "—"}</td>
                      <td className="px-4 py-4">
                        <span className={`inline-flex rounded-full px-2.5 py-1 text-xs font-bold ${tour.publicationStatus === "PUBLISHED" ? "bg-emerald-100 text-emerald-800" : "bg-amber-100 text-amber-900"}`}>
                          {managementStatusLabel(tour.publicationStatus)}
                        </span>
                      </td>
                      <td className="px-4 py-4">
                        <div className="flex items-center gap-3 whitespace-nowrap">
                          <Link className="font-semibold text-[var(--color-mtb-dark)] hover:underline" href={managementTourHref(tour.id)}>Upravljaj</Link>
                          {tour.publicationStatus === "PUBLISHED" ? <Link className="font-semibold text-stone-600 hover:underline" href={`/mtb/${tour.id}`}>Javni pogled</Link> : null}
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        ) : (
          <div className="px-6 py-16 text-center">
            <h3 className="text-xl font-bold">{hasCriteria ? "Ni ustreznih tur" : "Ni uvoženih tur"}</h3>
            <p className="mt-2 text-stone-500">{hasCriteria ? "Spremenite iskalni niz ali izbrani status." : "Seznam bo prikazal ture po prvem uspešnem uvozu."}</p>
          </div>
        )}
      </section>

      <nav className="mt-5 flex flex-wrap items-center justify-between gap-3" aria-label="Oštevilčenje strani">
        <span className="text-sm text-stone-600">
          {formatInteger(result.totalItems)} zadetkov · {result.totalPages ? `Stran ${result.page} od ${result.totalPages}` : "Ni strani"}
        </span>
        <div className="flex gap-2">
          {result.page > 1 ? <Link className="rounded-lg border border-[var(--color-border)] bg-white px-4 py-2 font-semibold hover:bg-stone-50" href={queryHref(query, { page: result.page - 1 })}>Prejšnja</Link> : null}
          {result.page < result.totalPages ? <Link className="rounded-lg border border-[var(--color-border)] bg-white px-4 py-2 font-semibold hover:bg-stone-50" href={queryHref(query, { page: result.page + 1 })}>Naslednja</Link> : null}
        </div>
      </nav>
    </main>
  );
}
