"use server";
import { revalidatePath } from "next/cache";
import { getBackendBaseUrl, getManagementTour, TourApiError } from "@/lib/tour-api";
import { isManagementAccessAllowed } from "@/lib/management-access";
import { buildPatch, editorDetail } from "@/lib/management-editor";

import { publicationIssues } from "@/lib/tour-publication";

export async function saveTour(id: number, changes: unknown, editingPublished = false) {
  if (!isManagementAccessAllowed(process.env.NODE_ENV) || !Number.isSafeInteger(id) || id<1)
    return {error:"Urejanje ni na voljo."} as const;
  try {
    const patch=buildPatch(changes);
    if (!Object.keys(patch).length) return {error:"Ni sprememb za shranjevanje."} as const;
    if (editingPublished) {
      const current = await getManagementTour(id);
      if (current.id !== id || current.publicationStatus !== "PUBLISHED") {
        return { error: "Stanje ture se je spremenilo. Osveži stran." } as const;
      }
      const issues = publicationIssues({ ...current, ...patch });
      if (issues.length) return { error: issues.join(" ") } as const;
    }
    const response=await fetch(getBackendBaseUrl()+"/api/management/tours/"+id,{
      method:"PATCH",headers:{"Content-Type":"application/json"},body:JSON.stringify(patch),cache:"no-store"
    });
    if (!response.ok) {
      const detail=await response.json().catch(()=>null);
      return {error:response.status===409 ? "Stanje ture se je spremenilo. Osveži stran." : "Shranjevanje ni uspelo. "+(typeof detail?.message==="string"?detail.message:"HTTP "+response.status)} as const;
    }
    const tour=editorDetail(await response.json(),id);
    refreshTour(id, editingPublished || tour.status === "PUBLISHED");
    return {tour} as const;
  } catch (error) {
    return {error:error instanceof Error ? error.message : "Shranjevanje ni uspelo."} as const;
  }
}

function canChangePublication(id: number) {
  return isManagementAccessAllowed(process.env.NODE_ENV) && Number.isSafeInteger(id) && id > 0;
}

export async function checkTourPublication(id: number) {
  if (!canChangePublication(id)) return { error: "Objava ni na voljo." } as const;

  try {
    const tour = await getManagementTour(id);
    if (tour.id !== id || tour.publicationStatus !== "DRAFT") {
      return { error: "Tura ni več osnutek. Osveži stran." } as const;
    }
    return { issues: publicationIssues(tour), title: tour.title } as const;
  } catch (error) {
    return { error: error instanceof TourApiError && error.status === 404
      ? "Tura ne obstaja."
      : "Pripravljenosti ture za objavo ni bilo mogoče preveriti." } as const;
  }
}

function refreshTour(id: number, publicVisibilityChanged: boolean) {
  revalidatePath("/management/tours");
  revalidatePath(`/management/tours/${id}`);
  revalidatePath(`/management/tours/${id}/preview`);
  if (publicVisibilityChanged) {
    for (const path of [`/mtb/${id}`, "/mtb", "/"]) revalidatePath(path);
  }
}

export async function publishTour(id: number) {
  if (!canChangePublication(id)) return { error: "Objava ni na voljo." } as const;

  let response: Response;
  try {
    response = await fetch(`${getBackendBaseUrl()}/api/management/tours/${id}/publish`, {
      method: "POST",
      cache: "no-store",
      headers: { Accept: "application/json" },
    });
  } catch {
    return { error: "Rezultata objave ni bilo mogoče potrditi. Osveži stran in preveri stanje ture." } as const;
  }

  const detail = await response.json().catch(() => null);
  if (!response.ok) {
    const message = detail?.message;
    if (response.status === 404) return { error: "Tura ne obstaja." } as const;
    if (message === "GPX track is required before publication.") {
      return { error: "Datoteka GPX – turi mora biti pridružena GPS sled." } as const;
    }
    const reason = typeof message === "string" ? message : "HTTP " + response.status;
    return { error: "Objava ni uspela. " + reason } as const;
  }

  try {
    if (detail?.publicationStatus !== "PUBLISHED" || typeof detail.publishedAt !== "string" ||
        !Number.isFinite(Date.parse(detail.publishedAt))) {
      throw new Error("Invalid publication response");
    }
    const tour = editorDetail(detail, id);
    refreshTour(id, true);
    return { tour } as const;
  } catch {
    return { error: "Prejet je bil nepričakovan odgovor. Osveži stran in preveri stanje ture." } as const;
  }
}

export async function unpublishTour(id: number) {
  if (!canChangePublication(id)) return { error: "Umik objave ni na voljo." } as const;

  try {
    const response = await fetch(`${getBackendBaseUrl()}/api/management/tours/${id}/unpublish`, {
      method: "POST",
      cache: "no-store",
      headers: { Accept: "application/json" },
    });
    const detail = await response.json().catch(() => null);
    if (response.status === 404) return { error: "Tura ne obstaja." } as const;
    if (!response.ok) {
      const reason = typeof detail?.message === "string" ? detail.message : "HTTP " + response.status;
      return { error: "Umik objave ni uspel. " + reason } as const;
    }
    if (detail?.publicationStatus !== "DRAFT" || detail.publishedAt !== null) {
      return { error: "Prejet je bil nepričakovan odgovor. Osveži stran in preveri stanje ture." } as const;
    }
    const tour = editorDetail(detail, id);
    refreshTour(id, true);
    return { tour } as const;
  } catch {
    return { error: "Rezultata umika objave ni bilo mogoče potrditi. Osveži stran in preveri stanje ture." } as const;
  }
}
