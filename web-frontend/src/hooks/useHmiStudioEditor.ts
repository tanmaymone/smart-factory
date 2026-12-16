"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import {
  createHmiDraft,
  createHmiScreen,
  deleteHmiScreen,
  deleteHmiVersion,
  forkHmiVersion,
  getHmiVersion,
  listHmiScreens,
  listHmiVersions,
  patchHmiScreen,
  publishHmiVersion,
  republishHmiArchivedVersion,
  updateHmiDraft,
  removeHmiBackground,
  uploadHmiBackground,
} from "@/lib/hmiApi";
import {
  HMI_DEFAULT_CANVAS,
  HmiApiError,
  type HmiElement,
  type HmiScreenResponse,
  type HmiVersionResponse,
  type HmiVersionStatus,
} from "@/lib/hmiTypes";
import {
  isHmiDraftDirty,
  stripUndefinedDeep,
  type HmiDraftEditable,
} from "@/lib/hmiAst";
import { coerceElementsFromApi } from "@/lib/hmi/coerceElements";
import { clamp } from "@/lib/hmiScale";
import { duplicateElements, pasteClipboard } from "@/lib/hmi/clipboard";
import { formatPublishErrors, isHmiWriteForbidden } from "@/lib/hmi/studioErrors";
import { useHmiStudioHistory } from "@/hooks/useHmiStudioHistory";

export type StudioLocalDoc = HmiDraftEditable & {
  revision: number;
  screenId: string;
  versionId: string;
  versionNumber: number;
  status: HmiVersionStatus;
  hasBackground: boolean;
  backgroundContentType: string | null;
};

function versionToDoc(v: HmiVersionResponse): StudioLocalDoc {
  return {
    canvasWidth: v.canvasWidth,
    canvasHeight: v.canvasHeight,
    elements: coerceElementsFromApi(v.elements),
    revision: v.revision,
    screenId: v.screenId,
    versionId: v.id,
    versionNumber: v.versionNumber,
    status: v.status,
    hasBackground: v.hasBackground,
    backgroundContentType: v.backgroundContentType,
  };
}

function editableSnapshot(doc: StudioLocalDoc): HmiDraftEditable {
  return {
    canvasWidth: doc.canvasWidth,
    canvasHeight: doc.canvasHeight,
    elements: doc.elements,
  };
}

function resetEditorFlags(
  setters: {
    setHasConflict: (v: boolean) => void;
    setWriteForbidden: (v: boolean) => void;
    setPublishForbidden: (v: boolean) => void;
    setVersionImmutable: (v: boolean) => void;
    setResolvingConflict: (v: boolean) => void;
  },
) {
  setters.setHasConflict(false);
  setters.setVersionImmutable(false);
  setters.setResolvingConflict(false);
}

