export type Release = {
  tag: string;
  name: string;
  versionName: string;
  versionCode: number;
  publishedAt: string;
  changelog: string;
  apkUrl: string | null;
  apkSize: number | null;
};

/** v1.2.3 -> 10203. MUST match the formula in .github/workflows/release.yml. */
export function versionCodeFromTag(tag: string): number {
  const m = tag.replace(/^v/, "").match(/^(\d+)\.(\d+)\.(\d+)/);
  if (!m) return 0;
  return Number(m[1]) * 10000 + Number(m[2]) * 100 + Number(m[3]);
}

type GhAsset = { name: string; browser_download_url: string; size: number };
type GhRelease = {
  tag_name: string;
  name: string | null;
  body: string | null;
  published_at: string | null;
  draft: boolean;
  prerelease: boolean;
  assets: GhAsset[];
};

export async function getReleases(): Promise<Release[]> {
  const repo = process.env.GITHUB_REPO;
  if (!repo) throw new Error("GITHUB_REPO is not set");
  const headers: Record<string, string> = { Accept: "application/vnd.github+json" };
  if (process.env.GITHUB_TOKEN) headers.Authorization = `Bearer ${process.env.GITHUB_TOKEN}`;
  const res = await fetch(`https://api.github.com/repos/${repo}/releases`, {
    headers,
    next: { revalidate: 60 },
  });
  if (!res.ok) throw new Error(`GitHub API ${res.status}`);
  const data = (await res.json()) as GhRelease[];
  return data
    .filter((r) => !r.draft)
    .map((r) => {
      const apk = r.assets.find((a) => a.name.endsWith(".apk"));
      return {
        tag: r.tag_name,
        name: r.name || r.tag_name,
        versionName: r.tag_name.replace(/^v/, ""),
        versionCode: versionCodeFromTag(r.tag_name),
        publishedAt: r.published_at ?? "",
        changelog: r.body ?? "",
        apkUrl: apk?.browser_download_url ?? null,
        apkSize: apk?.size ?? null,
      };
    })
    .filter((r) => r.apkUrl);
}
