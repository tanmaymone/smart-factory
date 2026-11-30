"use client";

import { useState } from "react";
import { ConsoleHeader, ConsoleHeaderFallback } from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { OnboardingWizard } from "@/components/onboarding/OnboardingWizard";
import { PreCutoverChecklistCard } from "@/components/onboarding/PreCutoverChecklistCard";
import { useSiteLineSelection } from "@/hooks/useSiteLineSelection";

export function OnboardingConsole() {
  const catalog = useSiteLineSelection();
  const [wizardStep, setWizardStep] = useState<1 | 2 | 3 | 4>(1);
  return (
    <div className="flex flex-col gap-4">
      <ConsoleHeader
        catalog={catalog.catalog}
        siteId={catalog.selection.siteId}
        lineId={catalog.selection.lineId}
        onSiteChange={(siteId) => catalog.replaceSelection(siteId, catalog.selection.lineId)}
        onLineChange={(lineId) => catalog.replaceSelection(catalog.selection.siteId, lineId)}
        showStream={wizardStep === 4}
      />
      <ConsolePageTitle>Plant Onboarding</ConsolePageTitle>
      <OnboardingWizard
        siteId={catalog.selection.siteId}
        lineId={catalog.selection.lineId}
        sites={catalog.sites}
        refreshCatalog={catalog.refreshCatalog}
        catalogError={catalog.catalogError}
        replaceSelection={catalog.replaceSelection}
        onScopeDeleted={catalog.advanceAfterScopeDelete}
        onStepChange={setWizardStep}
      />
      <PreCutoverChecklistCard
        siteId={catalog.selection.siteId}
        lineId={catalog.selection.lineId}
        wizardStep={wizardStep}
      />
    </div>
  );
}

export function OnboardingConsoleFallback() {
  return (
    <div className="flex flex-col gap-4">
      <ConsoleHeaderFallback />
      <ConsolePageTitle>Plant Onboarding</ConsolePageTitle>
      <p className="text-sm text-muted-foreground">Loading onboarding…</p>
    </div>
  );
}
