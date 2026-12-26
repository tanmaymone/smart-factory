"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useAuth } from "@/components/AuthProvider";
import { useRegistryCatalogSelection } from "@/hooks/useRegistryCatalogSelection";
import { canAdminShiftReports, canReadShiftReports } from "@/lib/authPolicy";
import {
  ShiftReportApiError,
  listShiftRecipients,
  listShiftRuns,
  listShiftSchedules,
} from "@/lib/shiftReportApi";
import type {
  ManualRunDialogSnapshot,
  RecipientDraft,
  RecipientsLiftedState,
  ShiftRecipientResponse,
  ShiftReportRunListItem,
  ShiftReportRunPageResponse,
  ShiftScheduleResponse,
} from "@/lib/shiftReportTypes";
import { resolveEntityLabels } from "@/lib/entityLabels";

function emptyRecipients(): RecipientsLiftedState {
  return { scheduleId: null, loading: false, enabledCount: 0 };
}

export function useShiftReportConsoleState() {
  const {
    selection,
    catalog,
    catalogLoading,
    catalogError,
    hasValidLineSelection,
    refreshCatalog,
    replaceSelection,
  } = useRegistryCatalogSelection();
  const { state: authState, refresh } = useAuth();
  const role = authState.status === "authenticated" ? authState.user.role : null;
  const canRead = canReadShiftReports(role);
  const canAdmin = canAdminShiftReports(role);

  const site = catalog.find((entry) => entry.id === selection.siteId) ?? null;
  const siteTimezone = site?.timezone?.trim() ?? "";
  const scopeKey = `${selection.siteId.trim()}:${selection.lineId.trim()}`;
  const entityLabels = resolveEntityLabels(site);

  const scopeGenRef = useRef(0);
  const submitTokenRef = useRef(0);
  const recipientGenRef = useRef(0);
  const selectedScheduleIdRef = useRef<string | null>(null);
  const prevScopeKeyRef = useRef(scopeKey);

  const [submitting, setSubmitting] = useState(false);
  const [suspendRecipientFetch, setSuspendRecipientFetch] = useState(false);
  const [recipientRefreshToken, setRecipientRefreshToken] = useState(0);
  const [recipientsState, setRecipientsState] = useState<RecipientsLiftedState>(emptyRecipients);
  const [pendingBySchedule, setPendingBySchedule] = useState<Record<string, RecipientDraft[]>>({});

  const [mutationsDisabled, setMutationsDisabled] = useState(false);
  const [banner, setBanner] = useState<string | null>(null);

  const [schedules, setSchedules] = useState<ShiftScheduleResponse[]>([]);
  const [schedulesLoading, setSchedulesLoading] = useState(false);
  const [selectedScheduleId, setSelectedScheduleIdState] = useState<string | null>(null);

  const [localRecipients, setLocalRecipients] = useState<ShiftRecipientResponse[]>([]);

  const [runsPage, setRunsPage] = useState(0);
  const [runsData, setRunsData] = useState<ShiftReportRunPageResponse | null>(null);
  const [runsLoading, setRunsLoading] = useState(false);

  const [manualRunSnapshot, setManualRunSnapshot] = useState<ManualRunDialogSnapshot | null>(
    null,
  );
  const [manualRunOpen, setManualRunOpen] = useState(false);
  const [runDetailId, setRunDetailId] = useState<string | null>(null);

  const schedulesAbortRef = useRef<AbortController | null>(null);
  const recipientsAbortRef = useRef<AbortController | null>(null);
  const runsAbortRef = useRef<AbortController | null>(null);

  const setSelectedScheduleId = useCallback((id: string | null, opts?: { fromCreate?: boolean }) => {
    if (id !== selectedScheduleIdRef.current && !opts?.fromCreate) {
      recipientGenRef.current += 1;
      setPendingBySchedule((prev) => {
        const next = { ...prev };
        if (selectedScheduleIdRef.current) delete next[selectedScheduleIdRef.current];
        return next;
      });
    }
    selectedScheduleIdRef.current = id;
    setSelectedScheduleIdState(id);
  }, []);

  const bumpRecipientRefresh = useCallback(() => {
    setRecipientRefreshToken((v) => v + 1);
  }, []);

  const handleApiError = useCallback(
    (err: unknown) => {
      if (err instanceof ShiftReportApiError) {
        if (err.status === 503 && err.body.code === "SHIFT_REPORTS_DISABLED") {
          setMutationsDisabled(true);
          setBanner(err.body.message);
          return;
        }
        if (err.status === 401) {
          setBanner("Session expired. Redirecting to sign in…");
          void refresh();
          return;
        }
        setBanner(`${err.body.code}: ${err.body.message}`);
        return;
      }
      setBanner(err instanceof Error ? err.message : "Shift report request failed");
    },
    [refresh],
  );

  const beginSubmit = useCallback(() => {
    const myToken = ++submitTokenRef.current;
    setSubmitting(true);
    return {
      myToken,
      end: () => {
        if (submitTokenRef.current === myToken) setSubmitting(false);
      },
    };
  }, []);

  useEffect(() => {
    if (prevScopeKeyRef.current === scopeKey) return;
    prevScopeKeyRef.current = scopeKey;
    scopeGenRef.current += 1;
    submitTokenRef.current += 1;
    setSubmitting(false);
    schedulesAbortRef.current?.abort();
    recipientsAbortRef.current?.abort();
    runsAbortRef.current?.abort();
    setSelectedScheduleIdState(null);
    selectedScheduleIdRef.current = null;
    recipientGenRef.current += 1;
    setSuspendRecipientFetch(false);
    setPendingBySchedule({});
    setRecipientsState(emptyRecipients());
    setLocalRecipients([]);
    setRunsPage(0);
    setBanner(null);
    setRunDetailId(null);
    if (!manualRunOpen) setManualRunSnapshot(null);
  }, [scopeKey, manualRunOpen]);

  const scopeReady =
    hasValidLineSelection &&
    selection.siteId.trim() !== "" &&
    selection.lineId.trim() !== "";

  const loadSchedules = useCallback(async () => {
    if (!scopeReady || !canRead) return;
    schedulesAbortRef.current?.abort();
    const ac = new AbortController();
    schedulesAbortRef.current = ac;
    const gen = scopeGenRef.current;
    setSchedulesLoading(true);
    try {
      const rows = await listShiftSchedules(selection.siteId, selection.lineId, ac.signal);
      if (gen !== scopeGenRef.current) return;
      setSchedules(rows);
    } catch (err) {
      if (ac.signal.aborted) return;
      if (gen === scopeGenRef.current) handleApiError(err);
    } finally {
      if (gen === scopeGenRef.current) setSchedulesLoading(false);
    }
  }, [canRead, handleApiError, scopeReady, selection.lineId, selection.siteId]);

  useEffect(() => {
    void loadSchedules();
  }, [loadSchedules, scopeKey]);

  const loadRuns = useCallback(async () => {
    if (!scopeReady || !canRead) return;
    runsAbortRef.current?.abort();
    const ac = new AbortController();
    runsAbortRef.current = ac;
    const gen = scopeGenRef.current;
    setRunsLoading(true);
    try {
      const page = await listShiftRuns(
        selection.siteId,
        selection.lineId,
        runsPage,
        20,
        ac.signal,
      );
      if (gen !== scopeGenRef.current) return;
      setRunsData(page);
    } catch (err) {
      if (ac.signal.aborted) return;
      if (gen === scopeGenRef.current) handleApiError(err);
    } finally {
      if (gen === scopeGenRef.current) setRunsLoading(false);
    }
  }, [canRead, handleApiError, runsPage, scopeReady, selection.lineId, selection.siteId]);

  useEffect(() => {
    void loadRuns();
  }, [loadRuns, scopeKey]);

  const loadRecipients = useCallback(async () => {
    if (!selectedScheduleId || suspendRecipientFetch) return;
    recipientsAbortRef.current?.abort();
    const ac = new AbortController();
    recipientsAbortRef.current = ac;
    const startScope = scopeGenRef.current;
    const startRecipient = recipientGenRef.current;
    const target = selectedScheduleId;
    setRecipientsState({ scheduleId: target, loading: true, enabledCount: 0 });
    try {
      const rows = await listShiftRecipients(target, ac.signal);
      if (
        startScope !== scopeGenRef.current ||
        startRecipient !== recipientGenRef.current ||
        selectedScheduleIdRef.current !== target
      ) {
        return;
      }
      const enabledCount = rows.filter((r) => r.enabled).length;
      setLocalRecipients(rows);
      setRecipientsState({ scheduleId: target, loading: false, enabledCount });
    } catch (err) {
      if (ac.signal.aborted) return;
      if (
        startScope === scopeGenRef.current &&
        startRecipient === recipientGenRef.current &&
        selectedScheduleIdRef.current === target
      ) {
        handleApiError(err);
        setRecipientsState({ scheduleId: target, loading: false, enabledCount: 0 });
      }
    }
  }, [handleApiError, selectedScheduleId, suspendRecipientFetch]);

  useEffect(() => {
    void loadRecipients();
  }, [loadRecipients, recipientRefreshToken, selectedScheduleId, suspendRecipientFetch]);

  const prevSuspendRef = useRef(suspendRecipientFetch);
  useEffect(() => {
    if (prevSuspendRef.current && !suspendRecipientFetch) {
      bumpRecipientRefresh();
    }
    prevSuspendRef.current = suspendRecipientFetch;
  }, [bumpRecipientRefresh, suspendRecipientFetch]);

  const selectedSchedule = useMemo(
    () => schedules.find((s) => s.id === selectedScheduleId) ?? null,
    [schedules, selectedScheduleId],
  );

  const pendingScheduleKey = selectedScheduleId ?? "__new__";

  const pendingRecipientDrafts = pendingBySchedule[pendingScheduleKey] ?? [];

  const setPendingRecipientDrafts = useCallback(
    (drafts: RecipientDraft[]) => {
      setPendingBySchedule((prev) => ({ ...prev, [pendingScheduleKey]: drafts }));
    },
    [pendingScheduleKey],
  );

  const runDisabled =
    submitting ||
    mutationsDisabled ||
    !canAdmin ||
    recipientsState.scheduleId !== selectedScheduleId ||
    recipientsState.loading ||
    recipientsState.enabledCount === 0;

  return {
    selection,
    catalogLoading,
    catalogError,
    hasValidLineSelection,
    catalog,
    refreshCatalog,
    replaceSelection,
    siteTimezone,
    scopeKey,
    entityLabels,
    canRead,
    canAdmin,
    scopeGenRef,
    submitTokenRef,
    recipientGenRef,
    selectedScheduleIdRef,
    submitting,
    setSubmitting,
    suspendRecipientFetch,
    setSuspendRecipientFetch,
    recipientRefreshToken,
    bumpRecipientRefresh,
    recipientsState,
    setRecipientsState,
    pendingRecipientDrafts,
    setPendingRecipientDrafts,
    mutationsDisabled,
    setMutationsDisabled,
    banner,
    setBanner,
    schedules,
    setSchedules,
    schedulesLoading,
    selectedScheduleId,
    setSelectedScheduleId,
    selectedSchedule,
    localRecipients,
    setLocalRecipients,
    runsPage,
    setRunsPage,
    runsData,
    runsLoading,
    manualRunSnapshot,
    setManualRunSnapshot,
    manualRunOpen,
    setManualRunOpen,
    runDetailId,
    setRunDetailId,
    scopeReady,
    beginSubmit,
    handleApiError,
    loadSchedules,
    loadRuns,
    runDisabled,
  };
}

export type ShiftReportConsoleState = ReturnType<typeof useShiftReportConsoleState>;