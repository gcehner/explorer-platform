import Link from "next/link";

export default function PublicTourNotFound() {
  return (
    <main className="site-container flex min-h-[60vh] items-center justify-center py-16">
      <section className="max-w-xl rounded-2xl border border-[var(--color-border)] bg-white p-8 text-center shadow-[var(--surface-shadow)]">
        <p className="text-sm font-bold tracking-[0.1em] text-[var(--color-mtb)] uppercase">Tura ni na voljo</p>
        <h1 className="mt-3 text-3xl font-bold">Objavljene MTB ture nismo našli.</h1>
        <p className="mt-4 leading-7 text-[var(--color-muted)]">Tura ne obstaja ali še ni javno objavljena.</p>
        <Link className="mt-7 inline-flex rounded-lg bg-[var(--color-mtb-dark)] px-5 py-3 font-semibold text-white focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-[var(--color-mtb-dark)]" href="/mtb">Nazaj na MTB ture</Link>
      </section>
    </main>
  );
}
