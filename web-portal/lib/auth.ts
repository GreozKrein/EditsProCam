import { createHash, timingSafeEqual } from "node:crypto";
import { cookies } from "next/headers";
import type { NextRequest } from "next/server";

export const COOKIE = "portal_session";

const sha = (s: string) => createHash("sha256").update(`editsprocam:${s}`).digest("hex");

function safeEq(a: string, b: string) {
  const x = Buffer.from(a);
  const y = Buffer.from(b);
  return x.length === y.length && timingSafeEqual(x, y);
}

export function pinConfigured() {
  return !!process.env.PORTAL_PIN;
}

export function checkPin(pin: string) {
  const expected = process.env.PORTAL_PIN;
  return !!expected && safeEq(sha(pin), sha(expected));
}

export function sessionValue() {
  return sha(process.env.PORTAL_PIN ?? "");
}

/** Server components: is the cookie session valid? */
export async function hasSession() {
  if (!pinConfigured()) return false;
  const c = (await cookies()).get(COOKIE)?.value;
  return !!c && safeEq(c, sessionValue());
}

/** Route handlers: cookie OR `Authorization: Bearer <PIN>`. */
export function isAuthorized(req: NextRequest) {
  if (!pinConfigured()) return false;
  const bearer = req.headers.get("authorization")?.match(/^Bearer (.+)$/)?.[1];
  if (bearer && checkPin(bearer)) return true;
  const c = req.cookies.get(COOKIE)?.value;
  return !!c && safeEq(c, sessionValue());
}
