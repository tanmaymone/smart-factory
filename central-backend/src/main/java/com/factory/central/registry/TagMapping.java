package com.factory.central.registry;

import java.util.Objects;
import java.util.UUID;

public class TagMapping {

    private UUID id;

    private String siteId;

    private String lineId;

    private String tagCode;

    private String description;

    private Protocol protocol;

    private String endpointUrl;

    private String externalAddress;

    private TagDataType dataType;

    private String unit;

    private boolean writable;

    private Double minValue;

    private Double maxValue;

    private double deadband;

    private Double warningLow;

    private Double warningHigh;

    private Double criticalLow;

    private Double criticalHigh;

    private String interlockRuleKey;

    private boolean critical;

    private RegistryLifecycle lifecycle;

    protected TagMapping() {
    }

    public TagMapping(
            UUID id,
            String siteId,
            String lineId,
            String tagCode,
            String description,
            Protocol protocol,
            String endpointUrl,
            String externalAddress,
            TagDataType dataType,
            String unit,
            boolean writable,
            Double minValue,
            Double maxValue,
            double deadband,
            Double warningLow,
            Double warningHigh,
            Double criticalLow,
            Double criticalHigh,
            String interlockRuleKey) {
        this(
                id,
                siteId,
                lineId,
                tagCode,
                description,
                protocol,
                endpointUrl,
                externalAddress,
                dataType,
                unit,
                writable,
                minValue,
                maxValue,
                deadband,
                warningLow,
                warningHigh,
                criticalLow,
                criticalHigh,
                interlockRuleKey,
                RegistryLifecycle.ACTIVE);
    }

    public TagMapping(
            UUID id,
            String siteId,
            String lineId,
            String tagCode,
            String description,
            Protocol protocol,
            String endpointUrl,
            String externalAddress,
            TagDataType dataType,
            String unit,
            boolean writable,
            Double minValue,
            Double maxValue,
            double deadband,
            Double warningLow,
            Double warningHigh,
            Double criticalLow,
            Double criticalHigh,
            String interlockRuleKey,
            RegistryLifecycle lifecycle) {
        this.id = id;
        this.siteId = siteId;
        this.lineId = lineId;
        this.tagCode = tagCode;
        this.description = description;
        this.protocol = protocol;
        this.endpointUrl = endpointUrl;
        this.externalAddress = externalAddress;
        this.dataType = dataType;
        this.unit = unit;
        this.writable = writable;
        this.minValue = minValue;
        this.maxValue = maxValue;
        this.deadband = deadband;
        this.warningLow = warningLow;
        this.warningHigh = warningHigh;
        this.criticalLow = criticalLow;
        this.criticalHigh = criticalHigh;
        this.interlockRuleKey = interlockRuleKey;
        this.critical = false;
        this.lifecycle = lifecycle == null ? RegistryLifecycle.ACTIVE : lifecycle;
    }

    void restoreCritical(boolean critical) {
        this.critical = critical;
    }

    public static TagMapping create(UUID id, TagMappingRequest request) {
        RegistryLifecycle lifecycle =
                request.lifecycle() == null ? RegistryLifecycle.ACTIVE : request.lifecycle();
        TagMapping tag = new TagMapping(
                id,
                request.siteId(),
                request.lineId(),
                request.tagCode(),
                request.description(),
                request.protocol(),
                request.endpointUrl(),
                request.externalAddress(),
                request.dataType(),
                request.unit(),
                request.writable(),
                request.minValue(),
                request.maxValue(),
                request.deadband(),
                request.warningLow(),
                request.warningHigh(),
                request.criticalLow(),
                request.criticalHigh(),
                request.interlockRuleKey(),
                lifecycle);
        tag.critical = request.critical() != null && request.critical();
        return tag;
    }

    public void apply(TagMappingRequest request) {
        this.tagCode = request.tagCode();
        this.description = request.description();
        this.protocol = request.protocol();
        this.endpointUrl = request.endpointUrl();
        this.externalAddress = request.externalAddress();
        this.dataType = request.dataType();
        this.unit = request.unit();
        this.writable = request.writable();
        this.minValue = request.minValue();
        this.maxValue = request.maxValue();
        this.deadband = request.deadband();
        this.warningLow = request.warningLow();
        this.warningHigh = request.warningHigh();
        this.criticalLow = request.criticalLow();
        this.criticalHigh = request.criticalHigh();
        this.interlockRuleKey = request.interlockRuleKey();
        if (request.lifecycle() != null) {
            this.lifecycle = request.lifecycle();
        }
        if (request.critical() != null) {
            this.critical = request.critical();
        }
    }

    public void applyBatch(
            String description,
            Protocol protocol,
            String endpointUrl,
            String externalAddress,
            TagDataType dataType,
            String unit,
            boolean writable,
            Double minValue,
            Double maxValue,
            double deadband,
            Double warningLow,
            Double warningHigh,
            Double criticalLow,
            Double criticalHigh,
            String interlockRuleKey,
            Boolean critical,
            boolean criticalExplicit,
            RegistryLifecycle lifecycle) {
        this.description = description;
        this.protocol = protocol;
        this.endpointUrl = endpointUrl;
        this.externalAddress = externalAddress;
        this.dataType = dataType;
        this.unit = unit;
        this.writable = writable;
        this.minValue = minValue;
        this.maxValue = maxValue;
        this.deadband = deadband;
        this.warningLow = warningLow;
        this.warningHigh = warningHigh;
        this.criticalLow = criticalLow;
        this.criticalHigh = criticalHigh;
        this.interlockRuleKey = interlockRuleKey;
        if (lifecycle != null) {
            this.lifecycle = lifecycle;
        }
        if (criticalExplicit && critical != null) {
            this.critical = critical;
        }
    }

