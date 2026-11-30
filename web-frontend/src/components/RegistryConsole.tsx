"use client";

import { useEffect, useMemo, useState } from "react";
import {
  ConsoleHeader,
  ConsoleHeaderFallback,
} from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { RegistryScopeSettingsDialog } from "@/components/registry/RegistryScopeSettingsDialog";
import { RegistryTagFilters } from "@/components/registry/RegistryTagFilters";
import { RegistryTagForm } from "@/components/registry/RegistryTagForm";
import { RegistryTagImportDialog } from "@/components/registry/RegistryTagImportDialog";
import { RegistrySitesLinesPanel } from "@/components/registry/RegistrySitesLinesPanel";
import { RegistryTagTable } from "@/components/registry/RegistryTagTable";
import { CatalogNotice } from "@/components/CatalogNotice";
import { useSiteLineSelection } from "@/hooks/useSiteLineSelection";
import { useAuth } from "@/components/AuthProvider";
import { canManageRegistry } from "@/lib/authPolicy";
import { consoleMountState } from "@/lib/catalogSelection";
import { resolveEntityLabels } from "@/lib/entityLabels";
import { filterRegistryTags } from "@/lib/registryTagFilter";
import {
  createRegistryTag,
  deleteRegistryTag,
  listRegistryTags,
  updateRegistryTag,
} from "@/lib/registryApi";
import type {
  RegistryErrorResponse,
  RegistryLifecycle,
  TagMapping,
  TagMappingRequest,
} from "@/lib/types";

