import "server-only";

import {
  fetchPublicTourFromBackend,
  type PublishedTourDetail,
} from "@/lib/public-tour-detail";
import type { TourDetail } from "@/lib/tour-types";
import {
  fetchManagementTourPage,
  type ManagementTourListQuery,
  type ManagementTourPage,
} from "@/lib/management-tour-list";

const DEFAULT_BACKEND_URL = "http://localhost:8080";

export class TourApiError extends Error {
  constructor(
    message: string,
    readonly status?: number,
  ) {
    super(message);
    this.name = "TourApiError";
  }
}

export function getBackendBaseUrl(): string {
  const configuredUrl = process.env.EXPLORER_BACKEND_URL ?? DEFAULT_BACKEND_URL;

  try {
    const url = new URL(configuredUrl);
    if (url.protocol !== "http:" && url.protocol !== "https:") {
      throw new Error("Unsupported protocol");
    }
    return url.toString().replace(/\/$/, "");
  } catch {
    throw new TourApiError("EXPLORER_BACKEND_URL must be a valid HTTP(S) URL.");
  }
}

export async function getManagementTour(id: number): Promise<TourDetail> {
  let response: Response;

  try {
    response = await fetch(`${getBackendBaseUrl()}/api/management/tours/${id}`, {
      cache: "no-store",
      headers: { Accept: "application/json" },
    });
  } catch {
    throw new TourApiError(
      "The Explorer backend is unavailable. Start Quarkus and reload this page.",
    );
  }

  if (!response.ok) {
    throw new TourApiError(
      response.status === 404
        ? `Tour ${id} was not found.`
        : `The Explorer backend returned HTTP ${response.status}.`,
      response.status,
    );
  }

  return (await response.json()) as TourDetail;
}

export async function getManagementTours(
  query: ManagementTourListQuery,
): Promise<ManagementTourPage> {
  const result = await fetchManagementTourPage(getBackendBaseUrl(), query);
  if (result.kind === "error") {
    throw new TourApiError(result.message, result.status);
  }
  return result.page;
}

export async function getPublicTour(id: number): Promise<PublishedTourDetail | null> {
  const result = await fetchPublicTourFromBackend(getBackendBaseUrl(), id);
  if (result.kind === "not-found") return null;
  if (result.kind === "error") {
    throw new TourApiError(result.message, result.status);
  }
  return result.tour;
}
