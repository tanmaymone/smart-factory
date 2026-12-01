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
      <Suspense fallback={<ViewLoadingShell message="Checking session…" />}>
        <AuthPathnameGate state={state}>{children}</AuthPathnameGate>
      </Suspense>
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
  const pathname = usePathname();

  let body: ReactNode = children;
  if (state.status === "loading" && !isAuthBypassPath(pathname)) {
    body = <ViewLoadingShell message="Checking session…" />;
  } else if (state.status === "anonymous" && !isAuthBypassPath(pathname)) {
    body = <ViewLoadingShell message="Redirecting to sign in…" />;
  }

  return (
    <>
      <AuthSearchParamsEffects state={state} pathname={pathname} />
      {body}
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
    <div className="flex min-h-screen items-center justify-center bg-background text-muted-foreground">
      <p className="text-sm">{message}</p>
    </div>
  );
}