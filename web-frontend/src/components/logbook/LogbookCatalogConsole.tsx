"use client";

import { useCallback, useEffect, useState } from "react";
import {
  ConsoleHeader,
  ConsoleHeaderFallback,
} from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { PageTitleWithInfo } from "@/components/help/PageTitleWithInfo";
import { CatalogNotice } from "@/components/CatalogNotice";
import { LogbookConsoleNav } from "@/components/logbook/LogbookConsoleNav";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { useRegistryCatalogSelection } from "@/hooks/useRegistryCatalogSelection";
import { useAuth } from "@/components/AuthProvider";
import { canAdminLogbook } from "@/lib/authPolicy";
import { CreateFromActiveTagsWizard } from "@/components/logbook/CreateFromActiveTagsWizard";
import {
  catalogExportUrl,
  catalogTemplateUrl,
  deleteLogbookEquipment,
  deleteLogbookParameter,
  importCatalog,
  listLogbookEquipment,
  updateLogbookParameter,
} from "@/lib/logbookApi";
import {
  createLogbookArea,
  listReportAreas,
  renameLogbookArea,
} from "@/lib/reportApi";
import type { AreaSummaryResponse } from "@/lib/reportTypes";
import type { LogbookEquipmentResponse, LogbookParameterResponse } from "@/lib/logbookTypes";
import { resolveEntityLabels } from "@/lib/entityLabels";
import { buildLogbookHref } from "@/lib/logbookConsoleRoutes";
import { useSearchParams } from "next/navigation";
import Link from "next/link";

function catalogStepperStorageKey(siteId: string, lineId: string) {
  return `logbook-catalog-stepper-dismissed:${siteId}:${lineId}`;
}