export function useHmiStudioEditor(siteId: string, lineId: string) {
  const [screens, setScreens] = useState<HmiScreenResponse[]>([]);
  const [selectedScreenId, setSelectedScreenId] = useState<string | null>(null);
  const [versions, setVersions] = useState<HmiVersionResponse[]>([]);
  const [localDoc, setLocalDoc] = useState<StudioLocalDoc | null>(null);
  const [savedSnapshot, setSavedSnapshot] = useState<HmiDraftEditable | null>(null);
  const [isLoadingVersions, setIsLoadingVersions] = useState(false);
  const [isMutating, setIsMutating] = useState(false);
  const [hasConflict, setHasConflict] = useState(false);
  const [writeForbidden, setWriteForbidden] = useState(false);
  const [publishForbidden, setPublishForbidden] = useState(false);
  const [versionImmutable, setVersionImmutable] = useState(false);
  const [resolvingConflict, setResolvingConflict] = useState(false);
  const [banner, setBanner] = useState<string | null>(null);
  const [publishErrors, setPublishErrors] = useState<string[]>([]);
  const [publishErrorElementIndex, setPublishErrorElementIndex] = useState<number | null>(null);

  const clipboardRef = useRef<HmiElement[] | null>(null);
  const mutatingRef = useRef<string | null>(null);
  const scopeGenRef = useRef(0);
  const screenGenRef = useRef(0);
  const versionGenRef = useRef(0);
  const requestGenRef = useRef(0);

  const {
    resetHistory,
    commitHistory,
    undoHistory,
    redoHistory,
    historyCanUndo,
    historyCanRedo,
    historyTick,
  } = useHmiStudioHistory();
  void historyTick;

  const dirty =
    localDoc != null &&
    savedSnapshot != null &&
    isHmiDraftDirty(editableSnapshot(localDoc), savedSnapshot);

  const canEdit = useMemo(
    () =>
      localDoc?.status === "DRAFT" &&
      !writeForbidden &&
      !versionImmutable &&
      !resolvingConflict,
    [localDoc?.status, writeForbidden, versionImmutable, resolvingConflict],
  );

  const canManageHmi = !writeForbidden;

  const bumpRequestGen = useCallback(() => {
    requestGenRef.current += 1;
    resetEditorFlags({
      setHasConflict,
      setWriteForbidden,
      setPublishForbidden,
      setVersionImmutable,
      setResolvingConflict,
    });
  }, []);

  const applyDocFromHistory = useCallback(
    (snap: HmiDraftEditable) => {
      setLocalDoc((prev) =>
        prev ? { ...prev, ...snap } : prev,
      );
    },
    [],
  );

  const commitEditable = useCallback(() => {
    if (!localDoc || !canEdit) return;
    commitHistory(editableSnapshot(localDoc));
  }, [localDoc, canEdit, commitHistory]);

  const tryClaimMutation = useCallback((token: string): boolean => {
    if (mutatingRef.current != null || isMutating) return false;
    mutatingRef.current = token;
    setIsMutating(true);
    return true;
  }, [isMutating]);

  const releaseMutation = useCallback((token: string, gen: number, expectedGen: number) => {
    if (gen !== expectedGen) return;
    if (mutatingRef.current === token) {
      mutatingRef.current = null;
      setIsMutating(false);
    }
  }, []);

  const handleWriteError = useCallback((err: unknown, route: "write" | "publish") => {
    if (!(err instanceof HmiApiError)) {
      setBanner("Request failed");
      return;
    }
    if (err.status === 403 && err.body.code === "FORBIDDEN") {
      if (route === "publish") {
        setPublishForbidden(true);
        setBanner(err.body.message);
      } else {
        setWriteForbidden(true);
        setBanner(err.body.message);
      }
      return;
    }
    if (err.body.code === "HMI_VERSION_CONFLICT") {
      setHasConflict(true);
      setBanner(err.body.message);
      return;
    }
    if (
      err.body.code === "HMI_VERSION_IMMUTABLE" ||
      err.body.code === "HMI_VERSION_NOT_DRAFT"
    ) {
      setVersionImmutable(true);
      setHasConflict(false);
      setBanner(err.body.message);
      return;
    }
    setBanner(err.body.message);
  }, []);

  const loadScreens = useCallback(
    async (signal?: AbortSignal) => {
      const gen = ++scopeGenRef.current;
      const rows = await listHmiScreens(siteId, lineId, signal);
      if (gen !== scopeGenRef.current) return;
      setScreens(rows);
    },
    [siteId, lineId],
  );

  const refreshScreenList = useCallback(async (signal?: AbortSignal) => {
    const gen = scopeGenRef.current;
    const rows = await listHmiScreens(siteId, lineId, signal);
    if (scopeGenRef.current === gen) setScreens(rows);
  }, [siteId, lineId]);

  useEffect(() => {
    scopeGenRef.current += 1;
    screenGenRef.current += 1;
    versionGenRef.current += 1;
    requestGenRef.current += 1;
    mutatingRef.current = null;
    setIsMutating(false);
    setWriteForbidden(false);
    setPublishForbidden(false);
    resetEditorFlags({
      setHasConflict,
      setWriteForbidden,
      setPublishForbidden,
      setVersionImmutable,
      setResolvingConflict,
    });
    setSelectedScreenId(null);
    setVersions([]);
    setLocalDoc(null);
    setSavedSnapshot(null);
    resetHistory(null);
    const controller = new AbortController();
    void loadScreens(controller.signal).catch(() => undefined);
    return () => controller.abort();
  }, [siteId, lineId, loadScreens, resetHistory]);

  const mergeVersionIntoList = useCallback((v: HmiVersionResponse) => {
    setVersions((prev) => {
      const idx = prev.findIndex((row) => row.id === v.id);
      if (idx === -1) return [...prev, v];
      const next = [...prev];
      next[idx] = v;
      return next;
    });
  }, []);

  const syncLoadedVersion = useCallback(
    (v: HmiVersionResponse) => {
      const doc = versionToDoc(v);
      setLocalDoc(doc);
      setSavedSnapshot(editableSnapshot(doc));
      resetHistory(editableSnapshot(doc));
      mergeVersionIntoList(v);
    },
    [resetHistory, mergeVersionIntoList],
  );

  const openScreen = useCallback(
    async (screenId: string) => {
      if (mutatingRef.current != null) return;
      screenGenRef.current += 1;
      versionGenRef.current += 1;
      bumpRequestGen();
      mutatingRef.current = null;
      setIsMutating(false);
      setLocalDoc(null);
      setSavedSnapshot(null);
      setVersions([]);
      setSelectedScreenId(screenId);
      setIsLoadingVersions(true);
      const screenGen = screenGenRef.current;
      const controller = new AbortController();
      try {
        const vers = await listHmiVersions(screenId, controller.signal);
        if (screenGen !== screenGenRef.current) return;
        setVersions(vers);
        const draft = vers.find((v) => v.status === "DRAFT");
        const target = draft ?? vers.find((v) => v.status === "PUBLISHED");
        if (!target) {
          setIsLoadingVersions(false);
          return;
        }
        const vGen = ++versionGenRef.current;
        const v = await getHmiVersion(screenId, target.id, controller.signal);
        if (screenGen !== screenGenRef.current || vGen !== versionGenRef.current) return;
        syncLoadedVersion(v);
      } catch (err) {
        if (screenGen === screenGenRef.current) {
          setBanner(err instanceof HmiApiError ? err.body.message : "Failed to load versions");
        }
      } finally {
        if (screenGen === screenGenRef.current) setIsLoadingVersions(false);
      }
    },
    [bumpRequestGen, syncLoadedVersion],
  );

  const recoverVersionNotFound = useCallback(
    async (screenId: string | null) => {
      if (!screenId) return;
      mutatingRef.current = null;
      setIsMutating(false);
      setBanner("Version not found — reloading screen.");
      await openScreen(screenId);
    },
    [openScreen],
  );

  const selectVersion = useCallback(
    async (screenId: string, versionId: string) => {
      if (mutatingRef.current != null) return;
      versionGenRef.current += 1;
      bumpRequestGen();
      const gen = versionGenRef.current;
      mutatingRef.current = null;
      setIsMutating(false);
      setLocalDoc(null);
      setSavedSnapshot(null);
      setIsLoadingVersions(true);
      const controller = new AbortController();
      try {
        const v = await getHmiVersion(screenId, versionId, controller.signal);
        if (gen !== versionGenRef.current) return;
        syncLoadedVersion(v);
      } catch (err) {
        if (gen !== versionGenRef.current) return;
        if (err instanceof HmiApiError && err.body.code === "HMI_VERSION_NOT_FOUND") {
          await recoverVersionNotFound(screenId);
          return;
        }
        setBanner(err instanceof HmiApiError ? err.body.message : "Failed to load version");
      } finally {
        if (gen === versionGenRef.current) setIsLoadingVersions(false);
      }
    },
    [bumpRequestGen, recoverVersionNotFound, syncLoadedVersion],
  );

  const pickScreen = useCallback(
    async (screenId: string, confirmDirty: () => boolean) => {
      if (isMutating) return;
      if (dirty && !confirmDirty()) return;
      await openScreen(screenId);
    },
    [dirty, isMutating, openScreen],
  );

  const pickVersion = useCallback(
    async (versionId: string, confirmDirty: () => boolean) => {
      if (!selectedScreenId || isMutating) return;
      if (dirty && !confirmDirty()) return;
      await selectVersion(selectedScreenId, versionId);
    },
    [selectedScreenId, isMutating, dirty, selectVersion],
  );

  const updateElements = useCallback(
    (updater: (els: HmiElement[]) => HmiElement[], recordHistory = false) => {
      if (!canEdit) return;
      setLocalDoc((prev) => {
        if (!prev || prev.status !== "DRAFT") return prev;
        const next = { ...prev, elements: updater(prev.elements) };
        if (recordHistory) {
          queueMicrotask(() => commitHistory(editableSnapshot(next)));
        }
        return next;
      });
    },
    [canEdit, commitHistory],
  );

  const patchCanvas = useCallback(
    (width: number, height: number, recordHistory = false) => {
      if (!canEdit) return;
      const cw = clamp(Math.round(width), 64, 4096);
      const ch = clamp(Math.round(height), 64, 4096);
      setLocalDoc((prev) => {
        if (!prev) return prev;
        const next = { ...prev, canvasWidth: cw, canvasHeight: ch };
        if (recordHistory) {
          queueMicrotask(() => commitHistory(editableSnapshot(next)));
        }
        return next;
      });
    },
    [canEdit, commitHistory],
  );

  const applyEditable = useCallback(
    (snap: HmiDraftEditable, recordHistory = true) => {
      if (!canEdit) return;
      setLocalDoc((prev) => (prev ? { ...prev, ...snap } : prev));
      if (recordHistory) commitHistory(snap);
    },
    [canEdit, commitHistory],
  );

  const saveDraft = useCallback(async (): Promise<boolean> => {
    if (!selectedScreenId || !localDoc || !canEdit || hasConflict) return false;
    if (isLoadingVersions) return false;
    if (localDoc.screenId !== selectedScreenId) {
      await recoverVersionNotFound(selectedScreenId);
      return false;
    }
    const token = `save-${Date.now()}`;
    if (!tryClaimMutation(token)) return false;
    const gen = versionGenRef.current;
    try {
      const body = stripUndefinedDeep({
        expectedRevision: localDoc.revision,
        canvasWidth: localDoc.canvasWidth,
        canvasHeight: localDoc.canvasHeight,
        elements: localDoc.elements,
      });
      const updated = await updateHmiDraft(selectedScreenId, localDoc.versionId, body);
      if (gen !== versionGenRef.current) return false;
      setLocalDoc((prev) => (prev ? { ...prev, revision: updated.revision } : prev));
      const snap = {
        canvasWidth: updated.canvasWidth,
        canvasHeight: updated.canvasHeight,
        elements: updated.elements,
      };
      setSavedSnapshot(snap);
      resetHistory(snap);
      setVersions((prev) => prev.map((v) => (v.id === updated.id ? updated : v)));
      setHasConflict(false);
      setBanner(null);
      return true;
    } catch (err) {
      if (gen !== versionGenRef.current) return false;
      if (
        err instanceof HmiApiError &&
        err.body.code === "HMI_VERSION_NOT_FOUND"
      ) {
        await recoverVersionNotFound(selectedScreenId);
        return false;
      }
      handleWriteError(err, "write");
      return false;
    } finally {
      releaseMutation(token, gen, gen);
    }
  }, [
    selectedScreenId,
    localDoc,
    canEdit,
    hasConflict,
    isLoadingVersions,
    recoverVersionNotFound,
    tryClaimMutation,
    releaseMutation,
    handleWriteError,
    resetHistory,
  ]);

  const uploadBackground = useCallback(
    async (file: File) => {
      if (!selectedScreenId || !localDoc || !canEdit || hasConflict) return;
      if (isLoadingVersions) return;
      const token = `bg-${Date.now()}`;
      if (!tryClaimMutation(token)) return;
      const gen = versionGenRef.current;
      try {
        const res = await uploadHmiBackground(
          selectedScreenId,
          localDoc.versionId,
          file,
          localDoc.revision,
        );
        if (gen !== versionGenRef.current) return;
        setLocalDoc((prev) =>
          prev
            ? {
                ...prev,
                revision: res.revision,
                hasBackground: true,
                backgroundContentType: res.contentType,
              }
            : prev,
        );
        setVersions((prev) =>
          prev.map((v) =>
            v.id === localDoc.versionId
              ? { ...v, revision: res.revision, hasBackground: true, backgroundContentType: res.contentType }
              : v,
          ),
        );
      } catch (err) {
        if (gen !== versionGenRef.current) return;
        handleWriteError(err, "write");
      } finally {
        releaseMutation(token, gen, gen);
      }
    },
    [
      selectedScreenId,
      localDoc,
      canEdit,
      hasConflict,
      isLoadingVersions,
      tryClaimMutation,
      releaseMutation,
      handleWriteError,
    ],
  );

  const removeBackground = useCallback(
    async () => {
      if (!selectedScreenId || !localDoc || !canEdit || hasConflict) return;
      if (!localDoc.hasBackground) return;
      if (isLoadingVersions) return;
      const token = `bg-rm-${Date.now()}`;
      if (!tryClaimMutation(token)) return;
      const gen = versionGenRef.current;
      try {
        const res = await removeHmiBackground(
          selectedScreenId,
          localDoc.versionId,
          localDoc.revision,
        );
        if (gen !== versionGenRef.current) return;
        setLocalDoc((prev) =>
          prev
            ? {
                ...prev,
                revision: res.revision,
                hasBackground: false,
                backgroundContentType: null,
              }
            : prev,
        );
        setVersions((prev) =>
          prev.map((v) =>
            v.id === localDoc.versionId
              ? {
                  ...v,
                  revision: res.revision,
                  hasBackground: false,
                  backgroundContentType: null,
                }
              : v,
          ),
        );
      } catch (err) {
        if (gen !== versionGenRef.current) return;
        handleWriteError(err, "write");
      } finally {
        releaseMutation(token, gen, gen);
      }
    },
    [
      selectedScreenId,
      localDoc,
      canEdit,
      hasConflict,
      isLoadingVersions,
      tryClaimMutation,
      releaseMutation,
      handleWriteError,
    ],
  );

  const canPublishDraft = useMemo(() => {
    return (
      !publishForbidden &&
      !dirty &&
      !hasConflict &&
      !resolvingConflict &&
      !versionImmutable &&
      localDoc?.status === "DRAFT"
    );
  }, [publishForbidden, dirty, hasConflict, resolvingConflict, versionImmutable, localDoc?.status]);

  const canRepublishArchived = useMemo(() => {
    const hasDraft = versions.some((v) => v.status === "DRAFT");
    return (
      !publishForbidden &&
      localDoc?.status === "ARCHIVED" &&
      !hasDraft &&
      !hasConflict &&
      !resolvingConflict &&
      !isLoadingVersions
    );
  }, [
    publishForbidden,
    localDoc?.status,
    versions,
    hasConflict,
    resolvingConflict,
    isLoadingVersions,
  ]);

  const publishDraft = useCallback(async (): Promise<boolean> => {
    if (!selectedScreenId || !localDoc || !canPublishDraft) return false;
    if (isLoadingVersions) return false;
    const token = `pub-${Date.now()}`;
    if (!tryClaimMutation(token)) return false;
    const gen = versionGenRef.current;
    setPublishErrors([]);
    setPublishErrorElementIndex(null);
    try {
      const updated = await publishHmiVersion(selectedScreenId, localDoc.versionId, {
        expectedRevision: localDoc.revision,
      });
      if (gen !== versionGenRef.current) return false;
      syncLoadedVersion(updated);
      const vers = await listHmiVersions(selectedScreenId);
      if (gen !== versionGenRef.current) return false;
      setVersions(vers);
      const scopeGen = scopeGenRef.current;
      try {
        await refreshScreenList();
      } catch {
        if (scopeGenRef.current === scopeGen) {
          setBanner("Published; screen list refresh failed — reload the page if counts look stale.");
        }
      }
      return true;
    } catch (err) {
      if (gen !== versionGenRef.current) return false;
      if (err instanceof HmiApiError) {
        if (err.status === 403 && err.body.code === "FORBIDDEN") {
          handleWriteError(err, "publish");
        } else if (err.body.code === "HMI_VERSION_CONFLICT") {
          handleWriteError(err, "write");
        } else {
          const { messages, elementIndex } = formatPublishErrors(err);
          setPublishErrors(messages);
          setPublishErrorElementIndex(elementIndex);
        }
      }
      return false;
    } finally {
      releaseMutation(token, gen, gen);
    }
  }, [
    selectedScreenId,
    localDoc,
    canPublishDraft,
    isLoadingVersions,
    tryClaimMutation,
    releaseMutation,
    handleWriteError,
    refreshScreenList,
    syncLoadedVersion,
  ]);

  const republishArchivedVersion = useCallback(async (): Promise<boolean> => {
    if (!selectedScreenId || !localDoc || !canRepublishArchived) return false;
    if (localDoc.status !== "ARCHIVED") return false;
    if (isLoadingVersions) return false;
    const token = `repub-${Date.now()}`;
    if (!tryClaimMutation(token)) return false;
    const gen = versionGenRef.current;
    setPublishErrors([]);
    setPublishErrorElementIndex(null);
    try {
      const updated = await republishHmiArchivedVersion(selectedScreenId, localDoc.versionId);
      if (gen !== versionGenRef.current) return false;
      syncLoadedVersion(updated);
      const vers = await listHmiVersions(selectedScreenId);
      if (gen !== versionGenRef.current) return false;
      setVersions(vers);
      const scopeGen = scopeGenRef.current;
      try {
        await refreshScreenList();
      } catch {
        if (scopeGenRef.current === scopeGen) {
          setBanner("Published; screen list refresh failed — reload the page if counts look stale.");
        }
      }
      return true;
    } catch (err) {
      if (gen !== versionGenRef.current) return false;
      if (err instanceof HmiApiError) {
        if (err.status === 403 && err.body.code === "FORBIDDEN") {
          handleWriteError(err, "publish");
        } else if (err.body.code === "HMI_VERSION_CONFLICT" || err.body.code === "HMI_DRAFT_EXISTS") {
          handleWriteError(err, "write");
          await openScreen(selectedScreenId);
        } else {
          const { messages, elementIndex } = formatPublishErrors(err);
          setPublishErrors(messages);
          setPublishErrorElementIndex(elementIndex);
        }
      }
      return false;
    } finally {
      releaseMutation(token, gen, gen);
    }
  }, [
    selectedScreenId,
    localDoc,
    canRepublishArchived,
    isLoadingVersions,
    tryClaimMutation,
    releaseMutation,
    handleWriteError,
    refreshScreenList,
    syncLoadedVersion,
    openScreen,
  ]);

  const conflictScope = useCallback(() => {
    const req = requestGenRef.current;
    const screenId = selectedScreenId;
    const versionId = localDoc?.versionId;
    return { req, screenId, versionId };
  }, [selectedScreenId, localDoc?.versionId]);

  const matchesConflictScope = useCallback(
    (req: number, screenId: string | null | undefined, versionId: string | undefined) =>
      req === requestGenRef.current &&
      screenId === selectedScreenId &&
      versionId === localDoc?.versionId,
    [selectedScreenId, localDoc?.versionId],
  );

  const resolveConflictDiscard = useCallback(async () => {
    if (!selectedScreenId || !localDoc) return;
    if (!window.confirm("Discard local edits and reload from server?")) return;
    const scope = conflictScope();
    setResolvingConflict(true);
    const token = `discard-${Date.now()}`;
    if (!tryClaimMutation(token)) {
      setResolvingConflict(false);
      return;
    }
    try {
      const v = await getHmiVersion(selectedScreenId, localDoc.versionId);
      if (!matchesConflictScope(scope.req, scope.screenId, scope.versionId)) return;
      syncLoadedVersion(v);
      setHasConflict(false);
      setVersionImmutable(false);
      setBanner(null);
    } finally {
      if (matchesConflictScope(scope.req, scope.screenId, scope.versionId)) {
        setResolvingConflict(false);
      }
      mutatingRef.current = null;
      setIsMutating(false);
    }
  }, [
    selectedScreenId,
    localDoc,
    conflictScope,
    matchesConflictScope,
    tryClaimMutation,
    syncLoadedVersion,
  ]);

  const resolveConflictOverwrite = useCallback(async () => {
    if (!selectedScreenId || !localDoc) return;
    if (!window.confirm("Overwrite server draft with your local edits?")) return;
    const scope = conflictScope();
    const astSnapshot = editableSnapshot(localDoc);
    setResolvingConflict(true);
    const token = `ow-${Date.now()}`;
    if (!tryClaimMutation(token)) {
      setResolvingConflict(false);
      return;
    }
    try {
      const server = await getHmiVersion(selectedScreenId, localDoc.versionId);
      if (!matchesConflictScope(scope.req, scope.screenId, scope.versionId)) return;
      if (server.status !== "DRAFT") {
        setVersionImmutable(true);
        setHasConflict(false);
        setBanner("Version is immutable");
        syncLoadedVersion(server);
        return;
      }
      const updated = await updateHmiDraft(selectedScreenId, localDoc.versionId, {
        expectedRevision: server.revision,
        canvasWidth: astSnapshot.canvasWidth,
        canvasHeight: astSnapshot.canvasHeight,
        elements: astSnapshot.elements,
      });
      if (!matchesConflictScope(scope.req, scope.screenId, scope.versionId)) return;
      setLocalDoc((prev) =>
        prev
          ? {
              ...prev,
              revision: updated.revision,
              elements: updated.elements,
              canvasWidth: updated.canvasWidth,
              canvasHeight: updated.canvasHeight,
            }
          : prev,
      );
      const snap = editableSnapshot(versionToDoc(updated));
      setSavedSnapshot(snap);
      resetHistory(snap);
      setHasConflict(false);
      setBanner(null);
      setVersions((prev) => prev.map((v) => (v.id === updated.id ? updated : v)));
    } catch (err) {
      if (!matchesConflictScope(scope.req, scope.screenId, scope.versionId)) return;
      if (err instanceof HmiApiError) {
        if (
          err.body.code === "HMI_VERSION_IMMUTABLE" ||
          err.body.code === "HMI_VERSION_NOT_DRAFT"
        ) {
          setVersionImmutable(true);
          setHasConflict(false);
          setBanner(err.body.message);
        } else if (err.body.code === "HMI_VERSION_CONFLICT") {
          setHasConflict(true);
          setBanner(err.body.message);
        } else {
          handleWriteError(err, "write");
        }
      }
    } finally {
      if (matchesConflictScope(scope.req, scope.screenId, scope.versionId)) {
        setResolvingConflict(false);
      }
      mutatingRef.current = null;
      setIsMutating(false);
    }
  }, [
    selectedScreenId,
    localDoc,
    conflictScope,
    matchesConflictScope,
    tryClaimMutation,
    handleWriteError,
    resetHistory,
  ]);

  const reloadVersion = useCallback(async () => {
    if (!selectedScreenId || !localDoc) return;
    const token = `reload-${Date.now()}`;
    if (!tryClaimMutation(token)) return;
    const gen = versionGenRef.current;
    try {
      const v = await getHmiVersion(selectedScreenId, localDoc.versionId);
      if (gen !== versionGenRef.current) return;
      syncLoadedVersion(v);
      setHasConflict(false);
      setBanner(null);
    } finally {
      releaseMutation(token, gen, gen);
    }
  }, [selectedScreenId, localDoc, tryClaimMutation, releaseMutation, syncLoadedVersion]);

  const replaceVersionsFromServer = useCallback(
    async (screenId: string, screenGen: number) => {
      const vers = await listHmiVersions(screenId);
      if (screenGen !== screenGenRef.current) return vers;
      setVersions(vers);
      return vers;
    },
    [],
  );

  const createBlankDraft = useCallback(async () => {
    if (!selectedScreenId || isMutating || !canManageHmi) return;
    const token = `draft-${Date.now()}`;
    if (!tryClaimMutation(token)) return;
    const gen = screenGenRef.current;
    try {
      const v = await createHmiDraft(selectedScreenId, {
        canvasWidth: HMI_DEFAULT_CANVAS.width,
        canvasHeight: HMI_DEFAULT_CANVAS.height,
        elements: [],
      });
      if (gen !== screenGenRef.current) return;
      await replaceVersionsFromServer(selectedScreenId, gen);
      if (gen !== screenGenRef.current) return;
      syncLoadedVersion(v);
    } catch (err) {
      if (isHmiWriteForbidden(err)) handleWriteError(err, "write");
      else if (err instanceof HmiApiError && err.body.code === "HMI_DRAFT_EXISTS") {
        await openScreen(selectedScreenId);
      } else {
        setBanner(err instanceof HmiApiError ? err.body.message : "Create draft failed");
      }
    } finally {
      releaseMutation(token, gen, gen);
    }
  }, [
    selectedScreenId,
    isMutating,
    canManageHmi,
    tryClaimMutation,
    releaseMutation,
    openScreen,
    handleWriteError,
    replaceVersionsFromServer,
    syncLoadedVersion,
  ]);

  const cloneDraft = useCallback(async () => {
    if (!selectedScreenId || isMutating || !canManageHmi) return;
    const token = `clone-${Date.now()}`;
    if (!tryClaimMutation(token)) return;
    const gen = screenGenRef.current;
    try {
      const v = await createHmiDraft(selectedScreenId, null);
      if (gen !== screenGenRef.current) return;
      await replaceVersionsFromServer(selectedScreenId, gen);
      if (gen !== screenGenRef.current) return;
      syncLoadedVersion(v);
    } catch (err) {
      if (isHmiWriteForbidden(err)) handleWriteError(err, "write");
      else setBanner(err instanceof HmiApiError ? err.body.message : "Clone failed");
    } finally {
      releaseMutation(token, gen, gen);
    }
  }, [
    selectedScreenId,
    isMutating,
    canManageHmi,
    tryClaimMutation,
    releaseMutation,
    handleWriteError,
    replaceVersionsFromServer,
    syncLoadedVersion,
  ]);

  const forkVersionIntoDraft = useCallback(async () => {
    if (!selectedScreenId || !localDoc || isMutating || !canManageHmi) return;
    if (localDoc.status !== "ARCHIVED" && localDoc.status !== "PUBLISHED") return;
    const token = `fork-${Date.now()}`;
    if (!tryClaimMutation(token)) return;
    const gen = screenGenRef.current;
    try {
      const v = await forkHmiVersion(selectedScreenId, localDoc.versionId);
      if (gen !== screenGenRef.current) return;
      await replaceVersionsFromServer(selectedScreenId, gen);
      if (gen !== screenGenRef.current) return;
      syncLoadedVersion(v);
    } catch (err) {
      if (isHmiWriteForbidden(err)) handleWriteError(err, "write");
      else if (err instanceof HmiApiError && err.body.code === "HMI_DRAFT_EXISTS") {
        await openScreen(selectedScreenId);
      } else {
        setBanner(err instanceof HmiApiError ? err.body.message : "Fork failed");
      }
    } finally {
      releaseMutation(token, gen, gen);
    }
  }, [
    selectedScreenId,
    localDoc,
    isMutating,
    canManageHmi,
    tryClaimMutation,
    releaseMutation,
    handleWriteError,
    replaceVersionsFromServer,
    syncLoadedVersion,
    openScreen,
  ]);

  const undo = useCallback(() => {
    if (!canEdit) return;
    const snap = undoHistory();
    if (snap) applyDocFromHistory(snap);
  }, [canEdit, undoHistory, applyDocFromHistory]);

  const redo = useCallback(() => {
    if (!canEdit) return;
    const snap = redoHistory();
    if (snap) applyDocFromHistory(snap);
  }, [canEdit, redoHistory, applyDocFromHistory]);

  const setClipboard = useCallback((els: HmiElement[]) => {
    clipboardRef.current = structuredClone(els);
  }, []);

  const cutSelection = useCallback(
    (ids: string[]) => {
      if (!canEdit || !localDoc) return;
      const cut = localDoc.elements.filter((e) => ids.includes(e.id));
      if (!cut.length) return;
      setClipboard(cut);
      updateElements((els) => els.filter((e) => !ids.includes(e.id)), true);
    },
    [canEdit, localDoc, setClipboard, updateElements],
  );

  const copySelection = useCallback(
    (ids: string[]) => {
      if (!localDoc) return;
      const copy = localDoc.elements.filter((e) => ids.includes(e.id));
      if (copy.length) setClipboard(copy);
    },
    [localDoc, setClipboard],
  );

  const pasteFromClipboard = useCallback(
    (idsToSelect: (nextIds: string[]) => void) => {
      if (!canEdit || !localDoc || !clipboardRef.current?.length) return;
      const pasted = pasteClipboard(
        clipboardRef.current,
        localDoc.canvasWidth,
        localDoc.canvasHeight,
      );
      updateElements((els) => [...els, ...pasted], true);
      idsToSelect(pasted.map((e) => e.id));
    },
    [canEdit, localDoc, updateElements],
  );

  const duplicateSelection = useCallback(
    (ids: string[], idsToSelect: (nextIds: string[]) => void) => {
      if (!canEdit || !localDoc) return;
      const src = localDoc.elements.filter((e) => ids.includes(e.id));
      const dup = duplicateElements(src, localDoc.canvasWidth, localDoc.canvasHeight);
      updateElements((els) => [...els, ...dup], true);
      idsToSelect(dup.map((e) => e.id));
    },
    [canEdit, localDoc, updateElements],
  );

  const readOnlyInspect = localDoc != null && !canEdit;

  return {
    screens,
    selectedScreenId,
    versions,
    localDoc,
    dirty,
    isLoadingVersions,
    isMutating,
    hasConflict,
    hasRevisionConflict: hasConflict,
    writeForbidden,
    publishForbidden,
    versionImmutable,
    resolvingConflict,
    canEdit,
    canPublishDraft,
    canRepublishArchived,
    canManageHmi,
    readOnlyInspect,
    banner,
    publishErrors,
    publishErrorElementIndex,
    loadScreens,
    pickScreen,
    pickVersion,
    setBanner,
    updateElements,
    patchCanvas,
    applyEditable,
    commitEditable,
    setLocalDoc,
    saveDraft,
    uploadBackground,
    removeBackground,
    publishDraft,
    republishArchivedVersion,
    reloadVersion,
    resolveConflictDiscard,
    resolveConflictOverwrite,
    createBlankDraft,
    cloneDraft,
    forkVersionIntoDraft,
    undo,
    redo,
    historyCanUndo: historyCanUndo,
    historyCanRedo: historyCanRedo,
    cutSelection,
    copySelection,
    pasteFromClipboard,
    duplicateSelection,
    createScreen: async (body: Parameters<typeof createHmiScreen>[0]): Promise<boolean> => {
      if (!canManageHmi) return false;
      const token = `screen-${Date.now()}`;
      if (!tryClaimMutation(token)) return false;
      const gen = scopeGenRef.current;
      try {
        const s = await createHmiScreen(body);
        if (gen !== scopeGenRef.current) return false;
        setBanner(null);
        setScreens((prev) => [...prev, s]);
        try {
          await createHmiDraft(s.id, {
            canvasWidth: HMI_DEFAULT_CANVAS.width,
            canvasHeight: HMI_DEFAULT_CANVAS.height,
            elements: [],
          });
        } catch (err) {
          if (gen === scopeGenRef.current) {
            setBanner(
              err instanceof HmiApiError
                ? err.body.message
                : "Screen created, but the draft failed",
            );
          }
        }
        if (gen !== scopeGenRef.current) return false;
        releaseMutation(token, gen, gen);
        await openScreen(s.id);
        return true;
      } catch (err) {
        if (isHmiWriteForbidden(err)) handleWriteError(err, "write");
        else setBanner(err instanceof HmiApiError ? err.body.message : "Create screen failed");
        return false;
      } finally {
        releaseMutation(token, gen, gen);
      }
    },
    deleteDraft: async () => {
      if (!selectedScreenId || !localDoc || !canEdit || hasConflict) return;
      if (
        !window.confirm(
          `Delete draft v${localDoc.versionNumber}? This cannot be undone.`,
        )
      ) {
        return;
      }
      const token = `del-${Date.now()}`;
      if (!tryClaimMutation(token)) return;
      const gen = versionGenRef.current;
      try {
        await deleteHmiVersion(selectedScreenId, localDoc.versionId);
        if (gen !== versionGenRef.current) return;
        await openScreen(selectedScreenId);
      } catch (err) {
        if (isHmiWriteForbidden(err)) handleWriteError(err, "write");
        else handleWriteError(err, "write");
      } finally {
        releaseMutation(token, gen, gen);
      }
    },
    deleteArchivedVersion: async () => {
      if (!selectedScreenId || !localDoc || localDoc.status !== "ARCHIVED" || !canManageHmi) return;
      if (hasConflict || isMutating) return;
      if (!window.confirm("Delete this archived version permanently?")) return;
      const token = `del-arch-${Date.now()}`;
      if (!tryClaimMutation(token)) return;
      const gen = versionGenRef.current;
      try {
        await deleteHmiVersion(selectedScreenId, localDoc.versionId);
        if (gen !== versionGenRef.current) return;
        await openScreen(selectedScreenId);
      } catch (err) {
        if (isHmiWriteForbidden(err)) handleWriteError(err, "write");
        else setBanner(err instanceof HmiApiError ? err.body.message : "Delete archived failed");
      } finally {
        releaseMutation(token, gen, gen);
      }
    },
    renameScreen: async (screenId: string, name: string) => {
      if (!canManageHmi) return false;
      const trimmed = name.trim();
      if (!trimmed || trimmed.length > 255) {
        setBanner("Screen name must be 1–255 characters");
        return false;
      }
      const token = `ren-${Date.now()}`;
      if (!tryClaimMutation(token)) return false;
      const gen = scopeGenRef.current;
      try {
        const updated = await patchHmiScreen(screenId, { name: trimmed });
        if (gen !== scopeGenRef.current) return false;
        setScreens((prev) => prev.map((s) => (s.id === updated.id ? updated : s)));
        setBanner(null);
        return true;
      } catch (err) {
        if (isHmiWriteForbidden(err)) handleWriteError(err, "write");
        else setBanner(err instanceof HmiApiError ? err.body.message : "Rename failed");
        return false;
      } finally {
        releaseMutation(token, gen, gen);
      }
    },
    deleteScreen: async (screenId: string) => {
      if (!canManageHmi) return;
      const screen = screens.find((s) => s.id === screenId);
      if (!screen) return;
      const published = screen.publishedVersionNumber != null;
      const message = published
        ? `Delete ${screen.name}? Its published version will leave the runtime.`
        : `Delete ${screen.name}?`;
      if (!window.confirm(message)) return;
      const token = `dels-${Date.now()}`;
      if (!tryClaimMutation(token)) return;
      const gen = scopeGenRef.current;
      const screenGen = ++screenGenRef.current;
      versionGenRef.current += 1;
      try {
        await deleteHmiScreen(screenId);
        if (gen !== scopeGenRef.current || screenGen !== screenGenRef.current) return;
        setScreens((prev) => prev.filter((s) => s.id !== screenId));
        if (selectedScreenId === screenId) {
          setSelectedScreenId(null);
          setVersions([]);
          setLocalDoc(null);
          setSavedSnapshot(null);
          resetHistory(null);
        }
        setBanner(null);
        try {
          await loadScreens();
        } catch {
          setBanner("Screen deleted; reload the page if the list looks stale.");
        }
      } catch (err) {
        if (isHmiWriteForbidden(err)) handleWriteError(err, "write");
        else setBanner(err instanceof HmiApiError ? err.body.message : "Delete screen failed");
      } finally {
        setIsLoadingVersions(false);
        releaseMutation(token, gen, gen);
      }
    },
    setDefault: async (screenId: string) => {
      if (!canManageHmi) return;
      const token = `def-${Date.now()}`;
      if (!tryClaimMutation(token)) return;
      const gen = scopeGenRef.current;
      try {
        await patchHmiScreen(screenId, { isDefault: true });
        if (gen !== scopeGenRef.current) return;
        setBanner(null);
        try {
          await refreshScreenList();
        } catch {
          if (gen === scopeGenRef.current) {
            setBanner("Default saved; reload the page if the screen list looks stale.");
          }
        }
      } catch (err) {
        if (gen !== scopeGenRef.current) return;
        if (isHmiWriteForbidden(err)) handleWriteError(err, "write");
        else setBanner(err instanceof HmiApiError ? err.body.message : "Set default failed");
      } finally {
        releaseMutation(token, gen, gen);
      }
    },
  };
}