export function RegistryConsole() {
  const {
    selection,
    catalog,
    replaceSelection,
    catalogLoading,
    catalogError,
    hasValidLineSelection,
    refreshCatalog,
    advanceAfterScopeDelete,
  } = useSiteLineSelection();
  const [tags, setTags] = useState<TagMapping[]>([]);
  const [protocol, setProtocol] = useState("");
  const [writableFilter, setWritableFilter] = useState<"all" | "true" | "false">(
    "all",
  );
  const [searchQuery, setSearchQuery] = useState("");
  const [lifecycleFilter, setLifecycleFilter] = useState<"all" | RegistryLifecycle>("all");
  const [scopeDialogOpen, setScopeDialogOpen] = useState(false);
  const [importDialogOpen, setImportDialogOpen] = useState(false);
  const [listError, setListError] = useState<RegistryErrorResponse | null>(null);
  const [formOpen, setFormOpen] = useState(false);
  const [formMode, setFormMode] = useState<"create" | "edit">("create");
  const [editing, setEditing] = useState<TagMapping | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [formError, setFormError] = useState<RegistryErrorResponse | null>(null);
  const [reloadToken, setReloadToken] = useState(0);
  const scopeLabels = resolveEntityLabels(selection.site);
  const { state: authState } = useAuth();
  const registryWrite =
    authState.status === "authenticated" && canManageRegistry(authState.user.role);
  useEffect(() => {
    if (catalogLoading || catalogError || !hasValidLineSelection) return;
    const controller = new AbortController();
    void listRegistryTags(
      {
        siteId: selection.siteId,
        lineId: selection.lineId,
        protocol: protocol || undefined,
        writable:
          writableFilter === "all" ? undefined : writableFilter === "true",
      },
      controller.signal,
    )
      .then((data) => {
        setTags(data);
        setListError(null);
      })
      .catch((error: unknown) => {
        if (controller.signal.aborted) {
          return;
        }
        const err = error as RegistryErrorResponse;
        setTags([]);
        setListError({
          code: err.code ?? "REGISTRY_FETCH_FAILED",
          message: err.message ?? "Failed to load tags",
          fieldErrors: err.fieldErrors ?? [],
        });
      });
    return () => controller.abort();
  }, [selection.siteId, selection.lineId, protocol, writableFilter, reloadToken, catalogLoading, catalogError, hasValidLineSelection]);

  const filteredTags = useMemo(
    () => filterRegistryTags(tags, { searchQuery, lifecycleFilter }),
    [tags, searchQuery, lifecycleFilter],
  );

  const tableEmptyMessage =
    tags.length === 0
      ? "No tag mappings for this site and line."
      : filteredTags.length === 0
        ? "No tags match the current filters."
        : "No tag mappings for this site and line.";

  const openCreate = () => {
    setFormMode("create");
    setEditing(null);
    setFormError(null);
    setFormOpen(true);
  };

  const openEdit = (tag: TagMapping) => {
    setFormMode("edit");
    setEditing(tag);
    setFormError(null);
    setFormOpen(true);
  };

  const onSubmit = async (body: TagMappingRequest) => {
    setSubmitting(true);
    setFormError(null);
    const result =
      formMode === "create"
        ? await createRegistryTag(body)
        : await updateRegistryTag(editing!.id, {
            ...body,
            siteId: selection.siteId,
            lineId: selection.lineId,
          });
    setSubmitting(false);
    if (!result.ok) {
      setFormError(result.error);
      return;
    }
    setFormOpen(false);
    setReloadToken((token) => token + 1);
  };

  const onDelete = async (tag: TagMapping) => {
    try {
      const result = await deleteRegistryTag(tag.id);
      if (!result.ok) {
        setListError(result.error);
        return false;
      }
    } catch {
      setListError({
        code: "REGISTRY_DELETE_FAILED",
        message: "Failed to delete tag",
        fieldErrors: [],
      });
      return false;
    }
    if (editing?.id === tag.id) {
      setFormOpen(false);
      setEditing(null);
    }
    setListError(null);
    setReloadToken((token) => token + 1);
    return true;
  };

  return (
    <div className="flex flex-col gap-4">
      <ConsoleHeader
        catalog={catalog}
        siteId={selection.siteId}
        lineId={selection.lineId}
        onSiteChange={(siteId) => replaceSelection(siteId, selection.lineId)}
        onLineChange={(lineId) => replaceSelection(selection.siteId, lineId)}
      />
      <ConsolePageTitle>Tag Registry</ConsolePageTitle>
      <CatalogNotice
        catalogLoading={catalogLoading}
        catalogError={catalogError}
        hasValidLineSelection={hasValidLineSelection}
        siteId={selection.siteId}
        onRetry={() => void refreshCatalog()}
      />
      {consoleMountState({ catalogLoading, catalogError, hasValidLineSelection }) === "body" ? (
      <>
      <RegistrySitesLinesPanel
        canWrite={registryWrite}
        onCatalogChange={advanceAfterScopeDelete}
      />
      <RegistryTagFilters
        protocol={protocol}
        writableFilter={writableFilter}
        searchQuery={searchQuery}
        lifecycleFilter={lifecycleFilter}
        onProtocolChange={setProtocol}
        onWritableChange={setWritableFilter}
        onSearchQueryChange={setSearchQuery}
        onLifecycleFilterChange={setLifecycleFilter}
        onOpenScopeSettings={registryWrite ? () => setScopeDialogOpen(true) : undefined}
        onCreate={registryWrite ? openCreate : undefined}
        onImport={registryWrite ? () => setImportDialogOpen(true) : undefined}
      />

      <RegistryTagTable
        tags={filteredTags}
        onEdit={registryWrite ? openEdit : undefined}
        onDelete={registryWrite ? onDelete : undefined}
        errorCode={listError?.code}
        errorMessage={listError?.message}
        emptyMessage={tableEmptyMessage}
      />

      {registryWrite ? (
        <RegistryScopeSettingsDialog
          open={scopeDialogOpen}
          onOpenChange={setScopeDialogOpen}
          siteId={selection.siteId}
          siteLabel={scopeLabels.siteLabel}
          lineLabel={scopeLabels.lineLabel}
          onSaved={() => void refreshCatalog()}
        />
      ) : null}

      {registryWrite ? (
        <RegistryTagImportDialog
          open={importDialogOpen}
          onOpenChange={setImportDialogOpen}
          siteId={selection.siteId}
          lineId={selection.lineId}
          onImported={() => setReloadToken((token) => token + 1)}
        />
      ) : null}

      <RegistryTagForm
        open={formOpen}
        mode={formMode}
        siteId={selection.siteId}
        lineId={selection.lineId}
        initial={editing}
        submitting={submitting}
        error={formError}
        onOpenChange={setFormOpen}
        onSubmit={(body) => void onSubmit(body)}
      />
      </>
      ) : null}
    </div>
  );
}

export function RegistryConsoleFallback() {
  return (
    <div className="flex flex-col gap-4">
      <ConsoleHeaderFallback />
      <ConsolePageTitle>Tag Registry</ConsolePageTitle>
      <div className="rounded-lg border border-border bg-card px-4 py-8 text-center text-sm text-muted-foreground">
        Loading registry…
      </div>
    </div>
  );
}