export function LogbookCatalogConsole() {
  const searchParams = useSearchParams();
  const {
    selection,
    catalog,
    catalogLoading,
    catalogError,
    hasValidLineSelection,
    replaceSelection,
    refreshCatalog,
  } = useRegistryCatalogSelection();
  const { state } = useAuth();
  const role = state.status === "authenticated" ? state.user.role : null;
  const admin = canAdminLogbook(role);
  const entityLabels = resolveEntityLabels(selection.site);
  const [rows, setRows] = useState<LogbookEquipmentResponse[]>([]);
  const [areas, setAreas] = useState<AreaSummaryResponse[]>([]);
  const [newAreaName, setNewAreaName] = useState("");
  const [renameAreaId, setRenameAreaId] = useState("");
  const [renameAreaName, setRenameAreaName] = useState("");
  const [message, setMessage] = useState<string | null>(null);
  const [editParam, setEditParam] = useState<LogbookParameterResponse | null>(null);
  const [stepperDismissed, setStepperDismissed] = useState(false);

  useEffect(() => {
    if (!admin || !hasValidLineSelection || typeof window === "undefined") return;
    try {
      setStepperDismissed(
        window.localStorage.getItem(catalogStepperStorageKey(selection.siteId, selection.lineId)) ===
          "1",
      );
    } catch {
      setStepperDismissed(false);
    }
  }, [admin, hasValidLineSelection, selection.lineId, selection.siteId]);

  const reload = useCallback(async () => {
    if (!admin || !hasValidLineSelection) return;
    const data = await listLogbookEquipment(selection.siteId, selection.lineId);
    setRows(data);
    const areaList = await listReportAreas(selection.siteId, selection.lineId);
    setAreas(areaList);
  }, [admin, hasValidLineSelection, selection.lineId, selection.siteId]);

  useEffect(() => {
    if (!admin) return;
    // eslint-disable-next-line react-hooks/set-state-in-effect -- catalog list fetch on scope
    void reload().catch((err) => setMessage(err instanceof Error ? err.message : "Load failed"));
  }, [admin, reload]);

  if (!admin) {
    return (
      <div className="rounded-md border border-border bg-card p-6 text-sm text-muted-foreground">
        Admin access required for round logbook catalog.
      </div>
    );
  }

  const saveParam = async () => {
    if (!editParam) return;
    const original = rows.flatMap((e) => e.parameters).find((p) => p.id === editParam.id);
    if (!original) return;
    await updateLogbookParameter(editParam.id, {
      unit: editParam.unit,
      minValue: editParam.minValue,
      maxValue: editParam.maxValue,
      active: editParam.active,
      linkedTagId: editParam.linkedTagId ?? undefined,
      discrepancyDelta: editParam.discrepancyDelta ?? undefined,
      clearLinkedTag: editParam.linkedTagId == null && original.linkedTagId != null ? true : undefined,
      clearDiscrepancyDelta:
        editParam.discrepancyDelta == null && original.discrepancyDelta != null ? true : undefined,
    });
    setEditParam(null);
    await reload();
    setMessage("Parameter updated.");
  };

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
        <ConsolePageTitle>Round catalog</ConsolePageTitle>
      </PageTitleWithInfo>
      <LogbookConsoleNav />
      <CatalogNotice
        catalogLoading={catalogLoading}
        catalogError={catalogError}
        hasValidLineSelection={hasValidLineSelection}
        siteId={selection.siteId}
        entityLabels={entityLabels}
        onRetry={() => void refreshCatalog()}
      />
      <div className="flex flex-wrap gap-2">
        <Button type="button" size="sm" asChild>
          <a href={catalogTemplateUrl()} download="logbook-catalog-template.xlsx">
            Template
          </a>
        </Button>
        {hasValidLineSelection ? (
          <Button type="button" size="sm" asChild>
            <a
              href={catalogExportUrl(selection.siteId, selection.lineId)}
              download={`logbook-${selection.siteId}-${selection.lineId}.xlsx`}
            >
              Export
            </a>
          </Button>
        ) : (
          <Button type="button" size="sm" disabled>
            Export
          </Button>
        )}
        <label className="inline-flex cursor-pointer items-center rounded-md border border-border px-3 py-1.5 text-sm">
          Import .xlsx
          <input
            type="file"
            accept=".xlsx"
            className="sr-only"
            disabled={!hasValidLineSelection}
            onChange={(e) => {
              const file = e.target.files?.[0];
              if (!file) return;
              void importCatalog(selection.siteId, selection.lineId, file)
                .then((summary) => {
                  setMessage(
                    `Import: ${summary.equipmentCreated} created, ${summary.equipmentUpdated} updated.`,
                  );
                  return reload();
                })
                .catch((err) => setMessage(err instanceof Error ? err.message : "Import failed"));
            }}
          />
        </label>
      </div>
      {hasValidLineSelection ? (
        <div className="rounded-md border border-border bg-card p-4 space-y-3">
          <p className="text-xs font-medium text-muted-foreground">Logbook areas</p>
          <ul className="text-sm space-y-1">
            {areas.map((a) => (
              <li key={a.id} className="flex flex-wrap items-center gap-2">
                <span>{a.name}</span>
                <span className="text-xs text-muted-foreground font-mono">
                  {a.catalogParamCount} params · {a.linkedTagCount} tags
                </span>
              </li>
            ))}
          </ul>
          <div className="flex flex-wrap gap-2">
            <Input
              value={newAreaName}
              onChange={(e) => setNewAreaName(e.target.value)}
              placeholder="New area name"
              className="max-w-xs"
            />
            <Button
              type="button"
              size="sm"
              variant="secondary"
              onClick={() =>
                void createLogbookArea(selection.siteId, selection.lineId, newAreaName.trim())
                  .then(() => {
                    setNewAreaName("");
                    return reload();
                  })
                  .then(() => setMessage("Area created."))
                  .catch((err) => setMessage(err instanceof Error ? err.message : "Area create failed"))
              }
            >
              Add area
            </Button>
          </div>
          {areas.length > 0 ? (
            <div className="flex flex-wrap gap-2 items-end">
              <label className="text-sm text-muted-foreground">
                Rename
                <select
                  className="ml-2 rounded-md border border-border bg-background px-2 py-1 text-sm"
                  value={renameAreaId}
                  onChange={(e) => setRenameAreaId(e.target.value)}
                >
                  <option value="">Select area</option>
                  {areas.map((a) => (
                    <option key={a.id} value={a.id}>
                      {a.name}
                    </option>
                  ))}
                </select>
              </label>
              <Input
                value={renameAreaName}
                onChange={(e) => setRenameAreaName(e.target.value)}
                placeholder="New name"
                className="max-w-xs"
              />
              <Button
                type="button"
                size="sm"
                variant="secondary"
                disabled={!renameAreaId || !renameAreaName.trim()}
                onClick={() =>
                  void renameLogbookArea(
                      selection.siteId,
                      selection.lineId,
                      renameAreaId,
                      renameAreaName.trim(),
                    )
                    .then(() => {
                      setRenameAreaName("");
                      return reload();
                    })
                    .then(() => setMessage("Area renamed."))
                    .catch((err) => setMessage(err instanceof Error ? err.message : "Rename failed"))
                }
              >
                Save name
              </Button>
            </div>
          ) : null}
        </div>
      ) : null}
      {hasValidLineSelection ? (
        <CreateFromActiveTagsWizard
          siteId={selection.siteId}
          lineId={selection.lineId}
          equipment={rows}
          onDone={() => void reload()}
        />
      ) : null}
      {message ? <p className="text-sm text-muted-foreground">{message}</p> : null}
      {hasValidLineSelection && rows.length === 0 && !stepperDismissed ? (
        <div className="rounded-md border border-border bg-card p-4">
          <ol className="list-decimal space-y-2 pl-5 text-sm text-muted-foreground">
            <li>Import equipment and parameters</li>
            <li>
              Print and paste QR stickers —{" "}
              <Link href={buildLogbookHref("/logbook/qr", searchParams)} className="text-foreground underline">
                QR assets
              </Link>
            </li>
            <li>
              Enroll field operators —{" "}
              <Link
                href={buildLogbookHref("/logbook/field-access", searchParams)}
                className="text-foreground underline"
              >
                Field access
              </Link>
            </li>
          </ol>
          <Button
            type="button"
            size="sm"
            variant="secondary"
            className="mt-3"
            onClick={() => {
              window.localStorage.setItem(
                catalogStepperStorageKey(selection.siteId, selection.lineId),
                "1",
              );
              setStepperDismissed(true);
            }}
          >
            Dismiss
          </Button>
        </div>
      ) : null}
      <EquipmentTable
        rows={rows}
        onEdit={setEditParam}
        onDeleteEquipment={(id) =>
          void deleteLogbookEquipment(id).then(reload).then(() => setMessage("Equipment removed/deactivated."))
        }
        onDeleteParameter={(id) =>
          void deleteLogbookParameter(id).then(reload).then(() => setMessage("Parameter removed/deactivated."))
        }
      />
      {editParam ? (
        <div className="rounded-md border border-border bg-card p-4">
          <p className="font-display text-sm uppercase text-foreground">Edit {editParam.name}</p>
          <div className="mt-3 grid gap-2 sm:grid-cols-2">
            <Input
              value={editParam.unit ?? ""}
              onChange={(e) => setEditParam({ ...editParam, unit: e.target.value })}
              placeholder="Unit"
            />
            <Input
              type="number"
              value={editParam.minValue ?? ""}
              onChange={(e) =>
                setEditParam({
                  ...editParam,
                  minValue: e.target.value === "" ? null : Number(e.target.value),
                })
              }
              placeholder="Min"
            />
            <Input
              type="number"
              value={editParam.maxValue ?? ""}
              onChange={(e) =>
                setEditParam({
                  ...editParam,
                  maxValue: e.target.value === "" ? null : Number(e.target.value),
                })
              }
              placeholder="Max"
            />
            <Input
              value={editParam.linkedTagId ?? ""}
              onChange={(e) =>
                setEditParam({
                  ...editParam,
                  linkedTagId: e.target.value.trim() === "" ? null : e.target.value.trim(),
                })
              }
              placeholder="Linked tag UUID"
            />
            <Input
              type="number"
              value={editParam.discrepancyDelta ?? ""}
              onChange={(e) =>
                setEditParam({
                  ...editParam,
                  discrepancyDelta: e.target.value === "" ? null : Number(e.target.value),
                })
              }
              placeholder="Discrepancy delta"
            />
          </div>
          <div className="mt-3 flex gap-2">
            <CommandButtonWithInfo termId="logbook.catalog-save" showDisclosure={false}>
              <Button type="button" size="sm" onClick={() => void saveParam()}>
                Save
              </Button>
            </CommandButtonWithInfo>
            <Button type="button" size="sm" variant="ghost" onClick={() => setEditParam(null)}>
              Cancel
            </Button>
          </div>
        </div>
      ) : null}
    </div>
  );
}

