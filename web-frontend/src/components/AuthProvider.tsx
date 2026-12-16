"use client";

import {
  createContext,
  Suspense,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from "react";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { fetchCurrentUser, logoutSession, sanitizeNextPath } from "@/lib/authApi";
import { isFieldRoundPath, isFieldSignInPath } from "@/lib/fieldAuthPaths";
import type { AuthUser } from "@/lib/types";

type AuthState =
  | { status: "loading"; user: null }
  | { status: "authenticated"; user: AuthUser }
  | { status: "anonymous"; user: null };

type AuthContextValue = {
  state: AuthState;
  refresh: () => Promise<void>;
  signOut: (redirectTo?: string) => Promise<void>;
};

const AuthContext = createContext<AuthContextValue | null>(null);

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) {
    throw new Error("useAuth must be used within AuthProvider");
  }
  return ctx;
}

function isAuthBypassPath(pathname: string): boolean {
  return pathname === "/login" || isFieldSignInPath(pathname);
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [state, setState] = useState<AuthState>({ status: "loading", user: null });
  const router = useRouter();

  const refresh = useCallback(async () => {
    const result = await fetchCurrentUser();
    if (result.ok) {
      setState({ status: "authenticated", user: result.user });
      return;
    }
    setState({ status: "anonymous", user: null });
  }, []);

  const signOut = useCallback(
    async (redirectTo = "/login") => {
      await logoutSession();
      setState({ status: "anonymous", user: null });
      router.replace(redirectTo);
    },
    [router],
  );

  useEffect(() => {
    // Session probe on mount; refresh updates auth state from /api/me.
    // eslint-disable-next-line react-hooks/set-state-in-effect -- bootstrap only
    void refresh();
  }, [refresh]);

  const value = useMemo(
    () => ({
      state,
      refresh,
      signOut,
    }),
    [state, refresh, signOut],
  );

  return (
    <AuthContext.Provider value={value}>
      <AuthPathnameGate state={state}>{children}</AuthPathnameGate>
    </AuthContext.Provider>
  );
}

function AuthPathnameGate({
  state,
  children,
}: {
  state: AuthState;
  children: ReactNode;
}) {
  return (
    <Suspense
      fallback={
        <AuthPathnameGateView state={state} pathname={null}>
          {children}
        </AuthPathnameGateView>
      }
    >
      <AuthPathnameGateResolved state={state}>{children}</AuthPathnameGateResolved>
    </Suspense>
  );
}

function AuthPathnameGateResolved({
  state,
  children,
}: {
  state: AuthState;
  children: ReactNode;
}) {
  const pathname = usePathname();
  return (
    <AuthPathnameGateView state={state} pathname={pathname}>
      {children}
    </AuthPathnameGateView>
  );
}

function AuthPathnameGateView({
  state,
  pathname,
  children,
}: {
  state: AuthState;
  pathname: string | null;
  children: ReactNode;
}) {
  const bypass = pathname != null && isAuthBypassPath(pathname);
  const gated =
    pathname == null
      ? state.status !== "authenticated"
      : !bypass && state.status !== "authenticated";
  const message =
    state.status === "anonymous" ? "Redirecting to sign in…" : "Checking session…";

  return (
    <>
      {pathname != null ? (
        <Suspense fallback={null}>
          <AuthSearchParamsEffects state={state} pathname={pathname} />
        </Suspense>
      ) : null}
      {/* Replacing children drops the segment from the static shell and fails instant validation. */}
      <div
        className={gated ? "min-h-screen" : "contents"}
        inert={gated ? true : undefined}
        aria-hidden={gated || undefined}
      >
        {children}
      </div>
      {gated ? <ViewLoadingShell message={message} /> : null}
    </>
  );
}

function AuthSearchParamsEffects({
  state,
  pathname,
}: {
  state: AuthState;
  pathname: string;
}) {
  const searchParams = useSearchParams();
  const router = useRouter();

  useEffect(() => {
    if (state.status === "loading") {
      return;
    }
    if (pathname === "/login") {
      if (state.status === "authenticated") {
        const next = sanitizeNextPath(searchParams.get("next"));
        router.replace(next);
      }
      return;
    }
    if (isFieldSignInPath(pathname)) {
      return;
    }
    if (state.status === "anonymous") {
      const next = encodeURIComponent(`${pathname}?${searchParams.toString()}`);
      if (isFieldRoundPath(pathname)) {
        router.replace(`/round/sign-in?next=${next}`);
        return;
      }
      router.replace(`/login?next=${next}`);
    }
  }, [state.status, pathname, router, searchParams]);

  return null;
}

function ViewLoadingShell({ message }: { message: string }) {
  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-background text-muted-foreground">
      <p className="text-sm">{message}</p>
    </div>
  );
}