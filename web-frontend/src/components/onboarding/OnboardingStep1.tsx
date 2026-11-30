"use client";

import { useEffect, useState, type ReactNode } from "react";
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
import { EntityLabelPicker } from "@/components/onboarding/EntityLabelPicker";
import { LifecycleBadge } from "@/components/onboarding/LifecycleBadge";
import {
  LINE_LABEL_PRESETS,
  SITE_LABEL_PRESETS,
  type ResolvedEntityLabels,
} from "@/lib/entityLabels";
import {
  emptyRegisterLineDraft,
  emptyRegisterSiteDraft,
  lineCodeInCatalog,
  REGISTER_NEW_SITE,
  siteCodeInCatalog,
  type Step1CreatePayload,
  type Step1Mode,
} from "@/lib/onboardingStep1";
import { DemoSeedBanner } from "@/components/onboarding/DemoSeedBanner";
import {
  RegistryScopeDeleteDialog,
  type ScopeDeleteTarget,
} from "@/components/registry/RegistryScopeDeleteDialog";
import { RegistryScopeOverflowMenu } from "@/components/registry/RegistryScopeOverflowMenu";
import { cn } from "@/lib/utils";
import type { LineInfo, SiteInfo } from "@/lib/sites";

const CREATE_ACTION_CLASS =
  "w-full disabled:border disabled:border-border disabled:bg-accent/60 disabled:text-muted-foreground disabled:opacity-100";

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

function catalogParents(sites: SiteInfo[], siteId: string, lineId: string) {
  const site = sites.find((entry) => entry.id === siteId);
  const line = site?.lines.find((entry) => entry.id === lineId);
  return { site, line };
}

function ModeSwitch({
  mode,
  disabled,
  onChange,
}: {
  mode: Step1Mode;
  disabled: boolean;
  onChange: (mode: Step1Mode) => void;
}) {
  return (
    <div
      className="inline-flex rounded-md border border-border bg-background/60 p-0.5"
      role="group"
      aria-label="Step 1 mode"
    >
      {(
        [
          { id: "existing" as const, label: "Use existing target" },
          { id: "register" as const, label: "Register new site / line" },
        ] as const
      ).map((option) => (
        <button
          key={option.id}
          type="button"
          disabled={disabled}
          className={cn(
            "rounded px-3 py-1.5 text-sm font-medium transition-colors",
            mode === option.id
              ? "bg-muted text-foreground"
              : "text-muted-foreground hover:text-foreground",
            disabled && "opacity-60",
          )}
          onClick={() => onChange(option.id)}
        >
          {option.label}
        </button>
      ))}
    </div>
  );
}

function ExistingTargetSummary({
  site,
  line,
  siteId,
  lineId,
  adminMenu,
}: {
  site: SiteInfo;
  line: LineInfo;
  siteId: string;
  lineId: string;
  adminMenu?: ReactNode;
}) {
  return (
    <div className="rounded-md border border-border bg-background/60 p-4">
      <div className="flex flex-col gap-3 text-sm text-foreground sm:flex-row sm:items-center sm:gap-2">
        <div className="flex min-w-0 flex-wrap items-center gap-x-2 gap-y-1">
          <span className="font-mono tabular-nums text-foreground">{siteId}</span>
          <span className="text-muted-foreground">·</span>
          <span>{site.name}</span>
          <LifecycleBadge lifecycle={site.lifecycle} />
          <span className="font-mono text-sm text-muted-foreground">{site.timezone}</span>
        </div>
        <span className="hidden text-muted-foreground sm:inline" aria-hidden>
          →
        </span>
        <div className="flex min-w-0 flex-wrap items-center gap-x-2 gap-y-1">
          <span className="font-mono tabular-nums text-foreground">{lineId}</span>
          <span className="text-muted-foreground">·</span>
          <span>{line.name}</span>
          <LifecycleBadge lifecycle={line.lifecycle} />
        </div>
        {adminMenu ? <CardActions>{adminMenu}</CardActions> : null}
      </div>
    </div>
  );
}

function CardActions({ children }: { children: ReactNode }) {
  return <div className="sm:ml-auto">{children}</div>;
}

