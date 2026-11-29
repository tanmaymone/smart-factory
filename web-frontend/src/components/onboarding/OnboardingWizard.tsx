"use client";

import { useAuth } from "@/components/AuthProvider";
import { canManageRegistry, canRunOnboardingProbe } from "@/lib/authPolicy";
import { useEffect, useRef, useState } from "react";
import { OnboardingStepBody } from "@/components/onboarding/OnboardingStepBody";
import { OnboardingStepper } from "@/components/onboarding/OnboardingStepper";
import { ProbeErrorAlert } from "@/components/onboarding/ProbeErrorAlert";
import { ProbeOutcomeAlert } from "@/components/onboarding/ProbeOutcomeAlert";
import { Button } from "@/components/ui/button";
import { runActivation } from "@/lib/onboardingActivate";
import { buildBatchRows } from "@/lib/onboardingBatch";
import { isStep2Pass, postOnboardingProbe, type ParsedProbeError } from "@/lib/onboardingApi";
import {
  applyCreateSuccess,
  applyLabelSaveSuccess,
  applySaveSuccess,
  beginProbe,
  commitProbe,
  emptyWizard,
  invalidateFromStep1,
  invalidateFromStep2,
  restoreWizard,
  serializeWizard,
  storageKey,
  type WizardState,
} from "@/lib/onboardingWizardState";
import { entityLabelPatternOk, resolveEntityLabels } from "@/lib/entityLabels";
import { saveSiteEntityLabels } from "@/lib/siteEntityLabels";
import { createLine, createSite, getLine, getSite, importTagsBatch, listRegistryTags } from "@/lib/registryApi";
import { isValidRegistryNaturalKey } from "@/lib/registryNaturalKey";
import { parentsLookActive } from "@/lib/catalogSelection";
import type { OnboardingProbeResponse } from "@/lib/types";
import type { SiteInfo } from "@/lib/sites";
import { useOnboardingSmokeStream } from "@/hooks/useOnboardingSmokeStream";

