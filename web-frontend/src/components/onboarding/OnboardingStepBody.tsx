"use client";

import { type ReactNode } from "react";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { LabelWithInfo } from "@/components/help/LabelWithInfo";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { OnboardingStep1 } from "@/components/onboarding/OnboardingStep1";
import { resolveEntityLabels } from "@/lib/entityLabels";
import type { SavedEntityLabels } from "@/components/registry/RegistryScopeLabelsForm";
import type { Step1CreatePayload, Step1Mode } from "@/lib/onboardingStep1";
import type { SiteInfo } from "@/lib/sites";
import type { HelpTermId } from "@/lib/help/glossary";
import type { SecurityMode } from "@/lib/types";
import { invalidateFromStep2, type WizardState } from "@/lib/onboardingWizardState";

const STEP_INTRO: Record<2, string> = {
  2: "Prove the plant OPC UA endpoint is reachable from the edge probe path.",
};

function OnboardingField({
  id,
  label,
  hint,
  helpTermId,
  children,
}: {
  id: string;
  label: string;
  hint?: string;
  helpTermId?: HelpTermId;
  children: ReactNode;
}) {
  return (
    <div className="flex flex-col gap-1.5">
      {helpTermId ? (
        <LabelWithInfo termId={helpTermId} htmlFor={id}>
          {label}
        </LabelWithInfo>
      ) : (
        <Label htmlFor={id}>{label}</Label>
      )}
      {hint ? <p className="text-sm text-muted-foreground">{hint}</p> : null}
      {children}
    </div>
  );
}

export function OnboardingStepBody({
  state,
  locked,
  sites,
  headerSiteId,
  headerLineId,
  step1Mode,
  registerAnchorSiteId,
  setState,
  onStep1ModeChange,
  onCreateFromStep1,
  canManageRegistry,
  onScopeDeleted,
  onDisplayLabelsSaved,
  onDisplayLabelsDraftChange,
  onProbe,
  onAdvanceToEndpoint,
}: {
  state: WizardState;
  locked: boolean;
  sites: SiteInfo[];
  headerSiteId: string;
  headerLineId: string;
  step1Mode: Step1Mode;
  registerAnchorSiteId: string | null;
  setState: (update: (current: WizardState) => WizardState) => void;
  onStep1ModeChange: (mode: Step1Mode) => void;
  onCreateFromStep1: (payload: Step1CreatePayload) => void;
  canManageRegistry: boolean;
  onScopeDeleted: () => void | Promise<void>;
  onDisplayLabelsSaved: (siteId: string, labels: SavedEntityLabels) => void | Promise<void>;
  onDisplayLabelsDraftChange: (siteLabel: string, lineLabel: string) => void;
  onProbe: () => void;
  onAdvanceToEndpoint: () => void;
}) {
  const entityLabels = resolveEntityLabels({
    siteLabel: state.siteLabel,
    lineLabel: state.lineLabel,
  });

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
        onContinue={onAdvanceToEndpoint}
        onCreate={onCreateFromStep1}
        canManageRegistry={canManageRegistry}
        onScopeDeleted={onScopeDeleted}
        onDisplayLabelsSaved={onDisplayLabelsSaved}
        onDisplayLabelsDraftChange={onDisplayLabelsDraftChange}
      />
    );
  }
  return (
    <div className="flex flex-col gap-3">
      <p className="text-sm text-muted-foreground">{STEP_INTRO[2]}</p>
      <OnboardingField
        id="onb-endpoint"
        label="Endpoint URL"
        helpTermId="onboarding.endpoint"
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
        <LabelWithInfo termId="onboarding.security-mode">Security mode</LabelWithInfo>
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
      <CommandButtonWithInfo termId="onboarding.probe">
        <Button disabled={locked} onClick={onProbe}>
          Test connection
        </Button>
      </CommandButtonWithInfo>
      {state.step2Passed ? (
        <p className="text-sm text-muted-foreground">
          Endpoint reachable. Open Tag Registry to import tags, probe them, and activate.
        </p>
      ) : null}
    </div>
  );
}