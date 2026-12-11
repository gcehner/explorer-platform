import Link from "next/link";
import { notFound } from "next/navigation";
import { getManagementTour, TourApiError } from "@/lib/tour-api";
import { isManagementAccessAllowed } from "@/lib/management-access";
import { editorDetail } from "@/lib/management-editor";
import { parsePublicTourId } from "@/lib/public-tour-detail";
import { TourForm } from "./tour-form";

export const metadata = { title: "Upravljanje ture" };
export const instant = false;

export default async function ManagementTourPage({params}: PageProps<"/management/tours/[id]">) {
  if (!isManagementAccessAllowed(process.env.NODE_ENV)) notFound();
  const id = parsePublicTourId((await params).id);
  if (!id) notFound();
  let tour;
  try {
    tour = editorDetail(await getManagementTour(id), id);
  } catch (error) {
    if (error instanceof TourApiError && error.status===404) notFound();
    return <main className="mx-auto max-w-5xl p-6"><Link href="/management/tours">Nazaj na seznam tur</Link><p role="alert">Ture ni bilo mogoče naložiti.</p></main>;
  }
  return <TourForm key={id} initial={tour} />;
}
