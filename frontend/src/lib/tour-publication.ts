import type { TourDetail } from "./tour-types";

// The GPX association is checked by Quarkus and is absent from the detail DTO.
export function publicationIssues(tour: TourDetail): string[] {
  const required = [
    ["Naziv ture", tour.title], ["Gorovje", tour.mountainRange],
    ["Država", tour.countryCode], ["Izhodišče", tour.startLocation],
    ["Kratek opis", tour.shortDescription], ["Tehnični opis", tour.technicalDescription],
    ["GPS podatki", tour.statistics], ["Predvideno trajanje", tour.estimatedDuration],
    ["Datum ture", tour.tourDate], ["Geometrija trase", tour.routeGeometry],
    ["Tehnična zahtevnost", tour.technicalDifficulty], ["Fizična zahtevnost", tour.physicalDifficulty],
    ["Izpostavljenost", tour.exposureRating], ["Razglednost", tour.scenicRating],
    ["Nošenje ali potiskanje", tour.carryingPercentage], ["Potek ture", tour.routeType],
  ] as const;
  const issues = required.flatMap(([label, value]) => value == null ? [label + " – obvezen podatek."] : []);
  if (!tour.recommendedBikeTypes.length) issues.push("Priporočena kolesa – izberi najmanj eno vrsto.");
  if (tour.surfaceComposition.reduce((total, share) => total + share.percentage, 0) !== 100) {
    issues.push("Podlaga – vsota deležev mora biti 100 %.");
  }
  if (!tour.elevationProfile.length) issues.push("Višinski profil – obvezen podatek.");
  if (tour.coverPhotoId !== null && !tour.photos.some((photo) => photo.id === tour.coverPhotoId)) {
    issues.push("Naslovna fotografija – izbrana fotografija mora pripadati turi.");
  }
  return issues;
}

export async function confirmTourPublication<T>(
  title: string,
  confirm: (message: string) => boolean,
  publish: () => Promise<T>,
): Promise<T | undefined> {
  const message = "Ali želiš objaviti turo »" + title +
    "«? Po objavi bo tura javno dostopna na spletni strani Explorer.";
  if (!confirm(message)) return;
  return publish();
}
