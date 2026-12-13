import Link from "next/link";

import { ElevationProfile } from "@/components/elevation-profile";
import { TourGallery } from "@/components/tour-gallery";
import { TourMap } from "@/components/tour-map";
import { findPublicCoverPhoto, getPublicTourPhotos } from "@/lib/tour-media";
import {
  formatBikeType,
  formatCountry,
  formatDecimal,
  formatInteger,
  formatRouteType,
} from "@/lib/tour-format";
import type { TourDetail } from "@/lib/tour-types";

const DEFAULT_MAP_STYLE_URL = "https://tiles.openfreemap.org/styles/liberty";

function Card({
  children,
  className = "",
}: Readonly<{ children: React.ReactNode; className?: string }>) {
  return (
    <article className={`rounded-2xl border border-[var(--color-border)] bg-white p-5 shadow-[var(--surface-shadow)] sm:p-6 ${className}`}>
      {children}
    </article>
  );
}

function Fact({ label, value }: Readonly<{ label: string; value: string }>) {
  return (
    <div className="min-w-0">
      <dt className="text-sm text-stone-500">{label}</dt>
      <dd className="mt-1 break-words font-bold text-[var(--color-foreground)]">{value}</dd>
    </div>
  );
}

function formatDuration(tour: TourDetail): string | null {
  if (!tour.estimatedDuration) return null;
  const { minimumHours, maximumHours } = tour.estimatedDuration;
  return minimumHours === maximumHours
    ? `${formatDecimal(minimumHours)} h`
    : `${formatDecimal(minimumHours)}–${formatDecimal(maximumHours)} h`;
}

function formatTourDate(value: string): string {
  return new Intl.DateTimeFormat("sl-SI", {
    dateStyle: "long",
    timeZone: "UTC",
  }).format(new Date(`${value}T00:00:00Z`));
}

