import type { Metadata } from "next";
import { notFound } from "next/navigation";

import { TourDetailView } from "@/components/tour-detail-view";
import { parsePublicTourId } from "@/lib/public-tour-detail";
import { getPublicTour } from "@/lib/tour-api";

export const metadata: Metadata = {
  title: "MTB tura",
  description: "Podrobnosti objavljene MTB ture.",
};

// Public tour data is intentionally loaded fresh for every request.
export const instant = false;

export default async function PublicTourDetailPage(
  props: Readonly<{ params: Promise<{ id: string }> }>,
) {
  const { id: routeId } = await props.params;
  const tourId = parsePublicTourId(routeId);
  if (tourId === null) notFound();

  const tour = await getPublicTour(tourId);
  if (!tour) notFound();

  return <TourDetailView tour={tour} />;
}
