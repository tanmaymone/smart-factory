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
  applySaveSuccess,
  beginProbe,
  commitProbe,
  emptyWizard,
  invalidateFromStep1,
  restoreWizard,
  serializeWizard,
  storageKey,
  type WizardState,
} from "@/lib/onboardingWizardState";
import { catalogPairExists, defaultStep1Mode, type Step1CreatePayload, type Step1Mode } from "@/lib/onboardingStep1";
import { entityLabelPatternOk, resolveEntityLabels } from "@/lib/entityLabels";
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
  onScopeDeleted,
  onStepChange,
}: {
  siteId: string;
  lineId: string;
  sites: SiteInfo[];
  refreshCatalog: () => Promise<unknown>;
  catalogError: boolean;
  replaceSelection: (siteId: string, lineId: string) => void;
  onScopeDeleted: () => void | Promise<void>;
  onStepChange?: (step: 1 | 2 | 3 | 4) => void;
}) {
  const { state: authState } = useAuth();
  const canManage =
    authState.status === "authenticated" && canManageRegistry(authState.user.role);
  const canProbe =
    authState.status === "authenticated" && canRunOnboardingProbe(authState.user.role);

  const [state, setState] = useState<WizardState>(() => emptyWizard(siteId, lineId));
  const [step1Mode, setStep1Mode] = useState<Step1Mode>(() => defaultStep1Mode(sites, siteId, lineId));
  const [registerAnchorSiteId, setRegisterAnchorSiteId] = useState<string | null>(null);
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
    if (sites.length === 0) {
      setStep1Mode("register");
      return;
    }
    if (registerAnchorSiteId) return;
    if (catalogPairExists(sites, siteId, lineId)) {
      setStep1Mode("existing");
    }
  }, [siteId, lineId, sites, registerAnchorSiteId]);

  useEffect(() => {
    sessionStorage.setItem(storageKey(state.siteId, state.lineId), JSON.stringify(serializeWizard(state)));
  }, [state]);

  useEffect(() => {
    onStepChange?.(state.step);
  }, [state.step, onStepChange]);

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

  const headerPairReady = catalogPairExists(sites, siteId, lineId);
  const step1NextBlocked =
    state.step === 1 && (step1Mode === "register" || !headerPairReady);

  const createFromStep1 = async (payload: Step1CreatePayload) => {
    const which = payload.which;
    const captured = {
      generation: state.wizardGeneration,
      siteNameRevision: state.siteNameEditRevision,
      timezoneRevision: state.siteTimezoneEditRevision,
      siteLabelRevision: state.siteLabelEditRevision,
      lineLabelRevision: state.lineLabelEditRevision,
      lineRevision: state.lineNameEditRevision,
    };
    const code = which === "site" ? payload.siteCode : payload.lineCode;
    const parentSite = payload.parentSiteCode.trim();
    if (!isValidRegistryNaturalKey(code)) {
      setNotice("Use a site or line code that matches the edge site id pattern.");
      return;
    }
    if (which === "site") {
      if (!entityLabelPatternOk(payload.siteLabel) || !entityLabelPatternOk(payload.lineLabel)) {
        setNotice("Choose valid display words (2–24 letters; spaces or hyphens only).");
        return;
      }
    }
    if (which === "line" && !parentSite) {
      setNotice("Pick or create a site before creating a line.");
      return;
    }
    setBusy("create");
    const existing = which === "site" ? await getSite(code) : await getLine(parentSite, code);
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
          siteCode: payload.siteCode,
          name: payload.siteName,
          timezone: payload.siteTimezone,
          lifecycle: "DRAFT",
          siteLabel: payload.siteLabel.trim(),
          lineLabel: payload.lineLabel.trim(),
        })
      : await createLine({
          siteCode: parentSite,
          lineCode: payload.lineCode,
          name: payload.lineName,
          lifecycle: "DRAFT",
        });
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
    if (which === "site") {
      setRegisterAnchorSiteId(payload.siteCode);
      setStep1Mode("register");
      setNotice(null);
      await refreshCatalog();
      return;
    }
    setRegisterAnchorSiteId(null);
    setStep1Mode("existing");
    setState((current) =>
      applyCreateSuccess(invalidateFromStep1(current, parentSite, payload.lineCode), which, captured),
    );
    await refreshCatalog();
    replaceSelection(parentSite, payload.lineCode);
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

  const parentStatus = parentsLookActive(sites, siteId, lineId)
    ? "Catalog parents are ACTIVE."
    : "Catalog parents are not both ACTIVE yet.";

  const targetSite = state.siteId.trim() || "—";
  const targetLine = state.lineId.trim() || "—";

  return (
    <div className="flex flex-col gap-4 rounded-lg border border-border bg-card p-4">
      <p className="text-sm text-muted-foreground">
        Onboarding target:{" "}
        <span className="font-mono tabular-nums text-secondary-foreground">
          {targetSite} / {targetLine}
        </span>
      </p>
      <OnboardingStepper step={state.step} disabled={locked} entityLabels={stepEntityLabels} />
      {notice ? <p className="text-sm text-amber-300">{notice}</p> : null}
      <ProbeErrorAlert error={probeError} />
      <ProbeOutcomeAlert body={probeOutcome} />
      <OnboardingStepBody
        state={state}
        locked={locked}
        sampleCount={Object.keys(smoke.tags).length}
        sites={sites}
        headerSiteId={siteId}
        headerLineId={lineId}
        step1Mode={step1Mode}
        registerAnchorSiteId={registerAnchorSiteId}
        setState={setState}
        setNotice={setNotice}
        onStep1ModeChange={setStep1Mode}
        onCreateFromStep1={(payload) => void createFromStep1(payload)}
        canManageRegistry={canManage}
        onScopeDeleted={onScopeDeleted}
        onProbe={() => void probeConnection()}
        onSave={() => void saveTags()}
        onActivate={(allowBad) => void activate(allowBad)}
      />
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex gap-2">
          {state.step > 1 ? (
            <Button
              variant="secondary"
              disabled={locked}
              onClick={() => setState((current) => ({ ...current, step: (current.step - 1) as 1 | 2 | 3 | 4 }))}
            >
              Back
            </Button>
          ) : null}
          <Button
            variant={state.step === 1 ? "secondary" : "default"}
            disabled={
              locked
              || state.step === 4
              || step1NextBlocked
              || (state.step === 2 && !state.step2Passed)
              || (state.step === 3 && (state.step3Dirty || state.savedTagCodes.length === 0))
            }
            onClick={() => setState((current) => ({ ...current, step: (current.step + 1) as 1 | 2 | 3 | 4 }))}
          >
            Next
          </Button>
        </div>
        <p className="text-xs text-muted-foreground">{parentStatus}</p>
      </div>
    </div>
  );
}