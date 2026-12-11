import { Download, FileText, History } from "lucide-react";
import { QRCodeSVG } from "qrcode.react";
import { getReleases, type Release } from "@/lib/github";

export const revalidate = 60;

const fmtSize = (b: number | null) => (b ? `${(b / 1048576).toFixed(1)} MB` : "");
const fmtDate = (d: string) => (d ? new Date(d).toISOString().slice(0, 10) : "");

export default async function Home() {
  let releases: Release[] = [];
  let error: string | null = null;
  try {
    releases = await getReleases();
  } catch (e) {
    error = (e as Error).message;
  }
  const [latest, ...older] = releases;

  return (
    <main className="mx-auto flex max-w-3xl flex-col gap-6 px-4 py-10">
      <header className="flex items-center justify-between">
        <h1 className="text-2xl font-bold">
          Edits<span className="text-accent">ProCam</span>
        </h1>
        <a href="/scripts" className="flex items-center gap-2 text-sm text-white/70 hover:text-white">
          <FileText size={16} /> Script Hub
        </a>
      </header>

      {error && <div className="glass p-4 text-sm text-accent">Cannot load releases: {error}</div>}
      {!error && !latest && <div className="glass p-4 text-sm">No release with an APK yet. Push a v* tag.</div>}

      {latest && (
        <section className="glass flex flex-col gap-6 p-6 sm:flex-row sm:items-center">
          <div className="flex-1 space-y-4">
            <div>
              <p className="text-sm text-white/60">Latest · {fmtDate(latest.publishedAt)}</p>
              <p className="text-3xl font-bold">{latest.tag}</p>
            </div>
            <a
              href={latest.apkUrl!}
              className="inline-flex items-center gap-2 rounded-full bg-accent px-6 py-3 font-semibold text-white"
            >
              <Download size={18} /> Download Latest APK {fmtSize(latest.apkSize) && `· ${fmtSize(latest.apkSize)}`}
            </a>
          </div>
          <div className="rounded-2xl bg-white p-3 self-center">
            <QRCodeSVG value={latest.apkUrl!} size={160} />
          </div>
        </section>
      )}

      {latest?.changelog && (
        <section className="glass p-6">
          <h2 className="mb-2 font-semibold">Changelog</h2>
          <pre className="whitespace-pre-wrap font-sans text-sm text-white/80">{latest.changelog}</pre>
        </section>
      )}

      {older.length > 0 && (
        <details className="glass p-4">
          <summary className="flex cursor-pointer items-center gap-2 font-semibold">
            <History size={16} /> Version history ({older.length})
          </summary>
          <ul className="mt-3 divide-y divide-white/10">
            {older.map((r) => (
              <li key={r.tag} className="flex items-center justify-between py-2 text-sm">
                <span>
                  {r.tag} <span className="text-white/50">· {fmtDate(r.publishedAt)}</span>
                </span>
                <a href={r.apkUrl!} className="text-accent hover:underline">
                  APK {fmtSize(r.apkSize)}
                </a>
              </li>
            ))}
          </ul>
        </details>
      )}
    </main>
  );
}
