"use client";

import { useEffect, useState } from "react";
import { EntityLabelPicker } from "@/components/onboarding/EntityLabelPicker";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { Button } from "@/components/ui/button";
import {
  entityLabelPatternOk,
  entityWordLower,
  LINE_LABEL_PRESETS,
  resolveEntityLabels,
  saveDisplayWordsNotice,
  SITE_LABEL_PRESETS,
} from "@/lib/entityLabels";
import { saveSiteEntityLabels } from "@/lib/siteEntityLabels";

export type SavedEntityLabels = { siteLabel: string; lineLabel: string };

type Props = {
  siteId: string;
  siteLabel: string;
  lineLabel: string;
  disabled?: boolean;
  onSaved: (labels: SavedEntityLabels) => void | Promise<void>;
};

export function RegistryScopeLabelsForm({
  siteId,
  siteLabel,
  lineLabel,
  disabled,
  onSaved,
}: Props) {
  const [draftSite, setDraftSite] = useState(siteLabel);
  const [draftLine, setDraftLine] = useState(lineLabel);
  const [busy, setBusy] = useState(false);
  const [notice, setNotice] = useState<{ tone: "ok" | "err"; text: string } | null>(null);

  useEffect(() => {
    setDraftSite(siteLabel);
    setDraftLine(lineLabel);
    setNotice(null);
  }, [siteId, siteLabel, lineLabel]);

  const draftLabels = resolveEntityLabels({ siteLabel: draftSite, lineLabel: draftLine });
  const savedLabels = resolveEntityLabels({ siteLabel, lineLabel });
  const unchanged =
    draftLabels.siteLabel === savedLabels.siteLabel && draftLabels.lineLabel === savedLabels.lineLabel;
  const patternsOk = entityLabelPatternOk(draftSite) && entityLabelPatternOk(draftLine);

  const onSave = async () => {
    if (busy || disabled || unchanged || !patternsOk) return;
    setBusy(true);
    setNotice(null);
    const result = await saveSiteEntityLabels(siteId, draftSite, draftLine);
    setBusy(false);
    if (!result.ok) {
      setNotice({ tone: "err", text: result.message });
      return;
    }
    setNotice({ tone: "ok", text: saveDisplayWordsNotice(draftLabels) });
    await onSaved({
      siteLabel: draftLabels.siteLabel,
      lineLabel: draftLabels.lineLabel,
    });
  };

  return (
    <div className="flex flex-col gap-4">
      <p className="text-sm text-muted-foreground">
        Vocabulary for {entityWordLower(draftLabels.siteLabel)}{" "}
        <span className="font-mono text-secondary-foreground">{siteId}</span> in the header and tables. Codes and MQTT paths
        stay <span className="font-mono">siteId</span> / <span className="font-mono">lineId</span>.
      </p>
      <div className="grid gap-3 md:grid-cols-2">
        <EntityLabelPicker
          id="reg-site-label"
          title={`${draftLabels.siteLabel} word`}
          presets={SITE_LABEL_PRESETS}
          value={draftSite}
          disabled={disabled || busy}
          onChange={setDraftSite}
        />
        <EntityLabelPicker
          id="reg-line-label"
          title={`${draftLabels.lineLabel} word`}
          presets={LINE_LABEL_PRESETS}
          value={draftLine}
          disabled={disabled || busy}
          onChange={setDraftLine}
        />
      </div>
      {notice ? (
        <p className={notice.tone === "ok" ? "text-sm text-emerald-400" : "text-sm text-rose-400"}>{notice.text}</p>
      ) : null}
      <CommandButtonWithInfo termId="registry.save-scope-labels">
        <Button
          variant="default"
          className="self-start"
          disabled={disabled || busy || unchanged || !patternsOk}
          onClick={() => void onSave()}
        >
          Save display words
        </Button>
      </CommandButtonWithInfo>
    </div>
  );
}