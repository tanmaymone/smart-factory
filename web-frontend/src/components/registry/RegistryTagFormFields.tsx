"use client";

import { NumberField } from "@/components/registry/NumberField";
import { Checkbox } from "@/components/ui/checkbox";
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
import type { Protocol, TagDataType, TagMappingRequest } from "@/lib/types";

const PROTOCOLS: Protocol[] = ["OPC_UA", "S7", "MODBUS_TCP", "BACNET_IP"];
const DATA_TYPES: TagDataType[] = ["FLOAT", "INT", "BOOLEAN", "STRING"];

export function RegistryTagFormFields({
  form,
  submitting,
  onPatch,
}: {
  form: TagMappingRequest;
  submitting: boolean;
  onPatch: <K extends keyof TagMappingRequest>(
    key: K,
    value: TagMappingRequest[K],
  ) => void;
}) {
  return (
    <div className="grid max-h-[60vh] gap-3 overflow-y-auto pr-1 sm:grid-cols-2">
      <div className="flex flex-col gap-1.5 sm:col-span-2">
        <LabelWithInfo termId="registry.tag-code" htmlFor="tag-code">
          Tag code
        </LabelWithInfo>
        <Input
          id="tag-code"
          className="mono font-mono"
          value={form.tagCode}
          onChange={(e) => onPatch("tagCode", e.target.value)}
          disabled={submitting}
        />
      </div>
      <div className="flex flex-col gap-1.5 sm:col-span-2">
        <LabelWithInfo termId="registry.description" htmlFor="description">
          Description
        </LabelWithInfo>
        <Input
          id="description"
          value={form.description}
          onChange={(e) => onPatch("description", e.target.value)}
          disabled={submitting}
        />
      </div>
      <div className="flex flex-col gap-1.5">
        <LabelWithInfo termId="registry.protocol">Protocol</LabelWithInfo>
        <Select
          value={form.protocol}
          onValueChange={(v) => onPatch("protocol", v as Protocol)}
          disabled={submitting}
        >
          <SelectTrigger>
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            {PROTOCOLS.map((item) => (
              <SelectItem key={item} value={item}>
                {item}
              </SelectItem>
            ))}
          </SelectContent>
        </Select>
      </div>
      <div className="flex flex-col gap-1.5">
        <LabelWithInfo termId="registry.data-type">Data type</LabelWithInfo>
        <Select
          value={form.dataType}
          onValueChange={(v) => onPatch("dataType", v as TagDataType)}
          disabled={submitting}
        >
          <SelectTrigger>
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            {DATA_TYPES.map((item) => (
              <SelectItem key={item} value={item}>
                {item}
              </SelectItem>
            ))}
          </SelectContent>
        </Select>
      </div>
      <div className="flex flex-col gap-1.5 sm:col-span-2">
        <LabelWithInfo termId="onboarding.endpoint" htmlFor="endpoint">
          Endpoint URL
        </LabelWithInfo>
        <Input
          id="endpoint"
          className="mono font-mono text-sm"
          value={form.endpointUrl}
          onChange={(e) => onPatch("endpointUrl", e.target.value)}
          disabled={submitting}
        />
      </div>
      <div className="flex flex-col gap-1.5 sm:col-span-2">
        <LabelWithInfo termId="registry.external-address" htmlFor="address">
          External address
        </LabelWithInfo>
        <Input
          id="address"
          className="mono font-mono"
          value={form.externalAddress}
          onChange={(e) => onPatch("externalAddress", e.target.value)}
          disabled={submitting}
        />
      </div>
      <div className="flex flex-col gap-1.5">
        <LabelWithInfo termId="registry.unit" htmlFor="unit">
          Unit
        </LabelWithInfo>
        <Input
          id="unit"
          value={form.unit ?? ""}
          onChange={(e) => onPatch("unit", e.target.value)}
          disabled={submitting}
        />
      </div>
      <div className="flex items-center gap-2 pt-6">
        <Checkbox
          id="writable"
          checked={form.writable}
          onCheckedChange={(v) => onPatch("writable", v === true)}
          disabled={submitting}
        />
        <LabelWithInfo
          termId="registry.writable"
          htmlFor="writable"
          labelClassName="normal-case tracking-normal"
        >
          Writable
        </LabelWithInfo>
      </div>
      <div className="flex items-start gap-2 sm:col-span-2">
        <Checkbox
          id="critical-flag"
          checked={form.critical ?? false}
          onCheckedChange={(v) => onPatch("critical", v === true)}
          disabled={submitting}
          className="mt-0.5"
        />
        <div className="space-y-0.5">
          <LabelWithInfo
            termId="registry.critical"
            htmlFor="critical-flag"
            labelClassName="normal-case tracking-normal"
          >
            Critical parameter
          </LabelWithInfo>
          <p className="text-sm text-muted-foreground">
            PLC writes wait for a different supervisor or admin to approve.
          </p>
        </div>
      </div>
      <NumberField
        id="min"
        label="Min value"
        helpTermId="registry.bounds"
        value={form.minValue}
        onChange={(v) => onPatch("minValue", v)}
        disabled={submitting}
      />
      <NumberField
        id="max"
        label="Max value"
        helpTermId="registry.bounds"
        value={form.maxValue}
        onChange={(v) => onPatch("maxValue", v)}
        disabled={submitting}
      />
      <NumberField
        id="deadband"
        label="Deadband"
        helpTermId="registry.deadband"
        value={form.deadband}
        onChange={(v) => onPatch("deadband", v ?? 0)}
        disabled={submitting}
      />
      <div className="flex flex-col gap-1.5">
        <LabelWithInfo termId="registry.interlock-key" htmlFor="interlock">
          Interlock rule key
        </LabelWithInfo>
        <Input
          id="interlock"
          className="mono font-mono"
          value={form.interlockRuleKey ?? ""}
          onChange={(e) => onPatch("interlockRuleKey", e.target.value)}
          disabled={submitting}
        />
      </div>
      <NumberField
        id="warn-low"
        label="Warning low"
        helpTermId="registry.warning-thresholds"
        value={form.warningLow}
        onChange={(v) => onPatch("warningLow", v)}
        disabled={submitting}
      />
      <NumberField
        id="warn-high"
        label="Warning high"
        helpTermId="registry.warning-thresholds"
        value={form.warningHigh}
        onChange={(v) => onPatch("warningHigh", v)}
        disabled={submitting}
      />
      <NumberField
        id="crit-low"
        label="Critical low"
        helpTermId="registry.critical-thresholds"
        value={form.criticalLow}
        onChange={(v) => onPatch("criticalLow", v)}
        disabled={submitting}
      />
      <NumberField
        id="crit-high"
        label="Critical high"
        helpTermId="registry.critical-thresholds"
        value={form.criticalHigh}
        onChange={(v) => onPatch("criticalHigh", v)}
        disabled={submitting}
      />
    </div>
  );
}
