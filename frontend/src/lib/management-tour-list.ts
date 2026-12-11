export type ManagementTourStatus = "DRAFT" | "PUBLISHED";
export type ManagementTourSort =
  | "id"
  | "title"
  | "tourDate"
  | "distance"
  | "totalAscent";
export type SortDirection = "asc" | "desc";

export interface ManagementTourListQuery {
  status?: ManagementTourStatus;
  search?: string;
  sort?: ManagementTourSort;
  direction?: SortDirection;
  page?: number;
  pageSize?: number;
}

export interface ManagementTourSummary {
  id: number;
  title: string | null;
  publicationStatus: ManagementTourStatus;
  tourDate: string | null;
  countryCode: string | null;
  mountainRange: string | null;
  distanceKm: number | null;
  totalAscentMeters: number | null;
  sourceProvider: "GARMIN_CONNECT" | null;
}

export interface ManagementTourPage {
  items: ManagementTourSummary[];
  page: number;
  pageSize: number;
  totalItems: number;
  totalPages: number;
  counts: {
    all: number;
    drafts: number;
    published: number;
  };
}

export type ManagementTourFetchResult =
  | { kind: "success"; page: ManagementTourPage }
  | { kind: "error"; message: string; status?: number };

const STATUSES = new Set(["DRAFT", "PUBLISHED"]);
const SORTS = new Set(["id", "title", "tourDate", "distance", "totalAscent"]);
const DIRECTIONS = new Set(["asc", "desc"]);

export function buildManagementTourQuery(query: ManagementTourListQuery): string {
  const parameters = new URLSearchParams();
  if (query.status) parameters.set("status", query.status);
  if (query.search?.trim()) parameters.set("search", query.search.trim());
  if (query.sort) parameters.set("sort", query.sort);
  if (query.direction) parameters.set("direction", query.direction);
  if (query.page !== undefined) parameters.set("page", String(query.page));
  if (query.pageSize !== undefined) parameters.set("pageSize", String(query.pageSize));
  return parameters.toString();
}

export function managementTourListHref(query: ManagementTourListQuery): string {
  const parameters = buildManagementTourQuery(query);
  return parameters ? `/management/tours?${parameters}` : "/management/tours";
}

export function managementTourHref(id: number): string {
  if (!Number.isSafeInteger(id) || id < 1) {
    throw new Error("Management tour links require a positive tour ID.");
  }
  return `/management/tours/${id}`;
}

export function parseManagementTourPage(value: unknown): ManagementTourPage {
  if (!isRecord(value) || !Array.isArray(value.items) || !isRecord(value.counts)) {
    throw new Error("Invalid management tour list response.");
  }

  return {
    items: value.items.map(parseSummary),
    page: positiveInteger(value.page, "page"),
    pageSize: positiveInteger(value.pageSize, "pageSize"),
    totalItems: nonNegativeInteger(value.totalItems, "totalItems"),
    totalPages: nonNegativeInteger(value.totalPages, "totalPages"),
    counts: {
      all: nonNegativeInteger(value.counts.all, "counts.all"),
      drafts: nonNegativeInteger(value.counts.drafts, "counts.drafts"),
      published: nonNegativeInteger(value.counts.published, "counts.published"),
    },
  };
}

export async function fetchManagementTourPage(
  baseUrl: string,
  query: ManagementTourListQuery,
  fetchImplementation: typeof fetch = fetch,
): Promise<ManagementTourFetchResult> {
  const parameters = buildManagementTourQuery(query);
  const url = `${baseUrl}/api/management/tours${parameters ? `?${parameters}` : ""}`;

  let response: Response;
  try {
    response = await fetchImplementation(url, {
      cache: "no-store",
      headers: { Accept: "application/json" },
    });
  } catch {
    return { kind: "error", message: "Explorer backend ni dosegljiv." };
  }

  if (!response.ok) {
    return {
      kind: "error",
      message: `Explorer backend je vrnil HTTP ${response.status}.`,
      status: response.status,
    };
  }

  try {
    return { kind: "success", page: parseManagementTourPage(await response.json()) };
  } catch {
    return { kind: "error", message: "Explorer backend je vrnil neveljaven odgovor." };
  }
}

export function parseManagementQuery(
  values: Record<string, string | string[] | undefined>,
): ManagementTourListQuery {
  const status = first(values.status);
  const sort = first(values.sort);
  const direction = first(values.direction);
  return {
    ...(STATUSES.has(status ?? "") ? { status: status as ManagementTourStatus } : {}),
    ...(first(values.search)?.trim() ? { search: first(values.search)?.trim() } : {}),
    ...(SORTS.has(sort ?? "") ? { sort: sort as ManagementTourSort } : {}),
    ...(DIRECTIONS.has(direction ?? "") ? { direction: direction as SortDirection } : {}),
    page: parsePositiveInteger(first(values.page)) ?? 1,
    pageSize: parsePositiveInteger(first(values.pageSize)) ?? 25,
  };
}

export function managementStatusLabel(status: ManagementTourStatus): string {
  return status === "DRAFT" ? "Osnutek" : "Objavljena";
}

function parseSummary(value: unknown): ManagementTourSummary {
  if (!isRecord(value) || !Number.isSafeInteger(value.id) || Number(value.id) < 1) {
    throw new Error("Invalid management tour summary.");
  }
  if (!STATUSES.has(String(value.publicationStatus))) {
    throw new Error("Invalid management tour status.");
  }
  if (value.sourceProvider !== null && value.sourceProvider !== "GARMIN_CONNECT") {
    throw new Error("Invalid management tour source provider.");
  }

  return {
    id: Number(value.id),
    title: nullableString(value.title),
    publicationStatus: value.publicationStatus as ManagementTourStatus,
    tourDate: nullableDate(value.tourDate),
    countryCode: nullableString(value.countryCode),
    mountainRange: nullableString(value.mountainRange),
    distanceKm: nullableFiniteNumber(value.distanceKm),
    totalAscentMeters: nullableFiniteNumber(value.totalAscentMeters),
    sourceProvider: value.sourceProvider,
  };
}

function nullableString(value: unknown): string | null {
  if (value === null) return null;
  if (typeof value !== "string") throw new Error("Invalid optional string.");
  return value;
}

function nullableDate(value: unknown): string | null {
  const parsed = nullableString(value);
  if (parsed !== null && !/^\d{4}-\d{2}-\d{2}$/.test(parsed)) {
    throw new Error("Invalid optional date.");
  }
  return parsed;
}

function nullableFiniteNumber(value: unknown): number | null {
  if (value === null) return null;
  if (typeof value !== "number" || !Number.isFinite(value)) {
    throw new Error("Invalid optional number.");
  }
  return value;
}

function positiveInteger(value: unknown, field: string): number {
  const parsed = nonNegativeInteger(value, field);
  if (parsed < 1) throw new Error(`Invalid ${field}.`);
  return parsed;
}

function nonNegativeInteger(value: unknown, field: string): number {
  if (!Number.isSafeInteger(value) || Number(value) < 0) {
    throw new Error(`Invalid ${field}.`);
  }
  return Number(value);
}

function parsePositiveInteger(value: string | undefined): number | null {
  if (!value || !/^\d+$/.test(value)) return null;
  const parsed = Number(value);
  return Number.isSafeInteger(parsed) && parsed > 0 ? parsed : null;
}

function first(value: string | string[] | undefined): string | undefined {
  return Array.isArray(value) ? value[0] : value;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}
