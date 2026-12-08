import { NextResponse, type NextRequest } from "next/server";
import { SIGNED_IN } from "@/lib/session";

/**
 * Someone with no session is sent to log in before the dashboard is even sent, instead of seeing it flash and vanish.
 * Only a hint: the cookie holds no secret, and the API checks the real login on every call.
 */
export function proxy(request: NextRequest) {
  if (request.cookies.get(SIGNED_IN)?.value === "1") return NextResponse.next();
  return NextResponse.redirect(new URL("/login", request.url));
}

export const config = { matcher: "/dashboard/:path*" };
