"use client";

import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { InfoDisclosure } from "@/components/help/InfoDisclosure";
import { LifecycleBadge } from "@/components/onboarding/LifecycleBadge";
import { Button } from "@/components/ui/button";
import { activateParentsDescription, resolveEntityLabels, type ResolvedEntityLabels } from "@/lib/entityLabels";
import { useOnboardingSmokeStream } from "@/hooks/useOnboardingSmokeStream";
import { probeOpcUaTagRows, runActivation } from "@/lib/onboardingActivate";
import type { ProbeSubject } from "@/lib/onboardingProbe";
import { emptyWizard, type TestedEndpointContext } from "@/lib/onboardingWizardState";
import {
  commissionLifecycleCounts,
  commissionScopeFullyActive,
  commissionTargetTags,
} from "@/lib/registryCommission";
import type { RegistryLifecycle, TagDiagnostic, TagMapping } from "@/lib/types";

export function RegistryCommissionCard({
  siteId,
  lineId,
  siteLifecycle,
  lineLifecycle,
  entityLabels,
  testedEndpoint,
  tags,
  catalogSiteActive,
  catalogLineActive,
  catalogError,
  refreshCatalog,
  onActivated,
  onRowProbeHint,
}: {
  siteId: string;
  lineId: string;
  siteLifecycle: RegistryLifecycle | undefined;
  lineLifecycle: RegistryLifecycle | undefined;
  entityLabels: ResolvedEntityLabels;
  testedEndpoint: TestedEndpointContext | null;
  tags: TagMapping[];
  catalogSiteActive: boolean;
  catalogLineActive: boolean;
  catalogError: boolean;
  refreshCatalog: () => Promise<unknown>;
  onActivated: () => void;
  onRowProbeHint: (hints: Record<string, TagDiagnostic>) => void;
}) {
  const [busy, setBusy] = useState<"probe" | "activate" | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [probeSubjects, setProbeSubjects] = useState<Record<string, ProbeSubject>>({});
  const [smokeOn, setSmokeOn] = useState(false);
  const [smokeGeneration, setSmokeGeneration] = useState(1);
  const generationRef = useRef(1);
  const smoke = useOnboardingSmokeStream(smokeOn, siteId, lineId, smokeGeneration);

  const targets = testedEndpoint
    ? commissionTargetTags(tags, testedEndpoint.endpointUrl)
    : [];
  const otherProtocolCount = tags.filter((tag) => tag.protocol !== "OPC_UA").length;
  const counts = commissionLifecycleCounts(tags);
  const fullyActive = commissionScopeFullyActive(siteLifecycle, lineLifecycle, targets);

  useEffect(() => {
    setProbeSubjects({});
    onRowProbeHint({});
    generationRef.current += 1;
    setSmokeGeneration((value) => value + 1);
    setSmokeOn(false);
    setNotice(null);
  }, [siteId, lineId, testedEndpoint?.endpointUrl, onRowProbeHint]);

  useEffect(() => {
    if (fullyActive) setSmokeOn(true);
  }, [fullyActive]);

  const onboardingHref = `/onboarding?siteId=${encodeURIComponent(siteId)}&lineId=${encodeURIComponent(lineId)}`;
  const liveHref = `/?siteId=${encodeURIComponent(siteId)}&lineId=${encodeURIComponent(lineId)}`;
  const labels = resolveEntityLabels(entityLabels);

  if (fullyActive) {
    return (
      <section className="flex flex-wrap items-center justify-between gap-3 rounded-md border border-border bg-card/40 px-3 py-2">
        <div className="flex flex-wrap items-center gap-3 text-sm text-muted-foreground">
          <span className="inline-flex h-1.5 w-1.5 rounded-sm bg-[#22C55E]" aria-hidden />
          <span>Scope is ACTIVE.</span>
          <LabeledScopeLifecycle scopeLabel={labels.siteLabel} lifecycle={siteLifecycle} />
          <LabeledScopeLifecycle scopeLabel={labels.lineLabel} lifecycle={lineLifecycle} />
        </div>
        <p className="font-mono text-sm tabular-nums text-muted-foreground">
          Live samples: {Object.keys(smoke.tags).length}
        </p>
        <Link className="text-sm text-cyan-400" href={liveHref}>
          Open Live Console
        </Link>
      </section>
    );
  }

  const probeTags = async () => {
    if (!testedEndpoint || targets.length === 0 || busy) return;
    setBusy("probe");
    setNotice(null);
    const rows = targets.map((tag) => ({
      tagCode: tag.tagCode.trim(),
      protocol: tag.protocol,
      externalAddress: tag.externalAddress,
      endpointUrl: tag.endpointUrl,
    }));
    const result = await probeOpcUaTagRows(
      testedEndpoint.endpointUrl,
      testedEndpoint.securityMode,
      rows,
    );
    setBusy(null);
    if (!result.ok) {
      setNotice(result.message);
      onRowProbeHint({});
      setProbeSubjects({});
      return;
    }
    setProbeSubjects(result.subjects);
    onRowProbeHint(result.diagnostics);
    const bad = targets.find((tag) => result.subjects[tag.tagCode.trim()]?.quality !== "GOOD");
    if (bad) {
      setNotice(`Probe finished; ${bad.tagCode} is not GOOD. Fix the address or PLC before activate.`);
      return;
    }
    setNotice("All commission tags probed GOOD.");
  };

  const activate = async (allowBad: boolean) => {
    if (!testedEndpoint || busy || targets.length === 0) return;
    const runGeneration = generationRef.current;
    setBusy("activate");
    setNotice(null);
    const activationState = {
      ...emptyWizard(siteId, lineId),
      siteId,
      lineId,
      siteLabel: labels.siteLabel,
      lineLabel: labels.lineLabel,
      endpointUrl: testedEndpoint.endpointUrl,
      securityMode: testedEndpoint.securityMode,
      savedTagCodes: targets.map((tag) => tag.tagCode.trim()),
      probeSubject: probeSubjects,
    };
    const result = await runActivation({
      state: activationState,
      runGeneration,
      currentGeneration: () => generationRef.current,
      catalogSiteActive,
      catalogLineActive,
      catalogError,
      allowBad,
      refreshCatalog,
      registryCommission: true,
      onActivated: () => {},
    });
    setBusy(null);
    setNotice(result.message);
    if (result.ok) {
      setSmokeOn(true);
      onActivated();
    }
  };

  const allProbedGood =
    targets.length > 0
    && targets.every((tag) => probeSubjects[tag.tagCode.trim()]?.quality === "GOOD");
  const activateDisabled = busy != null || !testedEndpoint || targets.length === 0 || !allProbedGood;

  return (
    <section className="flex flex-col gap-3 rounded-md border border-border bg-card/40 p-3">
      <CommissionHeader entityLabels={entityLabels} />
      <CommissionBadges
        entityLabels={entityLabels}
        siteLifecycle={siteLifecycle}
        lineLifecycle={lineLifecycle}
        counts={counts}
      />
      {!testedEndpoint ? (
        <p className="text-sm text-secondary-foreground">
          Test the OPC UA endpoint before probing tags or activating.
          <Button type="button" variant="secondary" size="sm" className="ml-2" asChild>
            <Link href={onboardingHref}>Test endpoint in Onboarding</Link>
          </Button>
        </p>
      ) : (
        <p className="font-mono text-xs text-muted-foreground">
          Tested endpoint:{" "}
          <span className="text-secondary-foreground">{testedEndpoint.endpointUrl}</span>
          {" · "}
          {testedEndpoint.securityMode}
        </p>
      )}
      {otherProtocolCount > 0 ? (
        <p className="text-sm text-muted-foreground">
          {otherProtocolCount} tag{otherProtocolCount === 1 ? "" : "s"} use other protocols; commission applies to{" "}
          {targets.length} OPC UA tag{targets.length === 1 ? "" : "s"} on this endpoint.
        </p>
      ) : null}
      <p className="text-sm text-muted-foreground">{activateParentsDescription(entityLabels)}</p>
      {notice ? <p className="text-sm text-amber-300">{notice}</p> : null}
      {testedEndpoint ? (
        <div className="flex flex-wrap gap-2">
          <CommandButtonWithInfo
            termId="registry.commission-probe"
            suppressAdjacentIcon
            showDisclosure={false}
          >
            <Button
              type="button"
              variant="default"
              disabled={busy != null || targets.length === 0}
              onClick={() => void probeTags()}
            >
              {busy === "probe" ? "Probing…" : "Probe tags"}
            </Button>
          </CommandButtonWithInfo>
          <CommandButtonWithInfo
            termId="registry.commission-activate"
            suppressAdjacentIcon
            showDisclosure={false}
          >
            <Button
              type="button"
              variant="default"
              disabled={activateDisabled}
              onClick={() => void activate(false)}
            >
              {busy === "activate" ? "Activating…" : "Activate"}
            </Button>
          </CommandButtonWithInfo>
          <CommandButtonWithInfo
            termId="registry.commission-activate-anyway"
            suppressAdjacentIcon
            showDisclosure={false}
          >
            <Button
              type="button"
              variant="secondary"
              disabled={busy != null || targets.length === 0}
              onClick={() => void activate(true)}
            >
              Activate anyway
            </Button>
          </CommandButtonWithInfo>
          <InfoDisclosure
            termIds={[
              "registry.commission",
              "registry.commission-probe",
              "registry.commission-activate",
              "registry.commission-activate-anyway",
            ]}
            className="h-6 w-6 shrink-0"
          />
        </div>
      ) : null}
      {smokeOn ? (
        <p className="font-mono text-sm text-muted-foreground">
          Live samples: {Object.keys(smoke.tags).length}
          <Link className="ml-3 text-cyan-400" href={liveHref}>
            Open Live Console
          </Link>
        </p>
      ) : null}
    </section>
  );
}

