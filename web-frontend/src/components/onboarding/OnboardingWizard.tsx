"use client";

import Link from "next/link";
import { useAuth } from "@/components/AuthProvider";
import { canManageRegistry, canRunOnboardingProbe } from "@/lib/authPolicy";
import { useEffect, useRef, useState } from "react";
import { OnboardingStepBody } from "@/components/onboarding/OnboardingStepBody";
import { OnboardingStepper } from "@/components/onboarding/OnboardingStepper";
import { ProbeErrorAlert } from "@/components/onboarding/ProbeErrorAlert";
import { ProbeOutcomeAlert } from "@/components/onboarding/ProbeOutcomeAlert";
import { Button } from "@/components/ui/button";
import { isStep2Pass, postOnboardingProbe, type ParsedProbeError } from "@/lib/onboardingApi";
import {
  advanceAfterStep2,
  applyCreateSuccess,
  beginProbe,
  bumpFieldEdit,
  commitProbe,
  emptyWizard,
  invalidateFromStep1,
  restoreWizard,
  serializeWizard,
  storageKey,
  type WizardState,
  type WizardStep,
} from "@/lib/onboardingWizardState";
import type { SavedEntityLabels } from "@/components/registry/RegistryScopeLabelsForm";
import { catalogPairExists, defaultStep1Mode, type Step1CreatePayload, type Step1Mode } from "@/lib/onboardingStep1";
import {
  createSiteBeforeLineNotice,
  entityLabelPatternOk,
  invalidScopeCodeNotice,
  resolveEntityLabels,
} from "@/lib/entityLabels";
import { createLine, createSite, getLine, getSite } from "@/lib/registryApi";
import { isValidRegistryNaturalKey } from "@/lib/registryNaturalKey";
import { parentsLookActive } from "@/lib/catalogSelection";
import type { OnboardingProbeResponse } from "@/lib/types";
import type { SiteInfo } from "@/lib/sites";

