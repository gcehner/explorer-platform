"use client";

import Link from "next/link";
import { useEffect } from "react";

export default function PublicTourError({ error, reset }: Readonly<{ error: Error & { digest?: string }; reset: () => void }>) {
  useEffect(() => {
    console.error("Public tour detail failed", error);
  }, [error]);

  return (
    <main className="site-container flex min-h-[60vh] items-center justify-center py-16">
      <section className="max-w-xl rounded-2xl border border-[var(--color-border)] bg-white p-8 text-center shadow-[var(--surface-shadow)]">
        <p className="text-sm font-bold tracking-[0.1em] text-red-700 uppercase">Ture ni mogoče naložiti</p>
        <h1 className="mt-3 text-3xl font-bold">Prišlo je do težave pri povezavi.</h1>
        <p className="mt-4 leading-7 text-[var(--color-muted)]">Poskusite znova. Če težava ostane, preverite delovanje storitve Explorer.</p>
        <div className="mt-7 flex flex-wrap justify-center gap-3">
          <button type="button" className="rounded-lg bg-[var(--color-mtb-dark)] px-5 py-3 font-semibold text-white focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-[var(--color-mtb-dark)]" onClick={reset}>Poskusi znova</button>
          <Link className="rounded-lg border border-[var(--color-border)] px-5 py-3 font-semibold focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-[var(--color-mtb-dark)]" href="/mtb">Nazaj na MTB ture</Link>
        </div>
      </section>
    </main>
  );
}
