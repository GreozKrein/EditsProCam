import { NextResponse } from "next/server";
import { getReleases } from "@/lib/github";

export const revalidate = 60;

export async function GET() {
  try {
    const [r] = await getReleases();
    if (!r) return NextResponse.json({ error: "no release with apk" }, { status: 404 });
    return NextResponse.json({
      versionCode: r.versionCode,
      versionName: r.versionName,
      apkUrl: r.apkUrl,
      changelog: r.changelog,
      publishedAt: r.publishedAt,
    });
  } catch (e) {
    return NextResponse.json({ error: (e as Error).message }, { status: 502 });
  }
}
