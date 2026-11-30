"use client";

import { useState, type ReactNode } from "react";
import Link from "next/link";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";
import { OnboardingStep1 } from "@/components/onboarding/OnboardingStep1";
import { resolveEntityLabels } from "@/lib/entityLabels";
import type { Step1CreatePayload, Step1Mode } from "@/lib/onboardingStep1";
import { OnboardingStep3Templates } from "@/components/onboarding/OnboardingStep3Templates";
import { parseTagImport } from "@/lib/onboardingTagImport";
import type { SiteInfo } from "@/lib/sites";
import type { SecurityMode } from "@/lib/types";
import {
  bumpStep3Edit,
  invalidateFromStep1,
  invalidateFromStep2,
  type WizardState,
} from "@/lib/onboardingWizardState";

const STEP_INTRO: Record<Exclude<WizardState["step"], 1>, string> = {
  2: "Prove the plant OPC UA endpoint is reachable from the edge probe path.",
  3: "Import tag mappings, then save them to the registry as DRAFT.",
  4: "Activate parents and tags, then confirm live telemetry before opening the Live console.",
};

function OnboardingField({
  id,
  label,
  hint,
  children,
}: {
  id: string;
  label: string;
  hint?: string;
  children: ReactNode;
}) {
  return (
    <div className="flex flex-col gap-1.5">
      <Label htmlFor={id}>{label}</Label>
      {hint ? <p className="text-sm text-muted-foreground">{hint}</p> : null}
      {children}
    </div>
  );
}