    /** Fields that affect edge manifest {@code contentHash}; {@code critical} is control-plane only. */
    public boolean edgeManifestFieldsEqual(TagMapping other) {
        if (other == null) {
            return false;
        }
        return Objects.equals(tagCode, other.tagCode)
                && Objects.equals(description, other.description)
                && protocol == other.protocol
                && Objects.equals(endpointUrl, other.endpointUrl)
                && Objects.equals(externalAddress, other.externalAddress)
                && dataType == other.dataType
                && Objects.equals(unit, other.unit)
                && writable == other.writable
                && Objects.equals(minValue, other.minValue)
                && Objects.equals(maxValue, other.maxValue)
                && Double.compare(deadband, other.deadband) == 0
                && Objects.equals(warningLow, other.warningLow)
                && Objects.equals(warningHigh, other.warningHigh)
                && Objects.equals(criticalLow, other.criticalLow)
                && Objects.equals(criticalHigh, other.criticalHigh)
                && Objects.equals(interlockRuleKey, other.interlockRuleKey)
                && lifecycle == other.lifecycle;
    }

    public TagMapping copyEdgeManifestSnapshot() {
        return new TagMapping(
                id,
                siteId,
                lineId,
                tagCode,
                description,
                protocol,
                endpointUrl,
                externalAddress,
                dataType,
                unit,
                writable,
                minValue,
                maxValue,
                deadband,
                warningLow,
                warningHigh,
                criticalLow,
                criticalHigh,
                interlockRuleKey,
                lifecycle);
    }

    public boolean reconcileSeed(
            String endpointUrl,
            Double warningLow,
            Double warningHigh,
            Double criticalLow,
            Double criticalHigh,
            String externalAddress) {
        boolean changed = false;
        if (!Objects.equals(this.endpointUrl, endpointUrl)) {
            this.endpointUrl = endpointUrl;
            changed = true;
        }
        if (!Objects.equals(this.warningLow, warningLow)) {
            this.warningLow = warningLow;
            changed = true;
        }
        if (!Objects.equals(this.warningHigh, warningHigh)) {
            this.warningHigh = warningHigh;
            changed = true;
        }
        if (!Objects.equals(this.criticalLow, criticalLow)) {
            this.criticalLow = criticalLow;
            changed = true;
        }
        if (!Objects.equals(this.criticalHigh, criticalHigh)) {
            this.criticalHigh = criticalHigh;
            changed = true;
        }
        if (retargetLegacyNode(externalAddress)) {
            changed = true;
        }
        return changed;
    }

    /**
     * Move a tag off a known Prosys seed {@code ns=3;i=…} address onto the seeded {@code nsu=} form.
     * Hand-edited addresses (including {@code ns=3;s=…}) are left alone and fail at the edge.
     */
    private boolean retargetLegacyNode(String seeded) {
        if (seeded == null || seeded.isBlank() || seeded.equals(externalAddress)) {
            return false;
        }
        if (!isLegacySeedAddress(tagCode, externalAddress)) {
            return false;
        }
        externalAddress = seeded;
        return true;
    }

    static boolean isLegacySeedAddress(String tagCode, String address) {
        if (address == null) {
            return false;
        }
        return switch (tagCode) {
            case "VALVE_101_POS" -> "ns=3;i=1001".equals(address) || "ns=3;i=1007".equals(address);
            case "REACTOR_TEMP_SP" -> "ns=3;i=1003".equals(address) || "ns=3;i=1007".equals(address);
            case "VALVE_201_POS" -> "ns=3;i=1004".equals(address) || "ns=3;i=1007".equals(address);
            case "REACTOR_TEMP_C" -> "ns=3;i=1002".equals(address);
            default -> false;
        };
    }

    public UUID getId() {
        return id;
    }

    public String getSiteId() {
        return siteId;
    }

    public String getLineId() {
        return lineId;
    }

    public String getTagCode() {
        return tagCode;
    }

    public String getDescription() {
        return description;
    }

    public Protocol getProtocol() {
        return protocol;
    }

    public String getEndpointUrl() {
        return endpointUrl;
    }

    public String getExternalAddress() {
        return externalAddress;
    }

    public TagDataType getDataType() {
        return dataType;
    }

    public String getUnit() {
        return unit;
    }

    public boolean isWritable() {
        return writable;
    }

    public Double getMinValue() {
        return minValue;
    }

    public Double getMaxValue() {
        return maxValue;
    }

    public double getDeadband() {
        return deadband;
    }

    public Double getWarningLow() {
        return warningLow;
    }

    public Double getWarningHigh() {
        return warningHigh;
    }

    public Double getCriticalLow() {
        return criticalLow;
    }

    public Double getCriticalHigh() {
        return criticalHigh;
    }

    public String getInterlockRuleKey() {
        return interlockRuleKey;
    }

    public RegistryLifecycle getLifecycle() {
        return lifecycle;
    }

    public boolean isCritical() {
        return critical;
    }
}
