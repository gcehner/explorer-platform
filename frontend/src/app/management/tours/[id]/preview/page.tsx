import type { Metadata } from "next";
import Link from "next/link";
import { notFound } from "next/navigation";

import { TourDetailView } from "@/components/tour-detail-view";
import { isManagementAccessAllowed } from "@/lib/management-access";
import { parseManagementPreview, parsePublicTourId } from "@/lib/public-tour-detail";
import { getManagementTour, TourApiError } from "@/lib/tour-api";

export const metadata: Metadata = {
  title: "Predogled ture",
  robots: { index: false, follow: false },
};

export const instant = false;

export default async function ManagementTourPreviewPage({
  params,
}: PageProps<"/management/tours/[id]/preview">) {
  if (!isManagementAccessAllowed(process.env.NODE_ENV)) notFound();
  const id = parsePublicTourId((await params).id);
  if (id === null) notFound();

  const managementHref = "/management/tours/" + id;
  let tour;
  try {
    tour = parseManagementPreview(await getManagementTour(id), id);
  } catch (error) {
    if (error instanceof TourApiError && error.status === 404) notFound();
    return (
      <main className="site-container py-6">
        <p role="alert">Predogleda ture ni bilo mogoče naložiti.</p>
        <Link className="underline" href={managementHref}>Nazaj na upravljanje ture</Link>
      </main>
    );
  }
  return <TourDetailView tour={tour} managementHref={managementHref} />;
}
