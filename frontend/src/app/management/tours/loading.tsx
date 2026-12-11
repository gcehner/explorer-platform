export default function ManagementToursLoading() {
  return (
    <main className="mx-auto w-[min(1500px,96vw)] py-8" aria-busy="true">
      <div className="h-10 w-64 animate-pulse rounded-lg bg-stone-200" />
      <div className="mt-6 h-28 animate-pulse rounded-2xl bg-white" />
      <div className="mt-6 h-96 animate-pulse rounded-2xl bg-white" />
      <span className="sr-only">Nalagam ture …</span>
    </main>
  );
}