export function OnboardingWizard({
  siteId,
  lineId,
  sites,
  refreshCatalog,
  catalogError,
  replaceSelection,
}: {
  siteId: string;
  lineId: string;
  sites: SiteInfo[];
  refreshCatalog: () => Promise<void>;
  catalogError: boolean;
  replaceSelection: (siteId: string, lineId: string) => void;
}) {
  const { state: authState } = useAuth();
  const canManage =
    authState.status === "authenticated" && canManageRegistry(authState.user.role);
  const canProbe =
    authState.status === "authenticated" && canRunOnboardingProbe(authState.user.role);

  const [state, setState] = useState<WizardState>(() => emptyWizard(siteId, lineId));
  const [busy, setBusy] = useState<"create" | "save" | "probe" | "activate" | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [probeError, setProbeError] = useState<ParsedProbeError | null>(null);
  const [probeOutcome, setProbeOutcome] = useState<OnboardingProbeResponse | null>(null);
  const [smokeOn, setSmokeOn] = useState(false);
  const stateRef = useRef(state);
  stateRef.current = state;

  useEffect(() => {
    const raw = sessionStorage.getItem(storageKey(siteId, lineId));
    const parsed = raw ? (JSON.parse(raw) as Partial<WizardState>) : null;
    setState(restoreWizard(parsed, emptyWizard(siteId, lineId)));
    return () => {
      setState((current) => ({
        ...current,
        wizardGeneration: current.wizardGeneration + 1,
        probeRunId: current.probeRunId + 1,
        step2Passed: false,
        probeDiagnostics: {},
        probeSubject: {},
        preActivationProbePassed: false,
      }));
    };
  }, [siteId, lineId]);

  useEffect(() => {
    sessionStorage.setItem(storageKey(state.siteId, state.lineId), JSON.stringify(serializeWizard(state)));
  }, [state]);

  useEffect(() => {
    const catalogSite = sites.find((entry) => entry.id === state.siteId);
    if (!catalogSite) return;
    setState((current) => {
      if (current.siteLabelDirty || current.lineLabelDirty) return current;
      const nextSiteLabel = catalogSite.siteLabel ?? current.siteLabel;
      const nextLineLabel = catalogSite.lineLabel ?? current.lineLabel;
      if (nextSiteLabel === current.siteLabel && nextLineLabel === current.lineLabel) return current;
      return { ...current, siteLabel: nextSiteLabel, lineLabel: nextLineLabel };
    });
  }, [sites, state.siteId]);

  const locked = busy != null || !canManage;
  const stepEntityLabels = resolveEntityLabels({
    siteLabel: state.siteLabel,
    lineLabel: state.lineLabel,
  });
  const smoke = useOnboardingSmokeStream(smokeOn, state.siteId, state.lineId, state.smokeGeneration);

  const createParent = async (which: "site" | "line") => {
    const captured = {
      generation: state.wizardGeneration,
      siteNameRevision: state.siteNameEditRevision,
      timezoneRevision: state.siteTimezoneEditRevision,
      siteLabelRevision: state.siteLabelEditRevision,
      lineLabelRevision: state.lineLabelEditRevision,
      lineRevision: state.lineNameEditRevision,
    };
    const code = which === "site" ? state.siteId : state.lineId;
    if (!isValidRegistryNaturalKey(code)) {
      setNotice("Use a site or line code that matches the edge site id pattern.");
      return;
    }
    if (which === "site") {
      if (!entityLabelPatternOk(state.siteLabel) || !entityLabelPatternOk(state.lineLabel)) {
        setNotice("Choose valid display words (2–24 letters; spaces or hyphens only).");
        return;
      }
    }
    setBusy("create");
    const existing = which === "site" ? await getSite(code) : await getLine(state.siteId, code);
    if (existing.status === 200) {
      setNotice(`${code} already exists. Select it instead of creating it.`);
      await refreshCatalog();
      setBusy(null);
      return;
    }
    if (existing.status !== 404) {
      setNotice("Could not confirm whether that code exists.");
      setBusy(null);
      return;
    }
    const created = which === "site"
      ? await createSite({
          siteCode: state.siteId.trim(),
          name: state.siteName,
          timezone: state.siteTimezone,
          lifecycle: "DRAFT",
          siteLabel: state.siteLabel.trim(),
          lineLabel: state.lineLabel.trim(),
        })
      : await createLine({ siteCode: state.siteId.trim(), lineCode: state.lineId.trim(), name: state.lineName, lifecycle: "DRAFT" });
    setBusy(null);
    if (!created.ok) {
      setNotice(created.error.message);
      return;
    }
    if (!created.created) {
      setNotice(`${code} already exists. Select it instead of creating it.`);
      await refreshCatalog();
      return;
    }
    setState((current) => applyCreateSuccess(current, which, captured));
    await refreshCatalog();
    replaceSelection(state.siteId, state.lineId);
  };

  const saveSiteLabels = async () => {
    const catalogSite = sites.find((entry) => entry.id === state.siteId);
    if (!catalogSite) {
      setNotice("Create or select a site before saving display names.");
      return;
    }
    if (!entityLabelPatternOk(state.siteLabel) || !entityLabelPatternOk(state.lineLabel)) {
      setNotice("Choose valid display words (2–24 letters; spaces or hyphens only).");
      return;
    }
    const captured = {
      generation: state.wizardGeneration,
      siteLabelRevision: state.siteLabelEditRevision,
      lineLabelRevision: state.lineLabelEditRevision,
    };
    setBusy("save");
    const saved = await saveSiteEntityLabels(state.siteId, state.siteLabel, state.lineLabel, {
      name: state.siteNameDirty ? state.siteName : undefined,
      timezone: state.siteTimezoneDirty ? state.siteTimezone : undefined,
    });
    setBusy(null);
    if (!saved.ok) {
      setNotice(saved.message);
      return;
    }
    setState((current) => applyLabelSaveSuccess(current, captured));
    await refreshCatalog();
    setNotice("Display names saved.");
  };

  const probeConnection = async () => {
    if (busy || !canProbe) return;
    const snapshot = beginProbe(stateRef.current);
    const captured = { probeRunId: snapshot.probeRunId, generation: snapshot.wizardGeneration, step3EditRevision: snapshot.step3EditRevision };
    setState(snapshot);
    setBusy("probe");
    setProbeOutcome(null);
    const result = await postOnboardingProbe({
      endpointUrl: snapshot.endpointUrl.trim(),
      securityMode: snapshot.securityMode,
      nodeIds: [],
    });
    setBusy(null);
    if (!result.ok) {
      setProbeError(result.error);
      setProbeOutcome(null);
      return;
    }
    setProbeError(null);
    setProbeOutcome(result.body);
    if (!isStep2Pass(result.body)) {
      setNotice(null);
      return;
    }
    setState((current) => commitProbe(current, captured, {}, {}, true));
    setProbeOutcome(null);
    setNotice(null);
  };

  const saveTags = async () => {
    if (busy === "probe" || busy === "save") return;
    const captured = { generation: state.wizardGeneration, step3EditRevision: state.step3EditRevision };
    setBusy("save");
    const existing = await listRegistryTags({ siteId: state.siteId, lineId: state.lineId });
    const byCode = Object.fromEntries(existing.map((tag) => [tag.tagCode.trim(), tag]));
    const built = buildBatchRows(state.drafts, {
      siteId: state.siteId,
      lineId: state.lineId,
      endpointUrl: state.endpointUrl,
      securityMode: state.securityMode,
    }, byCode, state.probeSubject);
    if (!built.rows) {
      setNotice(built.error);
      setBusy(null);
      return;
    }
    const saved = await importTagsBatch(built.rows);
    setBusy(null);
    if (!saved.ok) {
      setNotice(saved.error.message);
      return;
    }
    setState((current) => applySaveSuccess(current, built.rows!.map((row) => row.tagCode), captured));
  };

  const activate = async (allowBad: boolean) => {
    if (busy) return;
    const runGeneration = stateRef.current.wizardGeneration;
    setBusy("activate");
    const site = sites.find((entry) => entry.id === state.siteId);
    const line = site?.lines.find((entry) => entry.id === state.lineId);
    const result = await runActivation({
      state: stateRef.current,
      runGeneration,
      currentGeneration: () => stateRef.current.wizardGeneration,
      catalogSiteActive: site?.lifecycle === "ACTIVE",
      catalogLineActive: line?.lifecycle === "ACTIVE",
      catalogError,
      allowBad,
      refreshCatalog,
      onActivated: (codes) => setState((current) => ({ ...current, activatedTagCodes: codes })),
    });
    setBusy(null);
    setNotice(result.message);
    if (result.ok) setSmokeOn(true);
    if (result.step) setState((current) => ({ ...current, step: result.step! }));
  };

  return (
    <div className="flex flex-col gap-4 rounded-lg border border-slate-800 bg-slate-900 p-4">
      <OnboardingStepper step={state.step} disabled={locked} entityLabels={stepEntityLabels} />
      {notice ? <p className="text-sm text-amber-300">{notice}</p> : null}
      <ProbeErrorAlert error={probeError} />
      <ProbeOutcomeAlert body={probeOutcome} />
      <OnboardingStepBody
        state={state}
        locked={locked}
        sampleCount={Object.keys(smoke.tags).length}
        sites={sites}
        setState={setState}
        setNotice={setNotice}
        onCreate={(which) => void createParent(which)}
        onSaveSiteLabels={() => void saveSiteLabels()}
        onProbe={() => void probeConnection()}
        onSave={() => void saveTags()}
        onActivate={(allowBad) => void activate(allowBad)}
      />
      <div className="flex gap-2">
        <Button variant="secondary" disabled={locked || state.step === 1} onClick={() => setState((current) => ({ ...current, step: (current.step - 1) as 1 | 2 | 3 | 4 }))}>Back</Button>
        <Button disabled={locked || state.step === 4 || (state.step === 2 && !state.step2Passed) || (state.step === 3 && (state.step3Dirty || state.savedTagCodes.length === 0))} onClick={() => setState((current) => ({ ...current, step: (current.step + 1) as 1 | 2 | 3 | 4 }))}>Next</Button>
      </div>
      <p className="text-xs text-slate-500">{parentsLookActive(sites, state.siteId, state.lineId) ? "Catalog parents are ACTIVE." : "Catalog parents are not both ACTIVE yet."}</p>
    </div>
  );
}
