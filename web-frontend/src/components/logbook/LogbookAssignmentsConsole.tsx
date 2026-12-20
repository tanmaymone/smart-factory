"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import {
  ConsoleHeader,
  ConsoleHeaderFallback,
} from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { PageTitleWithInfo } from "@/components/help/PageTitleWithInfo";
import { LogbookConsoleNav } from "@/components/logbook/LogbookConsoleNav";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { Button } from "@/components/ui/button";
import { useRegistryCatalogSelection } from "@/hooks/useRegistryCatalogSelection";
import { useAuth } from "@/components/AuthProvider";
import { canAdminLogbook } from "@/lib/authPolicy";
import {
  createAdminAssignment,
  deleteAdminAssignment,
  fetchAdminAssignments,
  listAccessActors,
} from "@/lib/logbookApi";
import type { AccessActorResponse, OperatorSupervisorAssignmentResponse } from "@/lib/logbookTypes";
import { logbookAllSitesLabel, logbookSelectedSiteOnlyLabel, resolveEntityLabels } from "@/lib/entityLabels";

export function LogbookAssignmentsConsole() {
  const { selection, catalog, catalogLoading, replaceSelection } = useRegistryCatalogSelection();
  const { state } = useAuth();
  const role = state.status === "authenticated" ? state.user.role : null;
  const admin = canAdminLogbook(role);
  const entityLabels = resolveEntityLabels(selection.site);
  const [allSites, setAllSites] = useState(false);
  const [rows, setRows] = useState<OperatorSupervisorAssignmentResponse[]>([]);
  const [actors, setActors] = useState<AccessActorResponse[]>([]);
  const [operatorActorId, setOperatorActorId] = useState("");
  const [supervisorActorId, setSupervisorActorId] = useState("");
  const [message, setMessage] = useState<string | null>(null);

  const operators = useMemo(() => actors.filter((a) => a.role === "OPERATOR"), [actors]);
  const supervisors = useMemo(() => actors.filter((a) => a.role === "SUPERVISOR"), [actors]);

  const load = useCallback(() => {
    if (!admin) return;
    void fetchAdminAssignments({
      siteId: allSites ? undefined : selection.siteId || undefined,
    }).then(setRows);
  }, [admin, allSites, selection.siteId]);

  useEffect(() => {
    if (!admin) return;
    void listAccessActors().then(setActors);
  }, [admin]);

  useEffect(() => load(), [load]);

  const submit = async () => {
    if (!selection.siteId || !operatorActorId || !supervisorActorId) return;
    setMessage(null);
    try {
      await createAdminAssignment({
        siteId: selection.siteId,
        operatorActorId,
        supervisorActorId,
      });
      setMessage("Assignment created");
      load();
    } catch (err) {
      setMessage(err instanceof Error ? err.message : "Create failed");
    }
  };

  const remove = async (row: OperatorSupervisorAssignmentResponse) => {
    await deleteAdminAssignment({
      siteId: row.siteId,
      operatorActorId: row.operatorActorId,
      supervisorActorId: row.supervisorActorId,
    });
    load();
  };

  if (!admin) {
    return (
      <div className="rounded-md border border-border bg-card p-6 text-sm text-muted-foreground">
        Admin access required for operator assignments.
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
        <ConsolePageTitle>Operator assignments</ConsolePageTitle>
      </PageTitleWithInfo>
      <LogbookConsoleNav />
      <Button size="sm" variant={allSites ? "default" : "secondary"} onClick={() => setAllSites((v) => !v)}>
        {allSites ? logbookAllSitesLabel(entityLabels) : logbookSelectedSiteOnlyLabel(entityLabels)}
      </Button>
      <div className="grid max-w-xl gap-3 rounded-md border border-border bg-card p-4">
        <label className="text-sm text-muted-foreground">
          Operator
          <select
            className="mt-1 w-full rounded-md border border-border bg-background px-2 py-2"
            value={operatorActorId}
            onChange={(e) => setOperatorActorId(e.target.value)}
          >
            <option value="">Select operator</option>
            {operators.map((a) => (
              <option key={a.actorId} value={a.actorId}>
                {a.displayName}
              </option>
            ))}
          </select>
        </label>
        <label className="text-sm text-muted-foreground">
          Supervisor
          <select
            className="mt-1 w-full rounded-md border border-border bg-background px-2 py-2"
            value={supervisorActorId}
            onChange={(e) => setSupervisorActorId(e.target.value)}
          >
            <option value="">Select supervisor</option>
            {supervisors.map((a) => (
              <option key={a.actorId} value={a.actorId}>
                {a.displayName}
              </option>
            ))}
          </select>
        </label>
        <CommandButtonWithInfo termId="logbook.assign-operator">
          <Button onClick={() => void submit()}>Assign</Button>
        </CommandButtonWithInfo>
        {message ? <p className="text-sm text-muted-foreground">{message}</p> : null}
      </div>
      <ul className="flex flex-col gap-2">
        {rows.map((row) => (
          <li key={`${row.siteId}-${row.operatorActorId}-${row.supervisorActorId}`} className="flex items-center justify-between gap-2 rounded-md border border-border bg-card p-3 text-sm">
            <span>
              {row.operatorDisplayName} → {row.supervisorDisplayName} @ {row.siteId}
            </span>
            <Button size="sm" variant="secondary" onClick={() => void remove(row)}>
              Remove
            </Button>
          </li>
        ))}
      </ul>
    </div>
  );
}