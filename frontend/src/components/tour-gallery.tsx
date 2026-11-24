"use client";

/* eslint-disable @next/next/no-img-element */

import { useCallback, useEffect, useRef, useState } from "react";

import type { PublicTourPhoto } from "@/lib/tour-media";

const MAX_VISIBLE_THUMBNAILS = 5;

export function TourGallery({
  photos,
}: Readonly<{ photos: PublicTourPhoto[] }>) {
  const [currentIndex, setCurrentIndex] = useState<number | null>(null);
  const closeButtonRef = useRef<HTMLButtonElement>(null);
  const triggerRef = useRef<HTMLButtonElement | null>(null);
  const visiblePhotos = photos.slice(0, MAX_VISIBLE_THUMBNAILS);
  const isOpen = currentIndex !== null;

  const close = useCallback(() => {
    setCurrentIndex(null);
    window.requestAnimationFrame(() => triggerRef.current?.focus());
  }, []);

  const showRelative = useCallback((offset: number) => {
    setCurrentIndex((index) => {
      if (index === null) return null;
      return (index + offset + photos.length) % photos.length;
    });
  }, [photos.length]);

  useEffect(() => {
    if (!isOpen) return;

    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    closeButtonRef.current?.focus();

    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") close();
      if (event.key === "ArrowLeft") showRelative(-1);
      if (event.key === "ArrowRight") showRelative(1);
    };

    document.addEventListener("keydown", handleKeyDown);
    return () => {
      document.removeEventListener("keydown", handleKeyDown);
      document.body.style.overflow = previousOverflow;
    };
  }, [close, isOpen, showRelative]);

  if (!photos.length) return null;

  const activeIndex = currentIndex ?? 0;
  const currentPhoto = currentIndex === null ? null : photos[activeIndex];

  return (
    <>
      <div className="mt-5 grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-5">
        {visiblePhotos.map((photo, index) => (
          <button
            key={photo.id}
            type="button"
            className="group relative aspect-[4/3] overflow-hidden rounded-xl border border-[var(--color-border)] bg-stone-100 text-left focus-visible:outline-2 focus-visible:outline-offset-3 focus-visible:outline-[var(--color-mtb-dark)]"
            aria-label={`Odpri fotografijo ${index + 1} od ${photos.length}${photo.caption ? `: ${photo.caption}` : ""}`}
            onClick={(event) => {
              triggerRef.current = event.currentTarget;
              setCurrentIndex(index);
            }}
          >
            <img
              className="h-full w-full object-cover object-center transition-transform duration-300 group-hover:scale-[1.025]"
              src={photo.url}
              alt={photo.caption ?? `Fotografija ture ${index + 1}`}
              loading="lazy"
            />
            {photo.caption ? (
              <span className="absolute right-3 bottom-3 left-3 rounded-lg bg-black/70 px-3 py-2 text-xs font-semibold text-white backdrop-blur-sm">
                {photo.caption}
              </span>
            ) : null}
          </button>
        ))}
      </div>

      {currentPhoto ? (
        <div
          className="fixed inset-0 z-50 grid place-items-center bg-black/90 p-4 sm:p-10"
          role="dialog"
          aria-modal="true"
          aria-label="Galerija fotografij"
          onMouseDown={(event) => {
            if (event.target === event.currentTarget) close();
          }}
        >
          <div className="relative flex h-[min(78vh,760px)] w-[min(94vw,1180px)] items-center justify-center overflow-hidden rounded-2xl bg-black shadow-2xl">
            <img
              className="max-h-full max-w-full object-contain"
              src={currentPhoto.url}
              alt={currentPhoto.caption ?? `Fotografija ture ${activeIndex + 1}`}
            />
            <button
              ref={closeButtonRef}
              type="button"
              className="absolute top-4 right-4 grid h-11 w-11 place-items-center rounded-full bg-white text-2xl text-stone-900 shadow-lg hover:bg-stone-100 focus-visible:outline-2 focus-visible:outline-offset-3 focus-visible:outline-white"
              aria-label="Zapri galerijo"
              onClick={close}
            >
              ×
            </button>
            {photos.length > 1 ? (
              <>
                <button
                  type="button"
                  className="absolute left-4 grid h-11 w-11 place-items-center rounded-full bg-white text-3xl text-stone-900 shadow-lg hover:bg-stone-100 focus-visible:outline-2 focus-visible:outline-offset-3 focus-visible:outline-white"
                  aria-label="Prejšnja fotografija"
                  onClick={() => showRelative(-1)}
                >
                  ‹
                </button>
                <button
                  type="button"
                  className="absolute right-4 grid h-11 w-11 place-items-center rounded-full bg-white text-3xl text-stone-900 shadow-lg hover:bg-stone-100 focus-visible:outline-2 focus-visible:outline-offset-3 focus-visible:outline-white"
                  aria-label="Naslednja fotografija"
                  onClick={() => showRelative(1)}
                >
                  ›
                </button>
              </>
            ) : null}
            <div className="absolute right-4 bottom-4 left-4 flex items-center justify-between gap-4 rounded-lg bg-black/75 px-4 py-3 text-sm text-white backdrop-blur-sm" aria-live="polite">
              <strong className="truncate">{currentPhoto.caption ?? "Fotografija ture"}</strong>
              <span className="shrink-0">{activeIndex + 1} / {photos.length}</span>
            </div>
          </div>
        </div>
      ) : null}
    </>
  );
}
