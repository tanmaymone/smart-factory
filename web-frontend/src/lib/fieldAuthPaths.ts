/** Sanitize post–field-sign-in navigation targets (open-redirect safe, field UI only). */
export function sanitizeFieldNextPath(next: string | null): string {
  if (next == null || next === "") {
    return "/round";
  }
  if (!next.startsWith("/") || next.startsWith("//")) {
    return "/round";
  }
  if (next === "/round/sign-in" || next.startsWith("/round/sign-in?")) {
    return "/round";
  }
  if (!/^\/round(?:\/|$)/.test(next)) {
    return "/round";
  }
  return next;
}

export function isFieldSignInPath(pathname: string): boolean {
  return pathname === "/round/sign-in";
}

export function isFieldRoundPath(pathname: string): boolean {
  return pathname === "/round" || pathname.startsWith("/round/scan/");
}