export function OnboardingWizard({
  siteId,
  lineId,
  sites,
  refreshCatalog,
  replaceSelection,
  onScopeDeleted,
  patchSiteEntityLabels,
  onStepChange,
}: {
  siteId: string;
  lineId: string;
  sites: SiteInfo[];
  refreshCatalog: () => Promise<SiteInfo[]>;
  replaceSelection: (siteId: string, lineId: string, catalogOverride?: SiteInfo[]) => void;
  onScopeDeleted: () => void | Promise<void>;
  patchSiteEntityLabels: (siteId: string, siteLabel: string, lineLabel: string) => void;
  onStepChange?: (step: WizardStep) => void;
}) {
  const { state: authState } = useAuth();
  const canManage =
    authState.status === "authenticated" && canManageRegistry(authState.user.role);
  const canProbe =
    authState.status === "authenticated" && canRunOnboardingProbe(authState.user.role);

  const [state, setState] = useState<WizardState>(() => emptyWizard(siteId, lineId));
  const [step1Mode, setStep1Mode] = useState<Step1Mode>(() => defaultStep1Mode(sites, siteId, lineId));
  const [registerAnchorSiteId, setRegisterAnchorSiteId] = useState<string | null>(null);
  const [busy, setBusy] = useState<"create" | "probe" | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [probeError, setProbeError] = useState<ParsedProbeError | null>(null);
  const [probeOutcome, setProbeOutcome] = useState<OnboardingProbeResponse | null>(null);
  const stateRef = useRef(state);
  stateRef.current = state;

  useEffect(() => {
    setStep1Mode(defaultStep1Mode(sites, siteId, lineId));
    setRegisterAnchorSiteId(null);
    const fallback = emptyWizard(siteId, lineId);
    if (!siteId.trim() || !lineId.trim()) {
      setState(fallback);
      return;
    }
    const raw = sessionStorage.getItem(storageKey(siteId, lineId));
    const parsed = raw ? (JSON.parse(raw) as Partial<WizardState>) : null;
    setState(restoreWizard(parsed, fallback));
  }, [siteId, lineId, sites]);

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

  const headerPairReady = catalogPairExists(sites, siteId, lineId);
  const wizardPairReady = catalogPairExists(sites, state.siteId, state.lineId);
  const step1NextBlocked =
    state.step === 1 && (step1Mode === "register" || (!headerPairReady && !wizardPairReady));

  const registryHref = `/registry?siteId=${encodeURIComponent(state.siteId)}&lineId=${encodeURIComponent(state.lineId)}`;

  const advanceToEndpointStep = (current: WizardState, catalog: SiteInfo[] = sites): WizardState => {
    const wizardPairValid = catalogPairExists(catalog, current.siteId, current.lineId);
    const targetSiteId = wizardPairValid ? current.siteId : siteId;
    const targetLineId = wizardPairValid ? current.lineId : lineId;
    if (wizardPairValid && (targetSiteId !== siteId || targetLineId !== lineId)) {
      replaceSelection(targetSiteId, targetLineId, catalog);
    }
    if (current.siteId === targetSiteId && current.lineId === targetLineId) {
      return { ...current, step: 2 };
    }
    return { ...invalidateFromStep1(current, targetSiteId, targetLineId), step: 2 };
  };

  const applyDisplayLabelsSaved = async (scopeSiteId: string, labels: SavedEntityLabels) => {
    patchSiteEntityLabels(scopeSiteId, labels.siteLabel, labels.lineLabel);
    setState((current) => ({
      ...current,
      siteLabel: labels.siteLabel,
      lineLabel: labels.lineLabel,
      siteLabelDirty: false,
      lineLabelDirty: false,
    }));
    await refreshCatalog();
  };

  const onDisplayLabelsDraftChange = (nextSiteLabel: string, nextLineLabel: string) => {
    setState((current) =>
      bumpFieldEdit(bumpFieldEdit(current, "siteLabel", nextSiteLabel), "lineLabel", nextLineLabel),
    );
  };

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
      setNotice(invalidScopeCodeNotice(stepEntityLabels));
      return;
    }
    if (which === "site") {
      if (!entityLabelPatternOk(payload.siteLabel) || !entityLabelPatternOk(payload.lineLabel)) {
        setNotice("Choose valid display words (2–24 letters; spaces or hyphens only).");
        return;
      }
    }
    if (which === "line" && !parentSite) {
      setNotice(createSiteBeforeLineNotice(stepEntityLabels));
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
    setNotice(null);
    const fresh = await refreshCatalog();
    const nextLineId = payload.lineCode.trim();
    setState((current) => {
      const afterCreate = applyCreateSuccess(
        invalidateFromStep1(current, parentSite, nextLineId),
        which,
        captured,
      );
      return advanceToEndpointStep(afterCreate, fresh);
    });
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
    setState((current) => advanceAfterStep2(commitProbe(current, captured, {}, {}, true)));
    setProbeOutcome(null);
    setNotice(null);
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
        sites={sites}
        headerSiteId={siteId}
        headerLineId={lineId}
        step1Mode={step1Mode}
        registerAnchorSiteId={registerAnchorSiteId}
        setState={setState}
        onStep1ModeChange={setStep1Mode}
        onCreateFromStep1={(payload) => void createFromStep1(payload)}
        canManageRegistry={canManage}
        onScopeDeleted={onScopeDeleted}
        onDisplayLabelsSaved={applyDisplayLabelsSaved}
        onDisplayLabelsDraftChange={onDisplayLabelsDraftChange}
        onProbe={() => void probeConnection()}
        onAdvanceToEndpoint={() => setState((current) => advanceToEndpointStep(current))}
      />
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex gap-2">
          {state.step > 1 ? (
            <Button
              variant="secondary"
              disabled={locked}
              onClick={() => setState((current) => ({ ...current, step: 1 }))}
            >
              Back
            </Button>
          ) : null}
          {state.step === 1 ? (
            <Button
              variant="secondary"
              disabled={locked || step1NextBlocked}
              onClick={() => setState((current) => advanceToEndpointStep(current))}
            >
              Next
            </Button>
          ) : state.step2Passed ? (
            <Button variant="default" disabled={locked} asChild>
              <Link href={registryHref}>Open Tag Registry</Link>
            </Button>
          ) : (
            <Button variant="default" disabled>
              Open Tag Registry
            </Button>
          )}
        </div>
        <p className="text-xs text-muted-foreground">{parentStatus}</p>
      </div>
    </div>
  );
}