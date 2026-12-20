"use client";

import { useMemo, useState } from "react";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { LabelWithInfo } from "@/components/help/LabelWithInfo";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { upsertActor, type AccessErrorResponse } from "@/lib/accessApi";
import type { AccessActorResponse } from "@/lib/logbookTypes";
import type { ActorRole } from "@/lib/types";

const ROLES: ActorRole[] = ["VIEWER", "OPERATOR", "SUPERVISOR", "ONBOARDING_ADMIN"];

export type AccessActorFormMode = "create" | "edit";

type Props = {
  mode: AccessActorFormMode;
  initial?: AccessActorResponse | null;
  currentActorId: string | null;
  enabledOnboardingAdminCount: number;
  onSaved: (actor: AccessActorResponse) => void;
  onCancel: () => void;
};

function validatePassword(value: string, required: boolean): string | null {
  if (!required && value.trim() === "") return null;
  if (required && value.trim() === "") return "Password is required for new actors";
  if (value.length < 8 || value.length > 255) return "Password must be 8–255 characters";
  return null;
}

export function AccessActorForm({
  mode,
  initial,
  currentActorId,
  enabledOnboardingAdminCount,
  onSaved,
  onCancel,
}: Props) {
  const [actorId, setActorId] = useState(initial?.actorId ?? "");
  const [displayName, setDisplayName] = useState(initial?.displayName ?? "");
  const [role, setRole] = useState<ActorRole>(initial?.role ?? "OPERATOR");
  const [enabled, setEnabled] = useState(initial?.enabled ?? true);
  const [password, setPassword] = useState("");
  const [clientErrors, setClientErrors] = useState<Record<string, string>>({});
  const [banner, setBanner] = useState<AccessErrorResponse | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [confirmDisable, setConfirmDisable] = useState(false);

  const isSelf = mode === "edit" && currentActorId != null && currentActorId === initial?.actorId;
  const isSoleEnabledAdmin =
    mode === "edit" &&
    initial?.role === "ONBOARDING_ADMIN" &&
    initial.enabled &&
    enabledOnboardingAdminCount <= 1;

  const roleLocked = isSelf && enabledOnboardingAdminCount >= 2;
  const disableLocked = isSelf && enabledOnboardingAdminCount >= 2;

  const fieldErrors = useMemo(() => {
    const map = { ...clientErrors };
    banner?.fieldErrors.forEach((e) => {
      map[e.field] = e.message;
    });
    return map;
  }, [clientErrors, banner]);

  const submit = async (nextEnabled: boolean) => {
    const trimmedId = actorId.trim();
    const trimmedName = displayName.trim();
    const errors: Record<string, string> = {};
    if (!trimmedId) errors.actorId = "Actor id is required";
    if (!trimmedName) errors.displayName = "Display name is required";
    const passwordError = validatePassword(password, mode === "create");
    if (passwordError) errors.password = passwordError;
    setClientErrors(errors);
    setBanner(null);
    if (Object.keys(errors).length > 0) return;

    const payload = {
      actorId: trimmedId,
      displayName: trimmedName,
      role,
      enabled: nextEnabled,
      ...(password.trim() !== "" ? { password: password } : {}),
    };

    setSubmitting(true);
    try {
      const { actor } = await upsertActor(payload);
      onSaved(actor);
    } catch (err: unknown) {
      const accessErr = err as AccessErrorResponse & { status?: number };
      setBanner({
        code: accessErr.code ?? "UNKNOWN",
        message: accessErr.message ?? "Save failed",
        fieldErrors: accessErr.fieldErrors ?? [],
      });
    } finally {
      setSubmitting(false);
      setConfirmDisable(false);
    }
  };

  return (
    <div className="rounded-md border border-border bg-card p-4">
      <p className="font-display text-sm font-semibold uppercase tracking-wide text-foreground">
        {mode === "create" ? "Create actor" : "Edit actor"}
      </p>
      {banner ? (
        <p className="mt-2 text-sm text-rose-400" role="alert">
          {banner.message}
        </p>
      ) : null}
      {isSoleEnabledAdmin ? (
        <p className="mt-2 text-sm text-muted-foreground">
          This is the only enabled ONBOARDING_ADMIN. Create a second admin (e.g. checker) before
          disabling or changing this role.
        </p>
      ) : null}
      {roleLocked || disableLocked ? (
        <p className="mt-2 text-sm text-muted-foreground">
          Another admin must disable or change the role of your own account.
        </p>
      ) : null}
      <div className="mt-4 grid gap-3 sm:grid-cols-2">
        <div className="flex flex-col gap-1 text-sm sm:col-span-2">
          <LabelWithInfo termId="access.actor-id" htmlFor="access-form-actor-id">
            Actor id
          </LabelWithInfo>
          <Input
            id="access-form-actor-id"
            className="font-mono"
            value={actorId}
            disabled={mode === "edit"}
            onChange={(e) => setActorId(e.target.value)}
            autoComplete="off"
          />
          {fieldErrors.actorId ? (
            <span className="text-compact text-rose-400">{fieldErrors.actorId}</span>
          ) : null}
        </div>
        <div className="flex flex-col gap-1 text-sm sm:col-span-2">
          <LabelWithInfo termId="access.display-name" htmlFor="access-form-display-name">
            Display name
          </LabelWithInfo>
          <Input
            id="access-form-display-name"
            value={displayName}
            onChange={(e) => setDisplayName(e.target.value)}
          />
          {fieldErrors.displayName ? (
            <span className="text-compact text-rose-400">{fieldErrors.displayName}</span>
          ) : null}
        </div>
        <div className="flex flex-col gap-1 text-sm">
          <LabelWithInfo termId="access.role">Role</LabelWithInfo>
          <select
            className="rounded-md border border-border bg-card px-2 py-2 text-sm text-foreground"
            value={role}
            disabled={roleLocked || isSoleEnabledAdmin}
            onChange={(e) => setRole(e.target.value as ActorRole)}
          >
            {ROLES.map((r) => (
              <option key={r} value={r}>
                {r}
              </option>
            ))}
          </select>
          {fieldErrors.role ? (
            <span className="text-compact text-rose-400">{fieldErrors.role}</span>
          ) : null}
        </div>
        <div className="flex flex-col gap-1 text-sm">
          <LabelWithInfo termId="access.enabled">Status</LabelWithInfo>
          <select
            className="rounded-md border border-border bg-card px-2 py-2 text-sm text-foreground"
            value={enabled ? "enabled" : "disabled"}
            disabled={mode === "create" || disableLocked || isSoleEnabledAdmin}
            onChange={(e) => setEnabled(e.target.value === "enabled")}
          >
            <option value="enabled">Enabled</option>
            <option value="disabled">Disabled</option>
          </select>
          {fieldErrors.enabled ? (
            <span className="text-compact text-rose-400">{fieldErrors.enabled}</span>
          ) : null}
        </div>
        <div className="flex flex-col gap-1 text-sm sm:col-span-2">
          <LabelWithInfo termId="auth.password" htmlFor="access-form-password">
            {mode === "create" ? "Password" : "New password (leave blank to keep)"}
          </LabelWithInfo>
          <Input
            id="access-form-password"
            type="password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            autoComplete={mode === "create" ? "new-password" : "off"}
          />
          {fieldErrors.password ? (
            <span className="text-compact text-rose-400">{fieldErrors.password}</span>
          ) : null}
        </div>
      </div>
      <div className="mt-4 flex flex-wrap gap-2">
        <CommandButtonWithInfo termId="access.save-actor">
          <Button type="button" size="sm" disabled={submitting} onClick={() => void submit(enabled)}>
            {mode === "create" ? "Create actor" : "Save changes"}
          </Button>
        </CommandButtonWithInfo>
        <Button type="button" size="sm" variant="ghost" disabled={submitting} onClick={onCancel}>
          Cancel
        </Button>
        {mode === "edit" && initial?.enabled && !disableLocked && !isSoleEnabledAdmin ? (
          confirmDisable ? (
            <>
              <p className="w-full text-sm text-muted-foreground">
                Disabling revokes all active console sessions immediately. Login stays blocked until
                re-enabled.
              </p>
              <CommandButtonWithInfo termId="access.disable-actor">
                <Button
                  type="button"
                  size="sm"
                  variant="danger"
                  disabled={submitting}
                  onClick={() => void submit(false)}
                >
                  Confirm disable
                </Button>
              </CommandButtonWithInfo>
              <Button
                type="button"
                size="sm"
                variant="ghost"
                disabled={submitting}
                onClick={() => setConfirmDisable(false)}
              >
                Cancel disable
              </Button>
            </>
          ) : (
            <Button
              type="button"
              size="sm"
              variant="ghost"
              disabled={submitting}
              onClick={() => setConfirmDisable(true)}
            >
              Disable account
            </Button>
          )
        ) : null}
      </div>
    </div>
  );
}