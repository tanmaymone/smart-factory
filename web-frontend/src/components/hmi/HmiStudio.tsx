"use client";

import { useCallback, useEffect, useMemo, useRef, useState, type RefObject } from "react";
import Link from "next/link";
import { CatalogNotice } from "@/components/CatalogNotice";
import { ConsoleHeader, ConsoleHeaderFallback } from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { PageTitleWithInfo } from "@/components/help/PageTitleWithInfo";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import {
  HmiEditorViewport,
  useEditorLayoutActions,
} from "@/components/hmi/HmiEditorViewport";
import { HmiEditorToolbar } from "@/components/hmi/HmiEditorToolbar";
import { HmiElementView } from "@/components/hmi/HmiElementView";
import { HmiInspector } from "@/components/hmi/HmiInspector";
import { HmiContextMenu } from "@/components/hmi/HmiContextMenu";
import { HmiCollapsibleSection } from "@/components/hmi/HmiCollapsibleSection";
import { HmiLayersPanel } from "@/components/hmi/HmiLayersPanel";
import { HmiPalette } from "@/components/hmi/HmiPalette";
import { applyCanvasLabel } from "@/lib/hmi/canvasLabel";
import { createPaletteElement } from "@/lib/hmi/paletteDefaults";
import { assignGroup, removeGroup, selectionHasGroup } from "@/lib/hmi/groups";
import { useAuth } from "@/components/AuthProvider";
import { useSiteLineSelection } from "@/hooks/useSiteLineSelection";
import { useHmiStudioEditor } from "@/hooks/useHmiStudioEditor";
import { useTelemetryStream } from "@/hooks/useTelemetryStream";
import { canPublishHmi, canWriteHmi } from "@/lib/authPolicy";
import { resolveEntityLabels } from "@/lib/entityLabels";
import {
  HMI_MAX_BACKGROUND_BYTES,
  type HmiScreenResponse,
  type HmiTagMeta,
} from "@/lib/hmiTypes";
import { cn } from "@/lib/utils";
import { Maximize2, Minimize2 } from "lucide-react";

export function HmiStudioFallback() {
  return (
    <div className="flex flex-col gap-4">
      <ConsoleHeaderFallback />
      <PageTitleWithInfo termId="hmi.studio.page.title">
        <ConsolePageTitle>HMI Studio</ConsolePageTitle>
      </PageTitleWithInfo>
    </div>
  );
}

