import Link from "next/link";
import { notFound } from "next/navigation";

import { ExplorerBrand } from "@/components/explorer-brand";
import { isManagementAccessAllowed } from "@/lib/management-access";

export default function ManagementLayout({
  children,
}: Readonly<{ children: React.ReactNode }>) {
  if (!isManagementAccessAllowed(process.env.NODE_ENV)) notFound();

  return (
    <div className="min-h-screen bg-[#f4f6f2]">
      <header className="sticky top-0 z-40 border-b border-[var(--color-border)] bg-[#f8f9f6]/95 backdrop-blur">
        <div className="flex min-h-16 w-full items-center justify-between gap-4 px-5 sm:px-7">
          <div className="flex min-w-0 items-center gap-4">
            <ExplorerBrand />
            <span className="hidden h-6 w-px bg-[var(--color-border)] sm:block" aria-hidden="true" />
            <strong className="truncate text-sm font-semibold text-stone-600">Upravljanje</strong>
          </div>
          <nav className="flex items-center gap-2 text-sm" aria-label="Navigacija upravljanja">
            <Link className="rounded-lg bg-[var(--color-mtb-dark)] px-3 py-2 font-semibold text-white" href="/management/tours">
              Ture
            </Link>
            <Link className="rounded-lg border border-[var(--color-border)] bg-white px-3 py-2 font-semibold text-[var(--color-mtb-dark)] hover:bg-stone-50" href="/">
              Javno spletišče
            </Link>
          </nav>
        </div>
      </header>
      {children}
    </div>
  );
}
