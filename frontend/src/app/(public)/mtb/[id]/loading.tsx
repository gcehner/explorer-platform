export default function PublicTourLoading() {
  return (
    <main className="site-container py-14" aria-live="polite" aria-busy="true">
      <span className="sr-only">Nalagam MTB turo …</span>
      <div className="h-5 w-48 animate-pulse rounded bg-stone-200" />
      <div className="mt-6 min-h-[430px] animate-pulse rounded-2xl bg-stone-200" />
      <div className="mt-6 grid grid-cols-2 gap-3 md:grid-cols-3 xl:grid-cols-6">
        {Array.from({ length: 6 }, (_, index) => (
          <div key={index} className="h-28 animate-pulse rounded-xl bg-stone-200" />
        ))}
      </div>
    </main>
  );
}
