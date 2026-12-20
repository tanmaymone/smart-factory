"use client";

import { useState } from "react";
import { ConsoleHeader, ConsoleHeaderFallback } from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { PageTitleWithInfo } from "@/components/help/PageTitleWithInfo";
import { OnboardingWizard } from "@/components/onboarding/OnboardingWizard";
import type { WizardStep } from "@/lib/onboardingWizardState";
import { useSiteLineSelection } from "@/hooks/useSiteLineSelection";

export function OnboardingConsole() {
  const catalog = useSiteLineSelection();
  const [, setWizardStep] = useState<WizardStep>(1);
  return (
    <div className="flex flex-col gap-4">
      <ConsoleHeader
        catalog={catalog.catalog}
        siteId={catalog.selection.siteId}
        lineId={catalog.selection.lineId}
        onSiteChange={(siteId) => catalog.replaceSelection(siteId, catalog.selection.lineId)}
        onLineChange={(lineId) => catalog.replaceSelection(catalog.selection.siteId, lineId)}
      />
      <PageTitleWithInfo termId="onboarding.page.title">
        <ConsolePageTitle>Plant Onboarding</ConsolePageTitle>
      </PageTitleWithInfo>
      <OnboardingWizard
        siteId={catalog.selection.siteId}
        lineId={catalog.selection.lineId}
        sites={catalog.sites}
        refreshCatalog={catalog.refreshCatalog}
        replaceSelection={catalog.replaceSelection}
        onScopeDeleted={catalog.advanceAfterScopeDelete}
        patchSiteEntityLabels={catalog.patchSiteEntityLabels}
        onStepChange={setWizardStep}
      />
    </div>
  );
}

export function OnboardingConsoleFallback() {
  return (
    <div className="flex flex-col gap-4">
      <ConsoleHeaderFallback />
      <PageTitleWithInfo termId="onboarding.page.title">
        <ConsolePageTitle>Plant Onboarding</ConsolePageTitle>
      </PageTitleWithInfo>
      <p className="text-sm text-muted-foreground">Loading onboarding…</p>
    </div>
  );
}