function EquipmentTable({
  rows,
  onEdit,
  onDeleteEquipment,
  onDeleteParameter,
}: {
  rows: LogbookEquipmentResponse[];
  onEdit: (p: LogbookParameterResponse) => void;
  onDeleteEquipment: (id: string) => void;
  onDeleteParameter: (id: string) => void;
}) {
  return (
    <div className="w-full overflow-x-auto rounded-md border border-border text-sm">
      <table className="w-full">
        <thead className="bg-muted text-left text-compact uppercase text-muted-foreground">
          <tr>
            <th className="p-2">Equipment</th>
            <th className="p-2">Parameter</th>
            <th className="p-2">Bounds</th>
            <th className="p-2 text-right">Actions</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((eq) =>
            eq.parameters.map((param, index) => (
              <tr key={param.id} className="border-t border-border">
                <td className="p-2 font-mono text-compact">
                  {index === 0 ? (
                    <div className="flex flex-col gap-1">
                      <span>{eq.businessId}</span>
                      <Button type="button" size="sm" variant="ghost" onClick={() => onDeleteEquipment(eq.id)}>
                        Remove equipment
                      </Button>
                    </div>
                  ) : null}
                </td>
                <td className="p-2">
                  <div className="flex flex-col gap-1">
                    <span>{param.name}</span>
                    {param.linkedTagCode || param.discrepancyDelta != null ? (
                      <span className="inline-flex flex-wrap gap-1">
                        {param.linkedTagCode ? (
                          <span className="rounded border border-border px-1.5 py-0.5 font-mono text-compact text-cyan-400">
                            {param.linkedTagCode}
                          </span>
                        ) : null}
                        {param.discrepancyDelta != null ? (
                          <span className="rounded border border-border px-1.5 py-0.5 font-mono text-compact text-muted-foreground">
                            Δ {param.discrepancyDelta}
                          </span>
                        ) : null}
                      </span>
                    ) : null}
                  </div>
                </td>
                <td className="p-2 font-mono text-compact">
                  {param.minValue ?? "—"} – {param.maxValue ?? "—"} {param.unit ?? ""}
                </td>
                <td className="p-2 text-right">
                  <Button type="button" size="sm" variant="secondary" onClick={() => onEdit(param)}>
                    Edit
                  </Button>{" "}
                  <Button type="button" size="sm" variant="ghost" onClick={() => onDeleteParameter(param.id)}>
                    Delete
                  </Button>
                </td>
              </tr>
            )),
          )}
        </tbody>
      </table>
    </div>
  );
}