export function TourDetailView({ tour, managementHref }: {
  tour: TourDetail;
  managementHref?: string;
}) {
  const title = tour.title || "Neimenovana tura";
  const statistics = tour.statistics;
  const duration = formatDuration(tour);
  const mapStyleUrl =
    process.env.NEXT_PUBLIC_MAP_STYLE_URL?.trim() || DEFAULT_MAP_STYLE_URL;
  const locationParts = [
    tour.mountainRange,
    tour.countryCode ? formatCountry(tour.countryCode) : null,
  ].filter(Boolean) as string[];
  const heroMetrics = [
    statistics ? `${formatDecimal(statistics.distanceKm)} km` : null,
    statistics ? `${formatInteger(statistics.totalAscentMeters)} m vzpona` : null,
    duration,
    tour.technicalDifficulty ? `Spust ${tour.technicalDifficulty}` : null,
    tour.routeType ? formatRouteType(tour.routeType) : null,
  ].filter(Boolean) as string[];
  const facts = [
    tour.startLocation ? { label: "Izhodišče", value: tour.startLocation.name } : null,
    statistics ? { label: "Skupni spust", value: `${formatInteger(statistics.totalDescentMeters)} m` } : null,
    statistics ? { label: "Najvišja točka", value: `${formatInteger(statistics.highestPointMeters)} m` } : null,
    statistics ? { label: "Najnižja točka", value: `${formatInteger(statistics.lowestPointMeters)} m` } : null,
    tour.recommendedBikeTypes.length
      ? { label: "Priporočeno kolo", value: tour.recommendedBikeTypes.map(formatBikeType).join(", ") }
      : null,
    tour.physicalDifficulty !== null
      ? { label: "Fizična težavnost", value: `${tour.physicalDifficulty} / 5` }
      : null,
    tour.exposureRating ? { label: "Izpostavljenost", value: tour.exposureRating } : null,
    tour.scenicRating !== null ? { label: "Razglednost", value: `${tour.scenicRating} / 5` } : null,
    tour.carryingPercentage !== null
      ? { label: "Delež prenašanja", value: `${tour.carryingPercentage} %` }
      : null,
    tour.tourDate ? { label: "Datum ture", value: formatTourDate(tour.tourDate) } : null,
  ].filter(Boolean) as { label: string; value: string }[];
  const hasDescription = Boolean(tour.shortDescription || tour.technicalDescription);
  const hasElevationProfile = tour.elevationProfile.length >= 2;
  const publicPhotos = getPublicTourPhotos(tour.photos);
  const coverPhoto = findPublicCoverPhoto(publicPhotos, tour.coverPhotoId);
  const overviewColumns = hasDescription && facts.length
    ? "lg:grid-cols-[minmax(0,3fr)_minmax(0,2fr)]"
    : "lg:grid-cols-1";

  return (
    <main className="pb-14">
      {managementHref ? (
        <aside className="border-b border-[var(--color-border)] bg-white py-3 text-sm text-stone-700">
          <div className="site-container flex flex-wrap items-center justify-between gap-2">
            <p><strong>Predogled ture</strong> · Samo za upravljanje</p>
            <Link className="font-semibold text-[var(--color-mtb-dark)] underline" href={managementHref}>
              Nazaj na upravljanje ture
            </Link>
          </div>
        </aside>
      ) : (
        <nav className="flex min-h-11 items-center border-b border-[#eef1ed] bg-white px-5 text-xs text-[var(--color-muted)] sm:px-7" aria-label="Navigacijska pot">
          <Link className="hover:text-[var(--color-mtb-dark)] hover:underline" href="/">Domov</Link>
          <span className="px-2" aria-hidden="true">/</span>
          <Link className="hover:text-[var(--color-mtb-dark)] hover:underline" href="/mtb">MTB</Link>
          <span className="px-2" aria-hidden="true">/</span>
          <span className="truncate" aria-current="page">{title}</span>
        </nav>
      )}

      <div className="site-container">
        {managementHref ? <div className="h-6" aria-hidden="true" /> : (
          <div className="flex min-h-14 items-center">
            <Link className="rounded-md text-sm font-semibold text-[var(--color-mtb-dark)] underline-offset-4 hover:underline focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-[var(--color-mtb-dark)]" href="/mtb">
              Nazaj na MTB ture
            </Link>
          </div>
        )}

        <section className="tour-hero relative min-h-[430px] overflow-hidden rounded-2xl shadow-[var(--surface-shadow)]" aria-labelledby="tour-title">
          {coverPhoto ? (
            <div
              className="absolute inset-0 bg-cover bg-center"
              style={{ backgroundImage: `url("${coverPhoto.url}")` }}
              aria-hidden="true"
            />
          ) : null}
          <div className="absolute inset-0 bg-gradient-to-r from-black/90 via-black/55 to-black/10" aria-hidden="true" />
          <div className="absolute right-6 bottom-10 left-6 z-10 max-w-3xl text-white sm:right-auto sm:bottom-12 sm:left-12">
            <p className="text-sm font-extrabold tracking-[0.1em] text-[#a7d66d] uppercase">MTB · {tour.publicationStatus === "DRAFT" ? "Osnutek" : "Objavljena tura"}</p>
            <h1 id="tour-title" className="mt-3 text-4xl leading-tight font-bold tracking-[-0.035em] sm:text-6xl">{title}</h1>
            {locationParts.length ? <p className="mt-2 text-lg text-stone-200">{locationParts.join(" · ")}</p> : null}
            {tour.shortDescription ? <p className="mt-4 max-w-2xl text-base leading-7 text-stone-100 sm:text-lg">{tour.shortDescription}</p> : null}
            {heroMetrics.length ? (
              <div className="mt-6 flex flex-wrap gap-2">
                {heroMetrics.map((metric) => (
                  <span key={metric} className="rounded-full border border-white/15 bg-black/55 px-3 py-2 text-sm backdrop-blur">{metric}</span>
                ))}
              </div>
            ) : null}
          </div>
        </section>

        {hasDescription || facts.length ? (
          <section className={`mt-6 grid items-start gap-6 lg:items-stretch ${overviewColumns}`}>
            {hasDescription ? (
              <Card>
                <h2 className="text-2xl font-bold">Tehnični opis</h2>
                <div className="mt-4 space-y-4 leading-7 text-stone-700">
                  {tour.shortDescription ? <p>{tour.shortDescription}</p> : null}
                  {tour.technicalDescription ? <p className="whitespace-pre-line">{tour.technicalDescription}</p> : null}
                </div>
                {locationParts.length ? (
                  <div className="mt-6 flex flex-wrap gap-2">
                    {locationParts.map((part) => (
                      <span key={part} className="rounded-full border border-[var(--color-border)] bg-[var(--color-surface-soft)] px-3 py-2 text-sm font-bold text-[var(--color-mtb-dark)]">{part}</span>
                    ))}
                  </div>
                ) : null}
                {tour.carryingPercentage !== null && tour.carryingPercentage > 0 ? (
                  <div className="mt-6 rounded-lg border-l-4 border-[var(--color-mtb)] bg-[#edf2e8] p-4 text-stone-700">
                    <strong>Pomembno:</strong> Na približno {tour.carryingPercentage} % trase je pričakovano nošenje ali potiskanje kolesa.
                  </div>
                ) : null}
              </Card>
            ) : null}
            {facts.length ? (
              <Card>
                <h2 className="text-2xl font-bold">Ključni podatki</h2>
                <dl className="mt-5 grid grid-cols-1 gap-x-7 gap-y-5 sm:grid-cols-2">
                  {facts.map((fact) => <Fact key={fact.label} {...fact} />)}
                </dl>
              </Card>
            ) : null}
          </section>
        ) : null}

        {tour.routeGeometry ? (
          <Card className="mt-6">
            <h2 className="text-2xl font-bold">Izhodišče</h2>
            {tour.startLocation ? (
              <p className="mt-3 leading-7">
                <strong>{tour.startLocation.name}</strong><br />
                <span className="text-stone-500">{tour.startLocation.latitude.toFixed(5)}, {tour.startLocation.longitude.toFixed(5)}</span>
              </p>
            ) : null}
            <div className="mt-5">
              <TourMap routeGeometry={tour.routeGeometry} startLocation={tour.startLocation} styleUrl={mapStyleUrl} />
            </div>
          </Card>
        ) : null}

        {hasElevationProfile ? (
          <Card className="mt-6">
            <h2 className="text-2xl font-bold">Višinski profil</h2>
            <div className="mt-5 w-full"><ElevationProfile samples={tour.elevationProfile} /></div>
          </Card>
        ) : null}

        {publicPhotos.length ? (
          <Card className="mt-6">
            <h2 className="text-2xl font-bold">Galerija</h2>
            <p className="mt-1 text-sm text-stone-500">Izbrane fotografije s ture</p>
            <TourGallery photos={publicPhotos} />
          </Card>
        ) : null}
      </div>
    </main>
  );
}
