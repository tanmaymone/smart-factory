"use client";

import Link from "next/link";
import { useCallback, useEffect, useMemo, useState } from "react";
import {
  ConsoleHeader,
  ConsoleHeaderFallback,
} from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { ColumnHeaderWithInfo } from "@/components/help/ColumnHeaderWithInfo";
import { PageTitleWithInfo } from "@/components/help/PageTitleWithInfo";
import { AccessActorForm } from "@/components/access/AccessActorForm";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { StatusLedBadge } from "@/components/ui/status-led-badge";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";
import { useAuth } from "@/components/AuthProvider";
import { useRegistryCatalogSelection } from "@/hooks/useRegistryCatalogSelection";
import { canManageActors } from "@/lib/authPolicy";
import { BiometricCredentialPanel } from "@/components/access/BiometricCredentialPanel";
import { listActors, type AccessErrorResponse } from "@/lib/accessApi";
import type { AccessActorResponse } from "@/lib/logbookTypes";

export function AccessActorsConsole() {
  const { catalog, catalogLoading, selection, replaceSelection } = useRegistryCatalogSelection();
  const { state } = useAuth();
  const role = state.status === "authenticated" ? state.user.role : null;
  const currentActorId = state.status === "authenticated" ? state.user.actorId : null;
  const admin = canManageActors(role);

  const [actors, setActors] = useState<AccessActorResponse[]>([]);
  const [listError, setListError] = useState<AccessErrorResponse | null>(null);
  const [formOpen, setFormOpen] = useState(false);
  const [formMode, setFormMode] = useState<"create" | "edit">("create");
  const [editing, setEditing] = useState<AccessActorResponse | null>(null);
  const [bioActorId, setBioActorId] = useState("");

  const qs =
    selection.siteId && selection.lineId
      ? `?siteId=${encodeURIComponent(selection.siteId)}&lineId=${encodeURIComponent(selection.lineId)}`
      : "";

  const enabledOnboardingAdminCount = useMemo(
    () =>
      actors.filter((a) => a.role === "ONBOARDING_ADMIN" && a.enabled).length,
    [actors],
  );

  const load = useCallback(() => {
    if (!admin) return;
    void listActors()
      .then((rows) => {
        setActors(rows);
        setListError(null);
      })
      .catch((err: unknown) => {
        const accessErr = err as AccessErrorResponse & { status?: number };
        setActors([]);
        setListError({
          code: accessErr.code ?? "UNKNOWN",
          message: accessErr.message ?? "Failed to load actors",
          fieldErrors: accessErr.fieldErrors ?? [],
        });
      });
  }, [admin]);

  useEffect(() => {
    load();
  }, [load]);

  const openCreate = () => {
    setFormMode("create");
    setEditing(null);
    setFormOpen(true);
  };

  const openEdit = (actor: AccessActorResponse) => {
    setFormMode("edit");
    setEditing(actor);
    setFormOpen(true);
  };

  const onSaved = (actor: AccessActorResponse) => {
    setActors((prev) => {
      const idx = prev.findIndex((a) => a.actorId === actor.actorId);
      if (idx < 0) return [...prev, actor].sort((a, b) => a.actorId.localeCompare(b.actorId));
      const next = [...prev];
      next[idx] = actor;
      return next;
    });
    setFormOpen(false);
    setEditing(null);
  };

  if (!admin) {
    return (
      <div className="rounded-md border border-border bg-card p-6 text-sm text-muted-foreground">
        Admin access required for actor management.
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
      <PageTitleWithInfo termId="access.page.title">
        <ConsolePageTitle>Access</ConsolePageTitle>
      </PageTitleWithInfo>
      <p className="text-sm text-muted-foreground">
        Console sign-in uses the password set here. Field rounds on operator phones use WebAuthn
        enrolled under{" "}
        <Link href={`/logbook/field-access${qs}`} className="text-foreground underline-offset-2 hover:underline">
          Field access
        </Link>
        ; this desktop cannot enroll a device biometric.
      </p>
      <p className="text-sm text-muted-foreground">
        Maker-checker needs separate accounts: use a second ONBOARDING_ADMIN for recipe approval and
        correction review, plus distinct SUPERVISOR and OPERATOR logins.
      </p>
      {listError ? (
        <p className="text-sm text-rose-400" role="alert">
          {listError.message}
        </p>
      ) : null}
      <div className="flex flex-wrap gap-2">
        <Button type="button" size="sm" onClick={openCreate}>
          Create actor
        </Button>
      </div>
      {formOpen ? (
        <AccessActorForm
          mode={formMode}
          initial={editing}
          currentActorId={currentActorId}
          enabledOnboardingAdminCount={enabledOnboardingAdminCount}
          onSaved={onSaved}
          onCancel={() => {
            setFormOpen(false);
            setEditing(null);
          }}
        />
      ) : null}
      <div className="rounded-md border border-border bg-card">
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>
                <ColumnHeaderWithInfo termId="access.actor-id">Actor id</ColumnHeaderWithInfo>
              </TableHead>
              <TableHead>
                <ColumnHeaderWithInfo termId="access.display-name">Display name</ColumnHeaderWithInfo>
              </TableHead>
              <TableHead>
                <ColumnHeaderWithInfo termId="access.role">Role</ColumnHeaderWithInfo>
              </TableHead>
              <TableHead>
                <ColumnHeaderWithInfo termId="access.enabled">Status</ColumnHeaderWithInfo>
              </TableHead>
              <TableHead className="text-right">Actions</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {actors.map((actor) => (
              <TableRow key={actor.actorId}>
                <TableCell className="font-mono text-sm">{actor.actorId}</TableCell>
                <TableCell>{actor.displayName}</TableCell>
                <TableCell>
                  <Badge variant="slate">{actor.role}</Badge>
                </TableCell>
                <TableCell>
                  {actor.enabled ? (
                    <StatusLedBadge tone="good">Enabled</StatusLedBadge>
                  ) : (
                    <Badge variant="statusIdle">Disabled</Badge>
                  )}
                </TableCell>
                <TableCell className="text-right">
                  <div className="flex flex-wrap justify-end gap-2">
                    <Button type="button" size="sm" variant="ghost" onClick={() => openEdit(actor)}>
                      Edit
                    </Button>
                    {actor.role === "OPERATOR" && actor.enabled ? (
                      <Link
                        href={`/logbook/field-access${qs ? `${qs}&` : "?"}actorId=${encodeURIComponent(actor.actorId)}`}
                        className="inline-flex h-8 items-center rounded-md px-3 text-sm font-medium text-muted-foreground hover:bg-accent hover:text-foreground"
                      >
                        Issue field enrollment token
                      </Link>
                    ) : null}
                  </div>
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </div>
      <div className="mt-6">
        <h2 className="mb-2 font-display text-lg font-semibold uppercase tracking-wide">Biometric credentials</h2>
        <BiometricCredentialPanel
          actors={actors}
          selectedId={bioActorId}
          onSelectId={setBioActorId}
          webAuthnTarget="CONSOLE"
          faceTarget="CONSOLE"
        />
      </div>
    </div>
  );
}