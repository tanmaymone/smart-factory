"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { useSearchParams } from "next/navigation";
import {
  ConsoleHeader,
  ConsoleHeaderFallback,
} from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { PageTitleWithInfo } from "@/components/help/PageTitleWithInfo";
import { LogbookConsoleNav } from "@/components/logbook/LogbookConsoleNav";
import { BiometricCredentialPanel } from "@/components/access/BiometricCredentialPanel";
import { useRegistryCatalogSelection } from "@/hooks/useRegistryCatalogSelection";
import { useAuth } from "@/components/AuthProvider";
import { canAdminLogbook } from "@/lib/authPolicy";
import { listAccessActors } from "@/lib/logbookApi";
import type { AccessActorResponse } from "@/lib/logbookTypes";
import { EnrollmentHandoffModal } from "@/components/logbook/EnrollmentHandoffModal";

export function LogbookFieldAccessConsole() {
  const searchParams = useSearchParams();
  const { catalog, catalogLoading, selection, replaceSelection } = useRegistryCatalogSelection();
  const { state } = useAuth();
  const role = state.status === "authenticated" ? state.user.role : null;
  const admin = canAdminLogbook(role);
  const [actors, setActors] = useState<AccessActorResponse[]>([]);
  const [selectedId, setSelectedId] = useState("");
  const [message, setMessage] = useState<string | null>(null);
  const [handoffUrl, setHandoffUrl] = useState<string | null>(null);
  const [handoffExpiresAt, setHandoffExpiresAt] = useState<string | null>(null);
  const [handoffOpen, setHandoffOpen] = useState(false);

  const qs =
    selection.siteId && selection.lineId
      ? `?siteId=${encodeURIComponent(selection.siteId)}&lineId=${encodeURIComponent(selection.lineId)}`
      : "";

  useEffect(() => {
    if (!admin) return;
    void listAccessActors()
      .then((rows) => {
        setActors(rows);
        const preselect = searchParams.get("actorId")?.trim() ?? "";
        if (preselect) setSelectedId(preselect);
      })
      .catch((err) => setMessage(err instanceof Error ? err.message : "Failed to load actors"));
  }, [admin, searchParams]);

  if (!admin) {
    return (
      <div className="rounded-md border border-border bg-card p-6 text-sm text-muted-foreground">
        Admin access required for field credential enrollment.
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-4">
      {catalogLoading ? (
        <ConsoleHeaderFallback />
      ) : (
        <ConsoleHeader
          catalog={catalog}
          siteId={selection.siteId}
          lineId={selection.lineId}
          onSiteChange={(siteId) => replaceSelection(siteId, selection.lineId)}
          onLineChange={(lineId) => replaceSelection(selection.siteId, lineId)}
          showStream={false}
        />
      )}
      <PageTitleWithInfo termId="logbook.admin-only">
        <ConsolePageTitle>Field access</ConsolePageTitle>
      </PageTitleWithInfo>
      <LogbookConsoleNav />
      <p className="text-sm text-muted-foreground">
        <Link href={`/access${qs}`} className="text-foreground underline-offset-2 hover:underline">
          Create / manage actors
        </Link>
        . Issue WebAuthn tokens for Android field devices (
        <span className="font-mono">/round/sign-in?enroll=</span>
        ) and face tokens for console login (
        <span className="font-mono">/login?enroll=</span>
        ).
      </p>
      <BiometricCredentialPanel
        actors={actors}
        selectedId={selectedId}
        onSelectId={setSelectedId}
        webAuthnTarget="FIELD"
        faceTarget="CONSOLE"
        onEnrollmentIssued={({ enrollUrl, expiresAt, purpose }) => {
          if (purpose !== "WEBAUTHN") return;
          setHandoffUrl(enrollUrl);
          setHandoffExpiresAt(expiresAt);
          setHandoffOpen(true);
        }}
      />
      <EnrollmentHandoffModal
        open={handoffOpen}
        onOpenChange={setHandoffOpen}
        enrollmentUrl={handoffUrl}
        expiresAt={handoffExpiresAt}
      />
      {message ? <p className="text-sm text-rose-400">{message}</p> : null}
    </div>
  );
}