export function OnboardingStepBody({
  state,
  locked,
  sampleCount,
  sites,
  headerSiteId,
  headerLineId,
  step1Mode,
  registerAnchorSiteId,
  setState,
  setNotice,
  onStep1ModeChange,
  onCreateFromStep1,
  canManageRegistry,
  onScopeDeleted,
  onProbe,
  onSave,
  onActivate,
}: {
  state: WizardState;
  locked: boolean;
  sampleCount: number;
  sites: SiteInfo[];
  headerSiteId: string;
  headerLineId: string;
  step1Mode: Step1Mode;
  registerAnchorSiteId: string | null;
  setState: (update: (current: WizardState) => WizardState) => void;
  setNotice: (message: string | null) => void;
  onStep1ModeChange: (mode: Step1Mode) => void;
  onCreateFromStep1: (payload: Step1CreatePayload) => void;
  canManageRegistry: boolean;
  onScopeDeleted: () => void | Promise<void>;
  onProbe: () => void;
  onSave: () => void;
  onActivate: (allowBad: boolean) => void;
}) {
  const entityLabels = resolveEntityLabels({
    siteLabel: state.siteLabel,
    lineLabel: state.lineLabel,
  });
  const [importText, setImportText] = useState("");

  if (state.step === 1) {
    return (
      <OnboardingStep1
        headerSiteId={headerSiteId}
        headerLineId={headerLineId}
        sites={sites}
        locked={locked}
        mode={step1Mode}
        registerAnchorSiteId={registerAnchorSiteId}
        onModeChange={onStep1ModeChange}
        entityLabels={entityLabels}
        onContinue={() =>
          setState((current) => {
            if (current.siteId === headerSiteId && current.lineId === headerLineId) {
              return { ...current, step: 2 };
            }
            return { ...invalidateFromStep1(current, headerSiteId, headerLineId), step: 2 };
          })
        }
        onCreate={onCreateFromStep1}
        canManageRegistry={canManageRegistry}
        onScopeDeleted={onScopeDeleted}
      />
    );
  }
  if (state.step === 2) {
    return (
      <div className="flex flex-col gap-3">
        <p className="text-sm text-muted-foreground">{STEP_INTRO[2]}</p>
        <OnboardingField
          id="onb-endpoint"
          label="Endpoint URL"
          hint="OPC UA discovery URL as seen from the plant edge (not the cloud UI)."
        >
          <Input
            id="onb-endpoint"
            className="mono font-mono text-xs"
            value={state.endpointUrl}
            disabled={locked}
            placeholder="opc.tcp://localhost:53530/OPCUA/SimulationServer"
            onChange={(event) => setState((current) => invalidateFromStep2(current, { endpointUrl: event.target.value }))}
          />
        </OnboardingField>
        <div className="flex flex-col gap-1.5">
          <Label>Security mode</Label>
          <p className="text-sm text-muted-foreground">
            Must match what the OPC UA server advertises (None for Prosys demo; Sign or SignAndEncrypt need PKI on the edge).
          </p>
          <Select
            value={state.securityMode}
            disabled={locked}
            onValueChange={(value) =>
              setState((current) => invalidateFromStep2(current, { securityMode: value as SecurityMode }))
            }
          >
            <SelectTrigger className="w-full sm:w-56">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="None">None</SelectItem>
              <SelectItem value="Sign">Sign</SelectItem>
              <SelectItem value="SignAndEncrypt">SignAndEncrypt</SelectItem>
            </SelectContent>
          </Select>
        </div>
        <Button disabled={locked} onClick={onProbe}>
          Test connection
        </Button>
      </div>
    );
  }
  if (state.step === 3) {
    const applyImportText = (text: string) => {
      setImportText(text);
      const parsed = parseTagImport(text, {
        siteId: state.siteId,
        lineId: state.lineId,
        endpointUrl: state.endpointUrl,
      });
      if (parsed.error) setNotice(parsed.error);
      else {
        setNotice(null);
        setState((current) => ({ ...bumpStep3Edit(current), drafts: parsed.drafts }));
      }
    };
    const writableCount = state.drafts.filter((row) => row.writable).length;
    const types = [...new Set(state.drafts.map((row) => row.dataType))].join(", ") || "—";
    return (
      <div className="flex flex-col gap-3">
        <p className="text-sm text-muted-foreground">{STEP_INTRO[3]}</p>
        <OnboardingStep3Templates
          siteId={state.siteId}
          lineId={state.lineId}
          endpointUrl={state.endpointUrl}
          disabled={locked}
          draftCount={state.drafts.length}
          onLoadDrafts={(drafts) =>
            setState((current) => ({ ...bumpStep3Edit(current), drafts }))
          }
          onImportText={applyImportText}
        />
        <OnboardingField
          id="onb-tag-import"
          label="Tag import"
          hint="Paste JSON or CSV (19 batch columns). Templates round-trip losslessly into Save tags."
        >
          <Textarea
            id="onb-tag-import"
            className="mono min-h-40 font-mono text-xs"
            disabled={locked}
            value={importText}
            placeholder='[{"tagCode":"TEMP_101", ...}]'
            onChange={(event) => applyImportText(event.target.value)}
          />
        </OnboardingField>
        <p className="font-mono text-sm text-muted-foreground">
          Summary: {state.drafts.length} rows · types {types} · writable {writableCount}
        </p>
        <div className="flex gap-2">
          <Button disabled={locked} onClick={onSave}>
            Save tags
          </Button>
        </div>
      </div>
    );
  }
  return (
    <div className="flex flex-col gap-3">
      <p className="text-sm text-muted-foreground">{STEP_INTRO[4]}</p>
      <p className="text-sm text-muted-foreground">
        Promotes site, line, and saved tags to ACTIVE when probes pass. Use Activate anyway only for deliberate cutover.
      </p>
      <Button disabled={locked} onClick={() => onActivate(false)}>
        Activate
      </Button>
      <Button disabled={locked} variant="secondary" onClick={() => onActivate(true)}>
        Activate anyway
      </Button>
      <p className="font-mono text-sm text-muted-foreground">Live samples: {sampleCount}</p>
      <Link className="text-sm text-cyan-400" href={`/?siteId=${encodeURIComponent(state.siteId)}&lineId=${encodeURIComponent(state.lineId)}`}>
        Open Live Console
      </Link>
    </div>
  );
}