import type {
  BikeType,
  DurationRange,
  ElevationProfileSample,
  ExposureRating,
  Photo,
  RouteGeometry,
  RouteType,
  StartLocation,
  SurfaceShare,
  SurfaceType,
  TechnicalDifficulty,
  TourDetail,
  TourStatistics,
} from "@/lib/tour-types";

export type PublishedTourDetail = TourDetail & {
  title: string;
  publicationStatus: "PUBLISHED";
  publishedAt: string;
};

export type PublicTourFetchResult =
  | { kind: "success"; tour: PublishedTourDetail }
  | { kind: "not-found" }
  | { kind: "error"; message: string; status?: number };

const TECHNICAL_DIFFICULTIES = new Set<TechnicalDifficulty>([
  "S0",
  "S1",
  "S2",
  "S3",
  "S4",
  "S5",
]);
const EXPOSURE_RATINGS = new Set<ExposureRating>(["E1", "E2", "E3", "E4"]);
const ROUTE_TYPES = new Set<RouteType>(["LOOP", "POINT_TO_POINT"]);
const BIKE_TYPES = new Set<BikeType>(["GRAVEL", "XC", "ALL_MOUNTAIN", "ENDURO"]);
const SURFACE_TYPES = new Set<SurfaceType>([
  "ASPHALT",
  "GRAVEL",
  "FOREST_ROAD",
  "SINGLETRACK",
  "DOUBLETRACK",
]);

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}

function isFiniteNumber(value: unknown): value is number {
  return typeof value === "number" && Number.isFinite(value);
}

function nullableString(value: unknown): string | null {
  if (value === null) return null;
  if (typeof value !== "string") throw new Error("Invalid tour text field.");
  return value;
}

function nullableNumber(value: unknown): number | null {
  if (value === null) return null;
  if (!isFiniteNumber(value)) throw new Error("Invalid tour numeric field.");
  return value;
}

function nullableDate(value: unknown): string | null {
  if (value === null) return null;
  if (typeof value !== "string" || !/^\d{4}-\d{2}-\d{2}$/.test(value)) return null;
  return Number.isNaN(Date.parse(`${value}T00:00:00Z`)) ? null : value;
}

function nullableEnum<T extends string>(value: unknown, values: Set<T>): T | null {
  return typeof value === "string" && values.has(value as T) ? (value as T) : null;
}

function parseStartLocation(value: unknown): StartLocation | null {
  if (!isRecord(value)) return null;
  if (
    typeof value.name !== "string" ||
    !isFiniteNumber(value.latitude) ||
    !isFiniteNumber(value.longitude) ||
    value.latitude < -90 ||
    value.latitude > 90 ||
    value.longitude < -180 ||
    value.longitude > 180
  ) {
    return null;
  }
  return {
    name: value.name,
    latitude: value.latitude,
    longitude: value.longitude,
  };
}

function parseStatistics(value: unknown): TourStatistics | null {
  if (!isRecord(value)) return null;
  const fields = [
    value.distanceKm,
    value.totalAscentMeters,
    value.totalDescentMeters,
    value.lowestPointMeters,
    value.highestPointMeters,
  ];
  if (!fields.every(isFiniteNumber)) return null;
  return {
    distanceKm: value.distanceKm as number,
    totalAscentMeters: value.totalAscentMeters as number,
    totalDescentMeters: value.totalDescentMeters as number,
    lowestPointMeters: value.lowestPointMeters as number,
    highestPointMeters: value.highestPointMeters as number,
  };
}

function parseDuration(value: unknown): DurationRange | null {
  if (
    !isRecord(value) ||
    !isFiniteNumber(value.minimumHours) ||
    !isFiniteNumber(value.maximumHours)
  ) {
    return null;
  }
  return {
    minimumHours: value.minimumHours,
    maximumHours: value.maximumHours,
  };
}

function parseElevationProfile(value: unknown): ElevationProfileSample[] {
  if (!Array.isArray(value)) return [];
  return value.flatMap((sample) => {
    if (
      !isRecord(sample) ||
      !isFiniteNumber(sample.distanceKm) ||
      !isFiniteNumber(sample.elevationMeters) ||
      sample.distanceKm < 0
    ) {
      return [];
    }
    return [{ distanceKm: sample.distanceKm, elevationMeters: sample.elevationMeters }];
  });
}

function parseRouteGeometry(value: unknown): RouteGeometry | null {
  if (!isRecord(value) || value.type !== "LineString" || !Array.isArray(value.coordinates)) {
    return null;
  }
  const coordinates = value.coordinates.flatMap((position) => {
    if (
      !Array.isArray(position) ||
      !isFiniteNumber(position[0]) ||
      !isFiniteNumber(position[1]) ||
      position[0] < -180 ||
      position[0] > 180 ||
      position[1] < -90 ||
      position[1] > 90
    ) {
      return [];
    }
    return [[position[0], position[1]]];
  });
  return coordinates.length >= 2 ? { type: "LineString", coordinates } : null;
}

function parseBikeTypes(value: unknown): BikeType[] {
  if (!Array.isArray(value)) return [];
  return value.filter((item): item is BikeType =>
    typeof item === "string" && BIKE_TYPES.has(item as BikeType));
}

