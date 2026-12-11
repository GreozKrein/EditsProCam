import { NextRequest, NextResponse } from "next/server";
import { isAuthorized } from "@/lib/auth";
import { loadScripts, upsertScript } from "@/lib/store";

export const dynamic = "force-dynamic";

const deny = () => NextResponse.json({ error: "unauthorized" }, { status: 401 });

export async function GET(req: NextRequest) {
  if (!isAuthorized(req)) return deny();
  try {
    return NextResponse.json({ scripts: await loadScripts() });
  } catch (e) {
    return NextResponse.json({ error: (e as Error).message }, { status: 500 });
  }
}

/** Create or update (when body has id). */
export async function POST(req: NextRequest) {
  if (!isAuthorized(req)) return deny();
  const b = (await req.json().catch(() => null)) as { id?: string; title?: string; body?: string } | null;
  if (!b || typeof b.body !== "string") return NextResponse.json({ error: "body required" }, { status: 400 });
  try {
    return NextResponse.json({ script: await upsertScript({ id: b.id, title: b.title ?? "", body: b.body }) });
  } catch (e) {
    return NextResponse.json({ error: (e as Error).message }, { status: 500 });
  }
}
