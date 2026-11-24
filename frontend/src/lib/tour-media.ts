import type { Photo } from "@/lib/tour-types";

export interface PublicTourPhoto {
  id: number;
  url: string;
  caption: string | null;
}

function publicImageUrl(imageReference: string): string | null {
  try {
    const url = new URL(imageReference.trim());
    return url.protocol === "http:" || url.protocol === "https:"
      ? url.href
      : null;
  } catch {
    return null;
  }
}

export function getPublicTourPhotos(photos: Photo[]): PublicTourPhoto[] {
  return [...photos]
    .sort((left, right) =>
      left.displayOrder === right.displayOrder
        ? left.id - right.id
        : left.displayOrder - right.displayOrder,
    )
    .flatMap((photo) => {
      const url = publicImageUrl(photo.imageReference);
      if (!url) return [];

      return [{
        id: photo.id,
        url,
        caption: photo.caption?.trim() || null,
      }];
    });
}

export function findPublicCoverPhoto(
  photos: PublicTourPhoto[],
  coverPhotoId: number | null,
): PublicTourPhoto | null {
  if (coverPhotoId === null) return null;
  return photos.find((photo) => photo.id === coverPhotoId) ?? null;
}