export function OnboardingStep1({
  headerSiteId,
  headerLineId,
  sites,
  locked,
  mode,
  registerAnchorSiteId,
  onModeChange,
  entityLabels,
  onContinue,
  onCreate,
  canManageRegistry,
  onScopeDeleted,
}: {
  headerSiteId: string;
  headerLineId: string;
  sites: SiteInfo[];
  locked: boolean;
  mode: Step1Mode;
  registerAnchorSiteId: string | null;
  onModeChange: (mode: Step1Mode) => void;
  entityLabels: ResolvedEntityLabels;
  onContinue: () => void;
  onCreate: (payload: Step1CreatePayload) => void;
  canManageRegistry: boolean;
  onScopeDeleted: () => void | Promise<void>;
}) {
  const [deleteOpen, setDeleteOpen] = useState(false);
  const [deleteTarget, setDeleteTarget] = useState<ScopeDeleteTarget | null>(null);
  const siteWord = entityLabels.siteLabel;
  const lineWord = entityLabels.lineLabel;
  const siteLower = siteWord.toLowerCase();
  const lineLower = lineWord.toLowerCase();

  const { site: catalogSite, line: catalogLine } = catalogParents(sites, headerSiteId, headerLineId);
  const hasExistingPair = Boolean(catalogSite && catalogLine);

  const [registerSiteKey, setRegisterSiteKey] = useState<string>(REGISTER_NEW_SITE);
  const [siteDraft, setSiteDraft] = useState(emptyRegisterSiteDraft);
  const [lineDraft, setLineDraft] = useState(emptyRegisterLineDraft);

  useEffect(() => {
    if (mode !== "register") return;
    setSiteDraft(emptyRegisterSiteDraft());
    setLineDraft(emptyRegisterLineDraft());
    setRegisterSiteKey(REGISTER_NEW_SITE);
  }, [mode]);

  useEffect(() => {
    if (!registerAnchorSiteId) return;
    setRegisterSiteKey(registerAnchorSiteId);
    setLineDraft(emptyRegisterLineDraft());
  }, [registerAnchorSiteId]);

  const registerParentSite =
    registerSiteKey === REGISTER_NEW_SITE
      ? null
      : sites.find((entry) => entry.id === registerSiteKey) ?? null;

  const siteCollision =
    registerSiteKey === REGISTER_NEW_SITE &&
    siteCodeInCatalog(sites, siteDraft.siteCode);

  const lineParentCode =
    registerSiteKey === REGISTER_NEW_SITE ? siteDraft.siteCode.trim() : registerSiteKey;

  const lineCollision = lineCodeInCatalog(sites, lineParentCode, lineDraft.lineCode);

  const lineCreateReady =
    registerSiteKey !== REGISTER_NEW_SITE || siteCodeInCatalog(sites, lineParentCode);

  const fireCreate = (which: "site" | "line") => {
    onCreate({
      which,
      siteCode: siteDraft.siteCode.trim(),
      siteName: siteDraft.siteName,
      siteTimezone: siteDraft.siteTimezone,
      siteLabel: siteDraft.siteLabel,
      lineLabel: siteDraft.lineLabel,
      lineCode: lineDraft.lineCode.trim(),
      lineName: lineDraft.lineName,
      parentSiteCode: lineParentCode,
    });
  };

  const openDelete = (target: ScopeDeleteTarget) => {
    setDeleteTarget(target);
    setDeleteOpen(true);
  };

  return (
    <div className="flex flex-col gap-4">
      {canManageRegistry ? (
        <DemoSeedBanner siteIds={sites.map((entry) => entry.id)} onCleared={onScopeDeleted} />
      ) : null}
      <p className="text-sm text-muted-foreground">
        Confirm or register the {siteLower} and {lineLower} in the central catalog before connecting OPC UA.
      </p>
      {sites.length > 0 ? (
        <ModeSwitch mode={mode} disabled={locked} onChange={onModeChange} />
      ) : null}

      {sites.length === 0 ? (
        <p className="text-sm text-muted-foreground">No sites in the catalog yet — register your first site and line below.</p>
      ) : null}

      {mode === "existing" && sites.length > 0 ? (
        hasExistingPair && catalogSite && catalogLine ? (
          <>
            <ExistingTargetSummary
              site={catalogSite}
              line={catalogLine}
              siteId={headerSiteId}
              lineId={headerLineId}
              adminMenu={
                canManageRegistry ? (
                  <RegistryScopeOverflowMenu
                    items={[
                      {
                        id: "delete-line",
                        label: "Delete line",
                        destructive: true,
                        onSelect: () =>
                          openDelete({
                            kind: "line",
                            siteCode: headerSiteId,
                            lineCode: headerLineId,
                          }),
                      },
                      {
                        id: "delete-site",
                        label: "Delete site",
                        destructive: true,
                        onSelect: () => openDelete({ kind: "site", siteCode: headerSiteId }),
                      },
                    ]}
                  />
                ) : undefined
              }
            />
            <Button className="self-start" disabled={locked} onClick={onContinue}>
              Continue to Endpoint →
            </Button>
          </>
        ) : (
          <p className="text-sm text-amber-300">
            Pick a valid site and line in the header, or switch to Register new.
          </p>
        )
      ) : sites.length === 0 || mode === "register" ? (
        <>
          <OnboardingField
            id="onb-reg-site-pick"
            label={`${siteWord} for new line`}
            hint="Create a new site or add a line under an existing one."
          >
            <Select
              value={registerSiteKey}
              disabled={locked}
              onValueChange={(value) => {
                setRegisterSiteKey(value);
                setLineDraft(emptyRegisterLineDraft());
              }}
            >
              <SelectTrigger id="onb-reg-site-pick" className="w-full sm:max-w-md">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value={REGISTER_NEW_SITE}>New site</SelectItem>
                {sites.map((site) => (
                  <SelectItem key={site.id} value={site.id}>
                    <span className="font-mono">{site.id}</span>
                    <span className="text-muted-foreground"> · {site.name}</span>
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </OnboardingField>

          {registerParentSite ? (
            <p className="rounded-md border border-border bg-background/60 px-3 py-2 text-sm text-muted-foreground">
              <span className="font-mono text-foreground">{registerParentSite.id}</span>
              {" · "}
              {registerParentSite.name}
              {registerParentSite.lifecycle ? (
                <>
                  {" "}
                  <LifecycleBadge lifecycle={registerParentSite.lifecycle} />
                </>
              ) : null}
              {" · "}
              <span className="font-mono">{registerParentSite.timezone}</span>
            </p>
          ) : null}

          <details className="rounded-md border border-border bg-background/40 px-3 py-2">
            <summary className="cursor-pointer text-sm font-medium text-muted-foreground">
              Customize display labels (Site / Line)
            </summary>
            <div className="mt-3 grid gap-3 md:grid-cols-2">
              <EntityLabelPicker
                id="onb-reg-site-label"
                title={`${siteWord} word`}
                presets={SITE_LABEL_PRESETS}
                value={siteDraft.siteLabel}
                disabled={locked || registerSiteKey !== REGISTER_NEW_SITE}
                onChange={(next) => setSiteDraft((current) => ({ ...current, siteLabel: next }))}
              />
              <EntityLabelPicker
                id="onb-reg-line-label"
                title={`${lineWord} word`}
                presets={LINE_LABEL_PRESETS}
                value={siteDraft.lineLabel}
                disabled={locked || registerSiteKey !== REGISTER_NEW_SITE}
                onChange={(next) => setSiteDraft((current) => ({ ...current, lineLabel: next }))}
              />
            </div>
          </details>

          <div className="grid gap-4 md:grid-cols-2 md:items-stretch">
            {registerSiteKey === REGISTER_NEW_SITE ? (
              <section className="flex h-full flex-col justify-between gap-3 rounded-md border border-border p-3">
                <div className="flex flex-col gap-3">
                  <h3 className="text-sm font-semibold uppercase tracking-wide text-secondary-foreground">New {siteLower}</h3>
                  <OnboardingField
                    id="onb-reg-site-code"
                    label={`${siteWord} code`}
                    hint="Case-sensitive; must match plant edge EDGE_SITE_ID."
                  >
                    <Input
                      id="onb-reg-site-code"
                      className="font-mono"
                      value={siteDraft.siteCode}
                      disabled={locked}
                      placeholder="INDORE"
                      onChange={(event) =>
                        setSiteDraft((current) => ({ ...current, siteCode: event.target.value.trim() }))
                      }
                    />
                  </OnboardingField>
                  <OnboardingField id="onb-reg-site-name" label={`${siteWord} name`}>
                    <Input
                      id="onb-reg-site-name"
                      value={siteDraft.siteName}
                      disabled={locked}
                      placeholder="Indore Plant"
                      onChange={(event) => setSiteDraft((current) => ({ ...current, siteName: event.target.value }))}
                    />
                  </OnboardingField>
                  <OnboardingField id="onb-reg-site-tz" label="Timezone">
                    <Input
                      id="onb-reg-site-tz"
                      value={siteDraft.siteTimezone}
                      disabled={locked}
                      onChange={(event) =>
                        setSiteDraft((current) => ({ ...current, siteTimezone: event.target.value }))
                      }
                    />
                  </OnboardingField>
                </div>
                <div className="flex flex-col gap-2">
                  <Button
                    className={CREATE_ACTION_CLASS}
                    disabled={locked || siteCollision || !siteDraft.siteCode.trim()}
                    onClick={() => fireCreate("site")}
                  >
                    {`Create ${siteLower}`}
                  </Button>
                  {siteCollision ? (
                    <p className="text-sm text-muted-foreground">{`This ${siteLower} code is already in the catalog.`}</p>
                  ) : null}
                </div>
              </section>
            ) : (
              <section className="flex h-full flex-col justify-between gap-3 rounded-md border border-dashed border-border p-3 text-sm text-muted-foreground">
                <p>
                  Using catalog {siteLower}{" "}
                  <span className="font-mono text-secondary-foreground">{registerParentSite?.id}</span>. Add a new {lineLower} on
                  the right.
                </p>
                <div className="min-h-9 shrink-0" aria-hidden />
              </section>
            )}

            <section className="flex h-full flex-col justify-between gap-3 rounded-md border border-border p-3">
              <div className="flex flex-col gap-3">
                <h3 className="text-sm font-semibold uppercase tracking-wide text-secondary-foreground">New {lineLower}</h3>
                <OnboardingField id="onb-reg-line-code" label={`${lineWord} code`}>
                  <Input
                    id="onb-reg-line-code"
                    className="font-mono"
                    value={lineDraft.lineCode}
                    disabled={locked}
                    placeholder="LINE-01"
                    onChange={(event) =>
                      setLineDraft((current) => ({ ...current, lineCode: event.target.value.trim() }))
                    }
                  />
                </OnboardingField>
                <OnboardingField id="onb-reg-line-name" label={`${lineWord} name`}>
                  <Input
                    id="onb-reg-line-name"
                    value={lineDraft.lineName}
                    disabled={locked}
                    placeholder="Line display name"
                    onChange={(event) => setLineDraft((current) => ({ ...current, lineName: event.target.value }))}
                  />
                </OnboardingField>
              </div>
              <div className="flex flex-col gap-2">
                <Button
                  variant="secondary"
                  className={CREATE_ACTION_CLASS}
                  disabled={locked || lineCollision || !lineDraft.lineCode.trim() || !lineCreateReady}
                  onClick={() => fireCreate("line")}
                >
                  {`Create ${lineLower}`}
                </Button>
                {lineCollision ? (
                  <p className="text-sm text-muted-foreground">{`This ${lineLower} code already exists under the ${siteLower}.`}</p>
                ) : !lineCreateReady ? (
                  <p className="text-sm text-muted-foreground">{`Create the ${siteLower} first, or pick an existing ${siteLower}.`}</p>
                ) : null}
              </div>
            </section>
          </div>
        </>
      ) : null}
      <RegistryScopeDeleteDialog
        open={deleteOpen}
        target={deleteTarget}
        onOpenChange={setDeleteOpen}
        onDeleted={onScopeDeleted}
      />
    </div>
  );
}