function CommissionHeader({ entityLabels }: { entityLabels: ResolvedEntityLabels }) {
  return (
    <h2 className="text-sm font-medium text-foreground">
      Activate &amp; verify ({entityLabels.siteLabel} / {entityLabels.lineLabel})
    </h2>
  );
}

function LabeledScopeLifecycle({
  scopeLabel,
  lifecycle,
}: {
  scopeLabel: string;
  lifecycle: RegistryLifecycle | undefined;
}) {
  return (
    <span className="inline-flex items-center gap-1.5">
      <span className="text-xs font-medium text-muted-foreground">{scopeLabel}</span>
      <LifecycleBadge lifecycle={lifecycle ?? "DRAFT"} />
    </span>
  );
}

function CommissionBadges({
  entityLabels,
  siteLifecycle,
  lineLifecycle,
  counts,
}: {
  entityLabels: ResolvedEntityLabels;
  siteLifecycle: RegistryLifecycle | undefined;
  lineLifecycle: RegistryLifecycle | undefined;
  counts: ReturnType<typeof commissionLifecycleCounts>;
}) {
  return (
    <div className="flex flex-wrap items-center gap-3 text-sm">
      <LabeledScopeLifecycle scopeLabel={entityLabels.siteLabel} lifecycle={siteLifecycle} />
      <LabeledScopeLifecycle scopeLabel={entityLabels.lineLabel} lifecycle={lineLifecycle} />
      <span className="text-muted-foreground">
        Tags: {counts.draft} draft · {counts.verified} verified · {counts.active} active
      </span>
    </div>
  );
}