export function HmiStudio() {
  const { state: authState } = useAuth();
  const allowed =
    authState.status === "authenticated" && canWriteHmi(authState.user.role);
  const canPublish =
    authState.status === "authenticated" && canPublishHmi(authState.user.role);

  const {
    selection,
    catalog,
    sites,
    replaceSelection,
    catalogLoading,
    catalogError,
    hasValidLineSelection,
    refreshCatalog,
  } = useSiteLineSelection();
  const site = sites.find((s) => s.id === selection.siteId);
  const line = site?.lines.find((l) => l.id === selection.lineId);

  const editor = useHmiStudioEditor(selection.siteId, selection.lineId);
  const stream = useTelemetryStream(selection.siteId, selection.lineId);
  const [selectedIds, setSelectedIds] = useState<string[]>([]);
  const [anchorId, setAnchorId] = useState<string | null>(null);
  const [gridEnabled, setGridEnabled] = useState(true);
  const [gridSpacing, setGridSpacing] = useState(8);
  const [zoom, setZoom] = useState(1);
  const [pan, setPan] = useState({ x: 0, y: 0 });
  const [ctxMenu, setCtxMenu] = useState<{ x: number; y: number } | null>(null);
  const [editingLabelId, setEditingLabelId] = useState<string | null>(null);
  const backgroundFileRef = useRef<HTMLInputElement>(null);
  const [screensExpanded, setScreensExpanded] = useState(true);
  const screensAutoCollapseTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const screensPendingAutoCollapseRef = useRef(false);
  const prevDesignFocusRef = useRef(false);
  const [designFocus, setDesignFocus] = useState(false);
  const [studioToast, setStudioToast] = useState<string | null>(null);
  const studioToastTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  const showStudioToast = useCallback((message: string) => {
    setStudioToast(message);
    if (studioToastTimerRef.current) clearTimeout(studioToastTimerRef.current);
    studioToastTimerRef.current = setTimeout(() => {
      studioToastTimerRef.current = null;
      setStudioToast(null);
    }, 6000);
  }, []);

  useEffect(() => {
    return () => {
      if (studioToastTimerRef.current) clearTimeout(studioToastTimerRef.current);
    };
  }, []);

  const rowByTag = useMemo(() => {
    const m = new Map<string, (typeof stream.rows)[number]>();
    for (const row of stream.rows) m.set(row.tagCode, row);
    return m;
  }, [stream.rows]);

  const tagMeta = useMemo(() => {
    const m = new Map<string, HmiTagMeta>();
    for (const tag of stream.registry) {
      m.set(tag.tagCode, {
        tagCode: tag.tagCode,
        description: tag.description ?? null,
        unit: tag.unit,
        dataType: tag.dataType,
        writable: tag.writable,
        minValue: tag.minValue,
        maxValue: tag.maxValue,
        lifecycle: tag.lifecycle ?? "ACTIVE",
      });
    }
    return m;
  }, [stream.registry]);

  const tagOptions = useMemo(
    () =>
      stream.registry.map((tag) => ({
        tagCode: tag.tagCode,
        description: tag.description ?? "",
      })),
    [stream.registry],
  );

  const selectedEl =
    editor.localDoc?.elements.find((e) => e.id === (anchorId ?? selectedIds[0] ?? "")) ??
    null;
  const inspectorReadOnly = editor.readOnlyInspect || !editor.canEdit;
  const mutationsBlocked =
    editor.isMutating || editor.isLoadingVersions || editor.hasConflict;
  const mayPublish =
    canPublish && (editor.canPublishDraft || editor.canRepublishArchived);
  const backgroundActionsDisabled =
    !editor.canEdit || mutationsBlocked || !editor.localDoc;
  const hasDraftVersion =
    editor.localDoc?.status === "DRAFT" ||
    editor.versions.some((v) => v.status === "DRAFT");
  const hasPublishedVersion = editor.versions.some((v) => v.status === "PUBLISHED");
  const canStartDraft =
    editor.selectedScreenId != null &&
    !hasDraftVersion &&
    !editor.isLoadingVersions &&
    !editor.isMutating &&
    editor.canManageHmi;

  const setSelection = useCallback((ids: string[], anchor: string | null) => {
    setSelectedIds(ids);
    setAnchorId(anchor);
  }, []);

  const layout = useEditorLayoutActions(
    editor.localDoc?.elements ?? [],
    selectedIds,
    anchorId,
    editor.localDoc?.canvasWidth ?? 1280,
    editor.localDoc?.canvasHeight ?? 720,
    (next) => editor.updateElements(() => next, true),
  );

  const canGroupSelection = selectedIds.length >= 2;
  const canUngroupSelection = selectionHasGroup(editor.localDoc?.elements ?? [], selectedIds);

  const groupSelection = useCallback(() => {
    if (!canGroupSelection) return;
    editor.updateElements((els) => assignGroup(els, selectedIds), true);
    setSelection(selectedIds, anchorId ?? selectedIds[0] ?? null);
  }, [anchorId, canGroupSelection, editor, selectedIds, setSelection]);

  const ungroupSelection = useCallback(() => {
    if (!canUngroupSelection) return;
    editor.updateElements((els) => removeGroup(els, selectedIds), true);
  }, [canUngroupSelection, editor, selectedIds]);

  useEffect(() => {
    if (screensAutoCollapseTimerRef.current) {
      clearTimeout(screensAutoCollapseTimerRef.current);
      screensAutoCollapseTimerRef.current = null;
    }

    const designFocusJustExited = prevDesignFocusRef.current && !designFocus;
    prevDesignFocusRef.current = designFocus;

    if (designFocusJustExited) {
      screensPendingAutoCollapseRef.current = false;
      setScreensExpanded(true);
      return;
    }

    if (designFocus) {
      screensPendingAutoCollapseRef.current = false;
      return;
    }

    if (!editor.selectedScreenId) {
      screensPendingAutoCollapseRef.current = false;
      setScreensExpanded(true);
      return;
    }

    screensPendingAutoCollapseRef.current = true;
    setScreensExpanded(true);
    screensAutoCollapseTimerRef.current = setTimeout(() => {
      screensAutoCollapseTimerRef.current = null;
      if (screensPendingAutoCollapseRef.current) {
        setScreensExpanded(false);
      }
      screensPendingAutoCollapseRef.current = false;
    }, 2000);

    return () => {
      if (screensAutoCollapseTimerRef.current) {
        clearTimeout(screensAutoCollapseTimerRef.current);
        screensAutoCollapseTimerRef.current = null;
      }
    };
  }, [editor.selectedScreenId, designFocus]);

  const onScreensExpandedChange = useCallback((next: boolean) => {
    screensPendingAutoCollapseRef.current = false;
    setScreensExpanded(next);
  }, []);

  useEffect(() => {
    setEditingLabelId(null);
  }, [editor.selectedScreenId]);

  useEffect(() => {
    if (!editor.canEdit) setEditingLabelId(null);
  }, [editor.canEdit]);

  useEffect(() => {
    if (editor.publishErrorElementIndex == null || !editor.localDoc) return;
    const el = editor.localDoc.elements[editor.publishErrorElementIndex];
    if (el) setSelection([el.id], el.id);
  }, [editor.publishErrorElementIndex, editor.localDoc, setSelection]);

  useEffect(() => {
    const handler = (e: BeforeUnloadEvent) => {
      if (editor.dirty) e.preventDefault();
    };
    window.addEventListener("beforeunload", handler);
    return () => window.removeEventListener("beforeunload", handler);
  }, [editor.dirty]);

  const confirmDiscard = () => window.confirm("Discard unsaved changes?");

  const entityLabels = resolveEntityLabels(site);

  const selectedScreenName =
    editor.screens.find((s) => s.id === editor.selectedScreenId)?.name ?? "Screen";
  const showDesignFocusToggle = editor.selectedScreenId != null;

  useEffect(() => {
    if (!designFocus) return;
    const prev = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    return () => {
      document.body.style.overflow = prev;
    };
  }, [designFocus]);

  useEffect(() => {
    if (!designFocus) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key !== "Escape") return;
      const tag = (e.target as HTMLElement).tagName;
      if (tag === "INPUT" || tag === "TEXTAREA" || tag === "SELECT") return;
      setDesignFocus(false);
      e.preventDefault();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [designFocus]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      const tag = (e.target as HTMLElement).tagName;
      if (tag === "INPUT" || tag === "TEXTAREA" || tag === "SELECT") return;
      if (!editor.canEdit || !editor.localDoc) return;
      const step = e.shiftKey ? 10 : 1;
      if (e.key === "Delete" || e.key === "Backspace") {
        if (!selectedIds.length) return;
        layout.deleteSelected();
        setSelection([], null);
        e.preventDefault();
      }
      if ((e.metaKey || e.ctrlKey) && e.key === "z" && !e.shiftKey) {
        editor.undo();
        e.preventDefault();
      }
      if ((e.metaKey || e.ctrlKey) && (e.key === "y" || (e.key === "z" && e.shiftKey))) {
        editor.redo();
        e.preventDefault();
      }
      if ((e.metaKey || e.ctrlKey) && e.key === "c") {
        editor.copySelection(selectedIds);
        e.preventDefault();
      }
      if ((e.metaKey || e.ctrlKey) && e.key === "x") {
        editor.cutSelection(selectedIds);
        setSelection([], null);
        e.preventDefault();
      }
      if ((e.metaKey || e.ctrlKey) && e.key === "v") {
        editor.pasteFromClipboard((ids) => setSelection(ids, ids[0] ?? null));
        e.preventDefault();
      }
      if (["ArrowLeft", "ArrowRight", "ArrowUp", "ArrowDown"].includes(e.key) && selectedIds.length) {
        const dx = e.key === "ArrowLeft" ? -step : e.key === "ArrowRight" ? step : 0;
        const dy = e.key === "ArrowUp" ? -step : e.key === "ArrowDown" ? step : 0;
        layout.nudge(dx, dy);
        e.preventDefault();
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [
    editor.canEdit,
    editor.localDoc,
    editor.undo,
    editor.redo,
    editor.copySelection,
    editor.cutSelection,
    editor.pasteFromClipboard,
    layout,
    selectedIds,
    setSelection,
  ]);

  if (!allowed) {
    return (
      <StudioForbidden
        selection={selection}
        catalog={catalog}
        replaceSelection={replaceSelection}
      />
    );
  }

  return (
    <div className="flex flex-col gap-4" onClick={() => setCtxMenu(null)}>
      <HmiStudioToast message={studioToast} onDismiss={() => setStudioToast(null)} />
      <HmiContextMenu
        open={ctxMenu != null}
        x={ctxMenu?.x ?? 0}
        y={ctxMenu?.y ?? 0}
        disabled={!editor.canEdit}
        onClose={() => setCtxMenu(null)}
        onDuplicate={() =>
          editor.duplicateSelection(selectedIds, (ids) => setSelection(ids, ids[0] ?? null))
        }
        onCut={() => {
          editor.cutSelection(selectedIds);
          setSelection([], null);
        }}
        onCopy={() => editor.copySelection(selectedIds)}
        onPaste={() =>
          editor.pasteFromClipboard((ids) => setSelection(ids, ids[0] ?? null))
        }
        onDelete={() => {
          layout.deleteSelected();
          setSelection([], null);
        }}
        onGroup={groupSelection}
        onUngroup={ungroupSelection}
        canGroup={canGroupSelection}
        canUngroup={canUngroupSelection}
      />
      {!designFocus ? (
        <>
          <ConsoleHeader
            catalog={catalog}
            siteId={selection.siteId}
            lineId={selection.lineId}
            onSiteChange={(siteId) => replaceSelection(siteId, selection.lineId)}
            onLineChange={(lineId) => replaceSelection(selection.siteId, lineId)}
          />
          <PageTitleWithInfo termId="hmi.studio.page.title">
        <ConsolePageTitle>HMI Studio</ConsolePageTitle>
      </PageTitleWithInfo>
          <CatalogNotice
            catalogLoading={catalogLoading}
            catalogError={catalogError}
            hasValidLineSelection={hasValidLineSelection}
            siteId={selection.siteId}
            entityLabels={entityLabels}
            onRetry={() => void refreshCatalog()}
          />
        </>
      ) : null}
      <div
        className={cn(
          designFocus &&
            "fixed inset-0 z-50 flex flex-col gap-2 overflow-hidden bg-background p-4",
        )}
      >
        {editor.banner ? (
          <p className="shrink-0 rounded-md border border-amber-500/40 bg-amber-500/10 px-3 py-2 text-sm text-amber-200">
            {editor.banner}
            {editor.hasConflict ? (
              <>
                <Button
                  type="button"
                  variant="ghost"
                  size="sm"
                  className="ml-2 h-auto px-0 py-0 text-primary underline"
                  onClick={() => void editor.resolveConflictDiscard()}
                >
                  Discard and reload
                </Button>
                <Button
                  type="button"
                  variant="ghost"
                  size="sm"
                  className="ml-2 h-auto px-0 py-0 text-primary underline"
                  onClick={() => void editor.resolveConflictOverwrite()}
                >
                  Overwrite with my edits
                </Button>
              </>
            ) : null}
          </p>
        ) : null}
        {editor.publishErrors.length ? (
          <ul className="shrink-0 list-disc rounded-md border border-rose-500/40 bg-rose-500/10 px-6 py-2 text-sm text-rose-200">
            {editor.publishErrors.map((msg) => (
              <li key={msg}>{msg}</li>
            ))}
          </ul>
        ) : null}
        <div
          className={cn(
            "grid min-h-0 flex-1 gap-4 overflow-hidden lg:grid-cols-[12rem_1fr_14rem]",
          )}
        >
        <aside
          className={cn(
            "flex min-h-0 flex-col gap-3",
            designFocus && "overflow-y-auto",
          )}
        >
          {!designFocus ? (
          <HmiCollapsibleSection
            title="Screens"
            sectionId="hmi-screens"
            expanded={screensExpanded}
            onExpandedChange={onScreensExpandedChange}
            collapseAnimated
            className="border-t-0 pt-0"
            bodyClassName="gap-2"
          >
            {editor.screens.map((s) => (
              <div key={s.id} className="flex flex-col gap-1">
                <Button
                  type="button"
                  variant={editor.selectedScreenId === s.id ? "secondary" : "ghost"}
                  size="sm"
                  disabled={editor.isMutating}
                  className="justify-start"
                  onClick={() => {
                    void editor.pickScreen(s.id, () => confirmDiscard());
                  }}
                >
                  {s.name}
                </Button>
                {s.isDefault ? (
                  <p className="text-compact text-muted-foreground">Default screen</p>
                ) : null}
                {editor.selectedScreenId === s.id ? (
                  <>
                    <ScreenRowActions
                      screen={s}
                      disabled={editor.isMutating || !editor.canManageHmi}
                      onRename={(name) => editor.renameScreen(s.id, name)}
                      onSetDefault={() => editor.setDefault(s.id)}
                      onDelete={() => {
                        void editor.deleteScreen(s.id);
                      }}
                    />
                    <HmiStudioDraftActions
                      editor={editor}
                      canPublish={canPublish}
                      mayPublish={mayPublish}
                      canStartDraft={canStartDraft}
                      hasPublishedVersion={hasPublishedVersion}
                      mutationsBlocked={mutationsBlocked}
                      backgroundActionsDisabled={backgroundActionsDisabled}
                      backgroundFileRef={backgroundFileRef}
                      onDraftSaved={() =>
                        showStudioToast("Draft saved. Proceed to publish.")
                      }
                      onPublished={() =>
                        showStudioToast(
                          "Proceed to make it default and view in the HMI section.",
                        )
                      }
                    />
                  </>
                ) : null}
              </div>
            ))}
            <ScreenCreateForm
              siteId={selection.siteId}
              lineId={selection.lineId}
              disabled={editor.isMutating || !editor.canManageHmi}
              onCreate={(body) => editor.createScreen(body)}
            />
          </HmiCollapsibleSection>
          ) : null}
          {editor.localDoc ? (
            <HmiPalette
              disabled={!editor.canEdit || mutationsBlocked}
              canvasWidth={editor.localDoc.canvasWidth}
              canvasHeight={editor.localDoc.canvasHeight}
              pinSectionsOpen={designFocus}
              onAdd={(el) => {
                editor.updateElements((els) => [...els, el], true);
                setSelection([el.id], el.id);
              }}
            />
          ) : null}
        </aside>
        <div className="flex min-h-0 flex-col gap-2 overflow-hidden">
          {editor.localDoc && editor.selectedScreenId ? (
            <>
              <div className="flex flex-wrap gap-2">
                {editor.versions.map((v) => (
                  <Button
                    key={v.id}
                    type="button"
                    size="sm"
                    variant={
                      editor.localDoc?.versionId === v.id ? "secondary" : "ghost"
                    }
                    disabled={editor.isMutating}
                    onClick={() => {
                      void editor.pickVersion(v.id, () => confirmDiscard());
                    }}
                  >
                    v{v.versionNumber} {v.status}
                  </Button>
                ))}
              </div>
              <HmiEditorToolbar
                disabled={!editor.canEdit}
                selectedCount={selectedIds.length}
                gridEnabled={gridEnabled}
                gridSpacing={gridSpacing}
                onGridEnabled={setGridEnabled}
                onGridSpacing={setGridSpacing}
                canvasWidth={editor.localDoc.canvasWidth}
                canvasHeight={editor.localDoc.canvasHeight}
                onCanvasSize={(w, h) => editor.patchCanvas(w, h, true)}
                onUndo={() => editor.undo()}
                onRedo={() => editor.redo()}
                canUndo={editor.historyCanUndo}
                canRedo={editor.historyCanRedo}
                onZoomIn={() => setZoom((z) => Math.min(4, z * 1.1))}
                onZoomOut={() => setZoom((z) => Math.max(0.25, z / 1.1))}
                onZoomFit={() => {
                  setZoom(1);
                  setPan({ x: 0, y: 0 });
                }}
                onAlign={layout.align}
                onDistribute={layout.distribute}
                onMatch={layout.match}
                onZ={(mode) => {
                  if (mode === "front") layout.zFront();
                  else if (mode === "back") layout.zBack();
                  else if (mode === "fwd") layout.zFwd();
                  else layout.zBwd();
                }}
                onGroup={groupSelection}
                onUngroup={ungroupSelection}
                canGroup={canGroupSelection}
                canUngroup={canUngroupSelection}
              />
              {showDesignFocusToggle && !designFocus ? (
                <div className="flex shrink-0 justify-end">
                  <HmiDesignFocusToggle
                    active={false}
                    onToggle={() => setDesignFocus(true)}
                  />
                </div>
              ) : null}
              <HmiEditorViewport
                canvasWidth={editor.localDoc.canvasWidth}
                canvasHeight={editor.localDoc.canvasHeight}
                elements={editor.localDoc.elements}
                hasBackground={editor.localDoc.hasBackground}
                screenId={editor.selectedScreenId}
                versionId={editor.localDoc.versionId}
                backgroundRevision={editor.localDoc.revision}
                selectedIds={selectedIds}
                anchorId={anchorId}
                canEdit={editor.canEdit}
                gridEnabled={gridEnabled}
                gridSpacing={gridSpacing}
                zoom={zoom}
                setZoom={setZoom}
                pan={pan}
                setPan={setPan}
                onSelect={setSelection}
                onElementsChange={(next, record) =>
                  editor.updateElements(() => next, record)
                }
                onDropWidget={(type, x, y) => {
                  const el = createPaletteElement(
                    type,
                    editor.localDoc!.canvasWidth,
                    editor.localDoc!.canvasHeight,
                    x,
                    y,
                  );
                  if (!el) return;
                  editor.updateElements((els) => [...els, el], true);
                  setSelection([el.id], el.id);
                }}
                onWidgetContextMenu={(el, clientX, clientY) => {
                  setSelection([el.id], el.id);
                  setCtxMenu({ x: clientX, y: clientY });
                }}
                editingElementId={editingLabelId}
                onBeginLabelEdit={setEditingLabelId}
                renderElement={(el) => (
                  <HmiElementView
                    el={el}
                    mode="studio"
                    rowByTag={rowByTag}
                    tagMeta={tagMeta}
                    edgeHealth={null}
                    siteLifecycle={site?.lifecycle}
                    lineLifecycle={line?.lifecycle}
                    selected={selectedIds.includes(el.id)}
                    labelEditing={editingLabelId === el.id}
                    onCommitLabel={(value) => {
                      editor.updateElements(
                        (els) => els.map((item) => (item.id === el.id ? applyCanvasLabel(item, value) : item)),
                        true,
                      );
                      setEditingLabelId(null);
                    }}
                    onCancelLabelEdit={() => setEditingLabelId(null)}
                  />
                )}
              />
              {editor.localDoc.status === "PUBLISHED" ? (
                <p className="text-sm text-muted-foreground">
                  This version is fixed. Start a new draft to edit the screen.
                </p>
              ) : null}
              {editor.localDoc.status === "ARCHIVED" ? (
                <p className="text-sm text-muted-foreground">
                  This archived version is read-only. Copy it into a new draft (delete any existing
                  draft first), or delete it if you no longer need the history.
                </p>
              ) : null}
            </>
          ) : editor.selectedScreenId ? (
            <p className="text-sm text-muted-foreground">
              This screen has no draft yet. Create a blank draft to start editing.
            </p>
          ) : (
            <p className="text-sm text-muted-foreground">Select a screen to edit.</p>
          )}
        </div>
        <aside
          className={cn(
            "flex min-h-0 flex-col gap-3",
            designFocus && "overflow-hidden",
          )}
        >
          {designFocus && showDesignFocusToggle ? (
            <div className="flex shrink-0 flex-col gap-2">
              <p className="font-display text-compact uppercase tracking-wide text-muted-foreground">
                Design focus · {selectedScreenName}
              </p>
              <HmiDesignFocusToggle
                active
                onToggle={() => setDesignFocus(false)}
              />
            </div>
          ) : null}
          {editor.localDoc ? (
            <div className={cn(designFocus && "shrink-0")}>
              <HmiLayersPanel
                elements={editor.localDoc.elements}
                selectedIds={selectedIds}
                onSelect={setSelection}
                compact={designFocus}
              />
            </div>
          ) : null}
          <HmiInspector
            element={selectedEl}
            readOnly={inspectorReadOnly}
            screens={editor.screens}
            tags={tagOptions}
            className={designFocus ? "min-h-0 flex-1 pb-2" : undefined}
            onChange={(next) => {
              editor.updateElements(
                (els) => els.map((e) => (e.id === next.id ? next : e)),
                true,
              );
            }}
          />
        </aside>
        </div>
      </div>
    </div>
  );
}

function HmiStudioToast({
  message,
  onDismiss,
}: {
  message: string | null;
  onDismiss: () => void;
}) {
  if (!message) return null;
  return (
    <div
      role="status"
      data-testid="hmi-studio-toast"
      className={cn(
        "fixed bottom-6 right-6 z-[60] w-[min(100vw-2rem,22rem)] rounded-sm border border-border bg-card px-4 py-3 pr-10 text-sm text-foreground shadow-[inset_0_1px_0_0_rgba(255,255,255,0.06)]",
      )}
    >
      <p>{message}</p>
      <Button
        type="button"
        variant="ghost"
        size="sm"
        className="absolute right-1 top-1 h-7 w-7 p-0"
        aria-label="Dismiss"
        onClick={onDismiss}
      >
        ×
      </Button>
    </div>
  );
}

function HmiDesignFocusToggle({
  active,
  onToggle,
}: {
  active: boolean;
  onToggle: () => void;
}) {
  return (
    <Button
      type="button"
      size="sm"
      variant={active ? "secondary" : "ghost"}
      data-testid="hmi-design-focus-toggle"
      aria-label={active ? "Exit design focus" : "Design focus"}
      aria-pressed={active}
      onClick={onToggle}
    >
      {active ? <Minimize2 className="h-4 w-4" aria-hidden /> : <Maximize2 className="h-4 w-4" aria-hidden />}
      {active ? "Exit design focus" : "Design focus"}
    </Button>
  );
}

function HmiStudioDraftActions({
  editor,
  canPublish,
  mayPublish,
  canStartDraft,
  hasPublishedVersion,
  mutationsBlocked,
  backgroundActionsDisabled,
  backgroundFileRef,
  onDraftSaved,
  onPublished,
}: {
  editor: ReturnType<typeof useHmiStudioEditor>;
  canPublish: boolean;
  mayPublish: boolean;
  canStartDraft: boolean;
  hasPublishedVersion: boolean;
  mutationsBlocked: boolean;
  backgroundActionsDisabled: boolean;
  backgroundFileRef: RefObject<HTMLInputElement | null>;
  onDraftSaved: () => void;
  onPublished: () => void;
}) {
  return (
    <div className="flex flex-col gap-2 border border-border px-2 py-2">
      <CommandButtonWithInfo termId="hmi.save-draft" showDisclosure={false}>
        <Button
          type="button"
          size="sm"
          disabled={!editor.canEdit || mutationsBlocked || editor.hasConflict || !editor.localDoc}
          onClick={() =>
            void (async () => {
              if (await editor.saveDraft()) onDraftSaved();
            })()
          }
        >
          Save draft
        </Button>
      </CommandButtonWithInfo>
      <div className="flex flex-col gap-1.5">
        <span className="text-xs font-medium text-muted-foreground">Background</span>
        <div className="flex flex-wrap items-center gap-2">
          <Button
            type="button"
            variant="secondary"
            size="sm"
            disabled={backgroundActionsDisabled}
            onClick={() => backgroundFileRef.current?.click()}
          >
            {editor.localDoc?.hasBackground ? "Replace image" : "Choose image"}
          </Button>
          {editor.localDoc?.hasBackground &&
          editor.canEdit &&
          editor.localDoc.status === "DRAFT" ? (
            <Button
              type="button"
              variant="ghost"
              size="sm"
              disabled={backgroundActionsDisabled}
              onClick={() => void editor.removeBackground()}
            >
              Remove
            </Button>
          ) : null}
          <input
            ref={backgroundFileRef}
            type="file"
            accept="image/jpeg,image/png,image/webp"
            className="hidden"
            disabled={backgroundActionsDisabled}
            onChange={(e) => {
              const file = e.target.files?.[0];
              if (!file) return;
              if (file.size > HMI_MAX_BACKGROUND_BYTES) {
                editor.setBanner("Background too large");
                return;
              }
              void editor.uploadBackground(file);
              e.target.value = "";
            }}
          />
        </div>
        <p className="text-xs text-muted-foreground">
          {editor.localDoc?.hasBackground
            ? `${editor.localDoc.backgroundContentType ?? "Image"} attached`
            : "JPEG, PNG, or WebP · max 10 MB"}
        </p>
      </div>
      {canPublish ? (
        <CommandButtonWithInfo termId="hmi.publish-screen">
          <Button
            type="button"
            variant="default"
            size="sm"
            disabled={!mayPublish || mutationsBlocked}
            onClick={() =>
              void (async () => {
                const ok =
                  editor.localDoc?.status === "ARCHIVED"
                    ? await editor.republishArchivedVersion()
                    : await editor.publishDraft();
                if (ok) onPublished();
              })()
            }
          >
            Publish
          </Button>
        </CommandButtonWithInfo>
      ) : null}
      {canStartDraft ? (
        <>
          {hasPublishedVersion && editor.localDoc?.status !== "ARCHIVED" ? (
            <Button
              type="button"
              variant="secondary"
              size="sm"
              onClick={() => void editor.cloneDraft()}
            >
              Duplicate published
            </Button>
          ) : null}
          <Button
            type="button"
            variant="secondary"
            size="sm"
            onClick={() => void editor.createBlankDraft()}
          >
            Blank draft
          </Button>
        </>
      ) : null}
      {editor.localDoc?.status === "DRAFT" ? (
        <CommandButtonWithInfo termId="hmi.delete-draft" showDisclosure={false}>
          <Button
            type="button"
            variant="danger"
            size="sm"
            disabled={!editor.canEdit || mutationsBlocked || editor.hasConflict}
            onClick={() => void editor.deleteDraft()}
          >
            Delete draft
          </Button>
        </CommandButtonWithInfo>
      ) : null}
      {editor.localDoc?.status === "ARCHIVED" && editor.canManageHmi ? (
        <>
          {canStartDraft ? (
            <CommandButtonWithInfo termId="hmi.fork-version" showDisclosure={false}>
              <Button
                type="button"
                variant="secondary"
                size="sm"
                disabled={mutationsBlocked}
                onClick={() => void editor.forkVersionIntoDraft()}
              >
                Draft from this version
              </Button>
            </CommandButtonWithInfo>
          ) : null}
          <Button
            type="button"
            variant="danger"
            size="sm"
            disabled={mutationsBlocked}
            onClick={() => void editor.deleteArchivedVersion()}
          >
            Delete archived
          </Button>
        </>
      ) : null}
    </div>
  );
}

function ScreenRowActions({
  screen,
  disabled,
  onRename,
  onSetDefault,
  onDelete,
}: {
  screen: HmiScreenResponse;
  disabled: boolean;
  onRename: (name: string) => Promise<boolean>;
  onSetDefault: () => Promise<void>;
  onDelete: () => void;
}) {
  const [name, setName] = useState(screen.name);
  useEffect(() => {
    setName(screen.name);
  }, [screen.id, screen.name]);
  return (
    <div className="flex flex-col gap-1 border border-border px-2 py-2">
      <p className="font-mono text-xs text-muted-foreground">{screen.screenCode}</p>
      <Input
        aria-label="Screen name"
        value={name}
        disabled={disabled}
        onChange={(e) => setName(e.target.value)}
      />
      <Button
        type="button"
        size="sm"
        variant="secondary"
        disabled={disabled || !name.trim() || name.trim() === screen.name}
        onClick={() => {
          void onRename(name);
        }}
      >
        Save name
      </Button>
      <DefaultScreenAction screen={screen} disabled={disabled} onSetDefault={onSetDefault} />
      <CommandButtonWithInfo termId="hmi.delete-screen" showDisclosure={false}>
        <Button type="button" size="sm" variant="danger" disabled={disabled} onClick={onDelete}>
          Delete screen
        </Button>
      </CommandButtonWithInfo>
    </div>
  );
}

function DefaultScreenAction({
  screen,
  disabled,
  onSetDefault,
}: {
  screen: HmiScreenResponse;
  disabled: boolean;
  onSetDefault: () => Promise<void>;
}) {
  if (screen.isDefault) return null;
  if (screen.publishedVersionNumber == null) {
    return (
      <p className="text-compact text-muted-foreground">
        Publish a version to set this as the default screen.
      </p>
    );
  }
  return (
    <CommandButtonWithInfo termId="hmi.set-default-screen" showDisclosure={false}>
      <Button
        type="button"
        size="sm"
        variant="secondary"
        disabled={disabled}
        onClick={() => {
          void onSetDefault();
        }}
      >
        Set as default
      </Button>
    </CommandButtonWithInfo>
  );
}

function ScreenCreateForm({
  siteId,
  lineId,
  disabled,
  onCreate,
}: {
  siteId: string;
  lineId: string;
  disabled: boolean;
  onCreate: (body: {
    siteId: string;
    lineId: string;
    screenCode: string;
    name: string;
    isDefault: boolean;
  }) => Promise<boolean>;
}) {
  const [code, setCode] = useState("");
  const [name, setName] = useState("");
  return (
    <div className="mt-2 border-t border-border pt-2">
      <Input placeholder="screen_code" value={code} disabled={disabled} onChange={(e) => setCode(e.target.value)} />
      <Input placeholder="Name" value={name} disabled={disabled} onChange={(e) => setName(e.target.value)} className="mt-1" />
      <CommandButtonWithInfo termId="hmi.create-screen" showDisclosure={false}>
        <Button
          type="button"
          size="sm"
          className="mt-1 w-full"
          disabled={disabled || !code.trim() || !name.trim()}
          onClick={() => {
            void onCreate({
              siteId,
              lineId,
              screenCode: code.trim(),
              name: name.trim(),
              isDefault: false,
            }).then((created) => {
              if (created) {
                setCode("");
                setName("");
              }
            });
          }}
        >
          Create new screen
        </Button>
      </CommandButtonWithInfo>
    </div>
  );
}

function StudioForbidden({
  selection,
  catalog,
  replaceSelection,
}: {
  selection: { siteId: string; lineId: string };
  catalog: ReturnType<typeof useSiteLineSelection>["catalog"];
  replaceSelection: (siteId: string, lineId: string) => void;
}) {
  const qs = `?siteId=${encodeURIComponent(selection.siteId)}&lineId=${encodeURIComponent(selection.lineId)}`;
  return (
    <div className="flex flex-col gap-4">
      <ConsoleHeader
        catalog={catalog}
        siteId={selection.siteId}
        lineId={selection.lineId}
        onSiteChange={(siteId) => replaceSelection(siteId, selection.lineId)}
        onLineChange={(lineId) => replaceSelection(selection.siteId, lineId)}
      />
      <p className="text-sm text-muted-foreground">
        You do not have permission to edit HMI screens.{" "}
        <Link href={`/hmi${qs}`} className="text-cyan-400">
          Open runtime
        </Link>
      </p>
    </div>
  );
}