function parseSurfaceComposition(value: unknown): SurfaceShare[] {
  if (!Array.isArray(value)) return [];
  return value.flatMap((share) => {
    if (
      !isRecord(share) ||
      typeof share.surfaceType !== "string" ||
      !SURFACE_TYPES.has(share.surfaceType as SurfaceType) ||
      !isFiniteNumber(share.percentage) ||
      share.percentage < 0 ||
      share.percentage > 100
    ) {
      return [];
    }
    return [{
      surfaceType: share.surfaceType as SurfaceType,
      percentage: share.percentage,
    }];
  });
}

function parsePhotos(value: unknown): Photo[] {
  if (!Array.isArray(value)) return [];
  return value.flatMap((photo) => {
    if (
      !isRecord(photo) ||
      !Number.isSafeInteger(photo.id) ||
      typeof photo.imageReference !== "string" ||
      (photo.caption !== null && typeof photo.caption !== "string") ||
      !Number.isSafeInteger(photo.displayOrder)
    ) {
      return [];
    }
    return [{
      id: photo.id as number,
      imageReference: photo.imageReference,
      caption: photo.caption as string | null,
      displayOrder: photo.displayOrder as number,
    }];
  });
}

export function parsePublicTourId(value: string): number | null {
  if (!/^[1-9]\d*$/.test(value)) return null;
  const id = Number(value);
  return Number.isSafeInteger(id) ? id : null;
}

export function publicTourHref(id: number): string {
  if (!Number.isSafeInteger(id) || id <= 0) {
    throw new Error("A positive tour ID is required.");
  }
  return `/mtb/${id}`;
}

export function parsePublicTourDetail(value: unknown): PublishedTourDetail {
  if (
    !isRecord(value) ||
    !Number.isSafeInteger(value.id) ||
    (value.id as number) <= 0 ||
    typeof value.title !== "string" ||
    value.title.trim() === "" ||
    value.publicationStatus !== "PUBLISHED" ||
    typeof value.publishedAt !== "string" ||
    value.publishedAt.trim() === ""
  ) {
    throw new Error("Invalid published tour response.");
  }

  return {
    ...parseTourPresentation(value, value.id as number, "PUBLISHED"),
    title: value.title,
    publicationStatus: "PUBLISHED",
    publishedAt: value.publishedAt,
  };
}

export function parseManagementPreview(value: unknown, id: number): TourDetail {
  if (!isRecord(value) || value.id !== id ||
      (value.publicationStatus !== "DRAFT" && value.publicationStatus !== "PUBLISHED")) {
    throw new Error("Invalid management tour response.");
  }

  return parseTourPresentation(value, id, value.publicationStatus);
}

function parseTourPresentation(
  value: Record<string, unknown>, id: number, publicationStatus: TourDetail["publicationStatus"],
): TourDetail {
  return {
    id,
    title: nullableString(value.title),
    mountainRange: nullableString(value.mountainRange),
    countryCode: nullableString(value.countryCode),
    startLocation: parseStartLocation(value.startLocation),
    shortDescription: nullableString(value.shortDescription),
    technicalDescription: nullableString(value.technicalDescription),
    statistics: parseStatistics(value.statistics),
    estimatedDuration: parseDuration(value.estimatedDuration),
    tourDate: nullableDate(value.tourDate),
    technicalDifficulty: nullableEnum(value.technicalDifficulty, TECHNICAL_DIFFICULTIES),
    physicalDifficulty: nullableNumber(value.physicalDifficulty),
    exposureRating: nullableEnum(value.exposureRating, EXPOSURE_RATINGS),
    scenicRating: nullableNumber(value.scenicRating),
    carryingPercentage: nullableNumber(value.carryingPercentage),
    routeType: nullableEnum(value.routeType, ROUTE_TYPES),
    recommendedBikeTypes: parseBikeTypes(value.recommendedBikeTypes),
    surfaceComposition: parseSurfaceComposition(value.surfaceComposition),
    publicationStatus,
    publishedAt: nullableString(value.publishedAt),
    elevationProfile: parseElevationProfile(value.elevationProfile),
    routeGeometry: parseRouteGeometry(value.routeGeometry),
    photos: parsePhotos(value.photos),
    coverPhotoId: nullableNumber(value.coverPhotoId),
    youtubeVideoId: nullableString(value.youtubeVideoId),
  };
}

export async function fetchPublicTourFromBackend(
  backendBaseUrl: string,
  id: number,
  fetchImplementation: typeof fetch = fetch,
): Promise<PublicTourFetchResult> {
  let response: Response;
  try {
    response = await fetchImplementation(`${backendBaseUrl}/api/tours/${id}`, {
      cache: "no-store",
      headers: { Accept: "application/json" },
    });
  } catch {
    return {
      kind: "error",
      message: "The Explorer backend is unavailable.",
    };
  }

  if (response.status === 404) return { kind: "not-found" };
  if (!response.ok) {
    return {
      kind: "error",
      message: `The Explorer backend returned HTTP ${response.status}.`,
      status: response.status,
    };
  }

  try {
    return { kind: "success", tour: parsePublicTourDetail(await response.json()) };
  } catch {
    return {
      kind: "error",
      message: "The Explorer backend returned an invalid tour response.",
      status: response.status,
    };
  }
}
