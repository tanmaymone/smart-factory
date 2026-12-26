package com.factory.central.hmi.ast;

import com.factory.central.hmi.HmiProperties;
import com.factory.central.hmi.domain.HmiErrorCode;
import com.factory.central.hmi.domain.HmiErrorResponse;
import com.factory.central.hmi.domain.HmiException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class HmiAstValidator {

    private static final Pattern ID_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");
    private static final Pattern COLOR_PATTERN = Pattern.compile("^#[0-9A-Fa-f]{6}$");
    private static final Pattern SCREEN_CODE = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");
    private static final Set<String> SYMBOL_KEYS =
            Set.of("TRIANGLE", "RECTANGLE", "CIRCLE");
    private static final Set<String> PIPE_ARROWS = Set.of("NONE", "ONE", "BOTH");
    private static final int SHAPE_STROKE_MIN = 1;
    private static final int SHAPE_STROKE_MAX = 24;
    private static final int ROTATION_MIN = -180;
    private static final int ROTATION_MAX = 180;
    private static final int STATIC_TEXT_FONT_MIN = 12;
    private static final int STATIC_TEXT_FONT_MAX = 48;

    private final HmiProperties properties;

    public HmiAstValidator(HmiProperties properties) {
        this.properties = properties;
    }

    public void validateDraft(int canvasWidth, int canvasHeight, List<HmiElement> elements) {
        List<HmiErrorResponse.FieldErrorDetail> errors = new ArrayList<>();
        validateCanvas(canvasWidth, canvasHeight, errors);
        if (elements == null) {
            elements = List.of();
        }
        if (elements.size() > properties.getMaxElements()) {
            errors.add(new HmiErrorResponse.FieldErrorDetail("elements", "element count exceeds cap"));
        }
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < elements.size(); i++) {
            validateElement(elements.get(i), "elements[" + i + "]", ids, errors);
        }
        if (!errors.isEmpty()) {
            String code = errors.stream().anyMatch(e -> e.field().startsWith("elements") && e.message().contains("cap"))
                    ? HmiErrorCode.ELEMENT_CAP
                    : HmiErrorCode.AST_INVALID;
            throw new HmiException(code, "Invalid element AST", HttpStatus.BAD_REQUEST, errors);
        }
    }

    private void validateCanvas(int w, int h, List<HmiErrorResponse.FieldErrorDetail> errors) {
        if (w < properties.getMinCanvas() || w > properties.getMaxCanvas()) {
            errors.add(new HmiErrorResponse.FieldErrorDetail("canvasWidth", "out of range"));
        }
        if (h < properties.getMinCanvas() || h > properties.getMaxCanvas()) {
            errors.add(new HmiErrorResponse.FieldErrorDetail("canvasHeight", "out of range"));
        }
    }

    private void validateElement(
            HmiElement el, String path, Set<String> ids, List<HmiErrorResponse.FieldErrorDetail> errors) {
        if (el == null) {
            errors.add(new HmiErrorResponse.FieldErrorDetail(path, "must not be null"));
            return;
        }
        if (el.id() == null || !ID_PATTERN.matcher(el.id()).matches()) {
            errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".id", "invalid id"));
        } else if (!ids.add(el.id())) {
            errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".id", "duplicate id"));
        }
        validateGeometry(el, path, errors);
        if (el.groupId() != null && !el.groupId().isBlank()) {
            if (!ID_PATTERN.matcher(el.groupId()).matches()) {
                errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".groupId", "invalid group id"));
            }
        }
        validateClick(el.click(), path + ".click", errors);
        List<HmiAnimRule> rules = el.rules() == null ? List.of() : el.rules();
        if (rules.size() > properties.getMaxRulesPerElement()) {
            errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".rules", "rule count exceeds cap"));
        }
        for (int r = 0; r < rules.size(); r++) {
            validateRule(rules.get(r), path + ".rules[" + r + "]", errors);
        }
        validateWidgetSpecific(el, path, errors);
    }

    private void validateGeometry(HmiElement el, String path, List<HmiErrorResponse.FieldErrorDetail> errors) {
        requireNonNull(el.x(), path + ".x", errors);
        requireNonNull(el.y(), path + ".y", errors);
        requireNonNull(el.width(), path + ".width", errors);
        requireNonNull(el.height(), path + ".height", errors);
        requireNonNull(el.z(), path + ".z", errors);
        if (el.x() != null && (el.x() < 0 || el.x() > properties.getMaxCanvas())) {
            errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".x", "out of range"));
        }
        if (el.y() != null && (el.y() < 0 || el.y() > properties.getMaxCanvas())) {
            errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".y", "out of range"));
        }
        if (el.width() != null && (el.width() < 1 || el.width() > properties.getMaxCanvas())) {
            errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".width", "out of range"));
        }
        if (el.height() != null && (el.height() < 1 || el.height() > properties.getMaxCanvas())) {
            errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".height", "out of range"));
        }
        if (el.z() != null && (el.z() < 0 || el.z() > 999)) {
            errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".z", "out of range"));
        }
    }

    private void validateClick(HmiClick click, String path, List<HmiErrorResponse.FieldErrorDetail> errors) {
        if (click == null) {
            errors.add(new HmiErrorResponse.FieldErrorDetail(path, "required"));
            return;
        }
        switch (click) {
            case ClickOpenWriteModal c -> {
                if (isBlank(c.tagCode())) {
                    errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".tagCode", "required"));
                }
                if (c.presetValue() != null && !Double.isFinite(c.presetValue())) {
                    errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".presetValue", "must be finite"));
                }
            }
            case ClickNavigateScreen c -> {
                if (c.screenCode() == null || !SCREEN_CODE.matcher(c.screenCode()).matches()) {
                    errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".screenCode", "invalid"));
                }
            }
            case ClickOpenTagTrend c -> {
                if (isBlank(c.tagCode())) {
                    errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".tagCode", "required"));
                }
            }
            default -> {}
        }
    }

    private void validateRule(HmiAnimRule rule, String path, List<HmiErrorResponse.FieldErrorDetail> errors) {
        if (rule == null) {
            errors.add(new HmiErrorResponse.FieldErrorDetail(path, "required"));
            return;
        }
        if (rule.op() == null) {
            errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".op", "required"));
        }
        if (isBlank(rule.tagCode())) {
            errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".tagCode", "required"));
        }
        if (rule.value() == null || !Double.isFinite(rule.value())) {
            errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".value", "required and finite"));
        }
        if (rule.effect() == null) {
            errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".effect", "required"));
        } else {
            validateEffect(rule.effect(), path + ".effect", errors);
        }
        boolean between = rule.op() == HmiCompareOp.BETWEEN || rule.op() == HmiCompareOp.OUTSIDE;
        if (between) {
            if (rule.valueTo() == null || !Double.isFinite(rule.valueTo())) {
                errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".valueTo", "required for BETWEEN/OUTSIDE"));
            } else if (rule.value() != null && rule.value() >= rule.valueTo()) {
                errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".valueTo", "must be greater than value"));
            }
        } else if (rule.valueTo() != null) {
            errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".valueTo", "not allowed for this operator"));
        }
    }

    private void validateEffect(HmiAnimEffect effect, String path, List<HmiErrorResponse.FieldErrorDetail> errors) {
        if (effect.kind() == null) {
            errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".kind", "required"));
            return;
        }
        switch (effect.kind()) {
            case FILL_COLOR, STROKE_COLOR -> {
                if (effect.color() == null || !COLOR_PATTERN.matcher(effect.color()).matches()) {
                    errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".color", "invalid hex color"));
                }
                if (effect.visible() != null) {
                    errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".visible", "not allowed"));
                }
            }
            case VISIBLE, BLINK -> {
                if (effect.visible() == null) {
                    errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".visible", "required"));
                }
                if (effect.color() != null) {
                    errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".color", "not allowed"));
                }
            }
        }
    }

    private void validateWidgetSpecific(HmiElement el, String path, List<HmiErrorResponse.FieldErrorDetail> errors) {
        switch (el) {
            case IoFieldElement e -> validateIoLikeField(e.tagCode(), e.fractionDigits(), e.showUnit(), path, errors);
            case WriteFieldElement e -> validateIoLikeField(e.tagCode(), e.fractionDigits(), e.showUnit(), path, errors);
            case TankLevelElement e -> {
                if (isBlank(e.tagCode())) {
                    errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".tagCode", "required"));
                }
                if (e.scaleMin() == null || !Double.isFinite(e.scaleMin())) {
                    errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".scaleMin", "required"));
                }
                if (e.scaleMax() == null || !Double.isFinite(e.scaleMax())) {
                    errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".scaleMax", "required"));
                }
                if (e.scaleMin() != null && e.scaleMax() != null && e.scaleMin() >= e.scaleMax()) {
                    errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".scaleMax", "must be greater than scaleMin"));
                }
                if (!"VERTICAL".equals(e.orientation()) && !"HORIZONTAL".equals(e.orientation())) {
                    errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".orientation", "invalid"));
                }
            }
            case SymbolElement e -> {
                if (e.symbolKey() == null || !SYMBOL_KEYS.contains(e.symbolKey())) {
                    errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".symbolKey", "invalid"));
                }
                validateShapeStroke(e.strokeWidth(), path + ".strokeWidth", errors);
                validateRotationDeg(e.rotationDeg(), path + ".rotationDeg", errors);
                validateTriangleVerts(e.symbolKey(), e.triangleVerts(), path + ".triangleVerts", errors);
            }
            case PipeElement e -> {
                if (!"HORIZONTAL".equals(e.orientation()) && !"VERTICAL".equals(e.orientation())) {
                    errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".orientation", "invalid"));
                }
                String arrows = e.arrows() == null ? "NONE" : e.arrows();
                if (!PIPE_ARROWS.contains(arrows)) {
                    errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".arrows", "invalid"));
                }
                validateShapeStroke(e.strokeWidth(), path + ".strokeWidth", errors);
                validateRotationDeg(e.rotationDeg(), path + ".rotationDeg", errors);
            }
            case StatusLampElement e -> {
                if (isBlank(e.tagCode())) {
                    errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".tagCode", "required"));
                }
                validateLabel(e.onLabel(), path + ".onLabel", errors);
                validateLabel(e.offLabel(), path + ".offLabel", errors);
            }
            case ActionButtonElement e -> {
                validateLabel(e.label(), path + ".label", errors);
                if (e.click() instanceof ClickNone) {
                    errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".click", "ACTION_BUTTON requires a click"));
                }
            }
            case MiniSparklineElement e -> {
                if (isBlank(e.tagCode())) {
                    errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".tagCode", "required"));
                }
                requireNonNull(e.windowSec(), path + ".windowSec", errors);
                if (e.windowSec() != null && (e.windowSec() < 30 || e.windowSec() > 3600)) {
                    errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".windowSec", "out of range"));
                }
            }
            case StaticTextBoxElement e -> {
                validateLabel(e.text(), path + ".text", errors);
                validateStaticTextFontSize(e.fontSizePx(), path + ".fontSizePx", errors);
            }
        }
    }

    private static void validateStaticTextFontSize(
            Integer fontSizePx, String path, List<HmiErrorResponse.FieldErrorDetail> errors) {
        if (fontSizePx == null) {
            return;
        }
        if (fontSizePx < STATIC_TEXT_FONT_MIN || fontSizePx > STATIC_TEXT_FONT_MAX) {
            errors.add(new HmiErrorResponse.FieldErrorDetail(path, "out of range"));
        }
    }

    private static void validateShapeStroke(
            Integer strokeWidth, String path, List<HmiErrorResponse.FieldErrorDetail> errors) {
        if (strokeWidth == null) {
            return;
        }
        if (strokeWidth < SHAPE_STROKE_MIN || strokeWidth > SHAPE_STROKE_MAX) {
            errors.add(new HmiErrorResponse.FieldErrorDetail(path, "out of range"));
        }
    }

    private static void validateRotationDeg(
            Integer rotationDeg, String path, List<HmiErrorResponse.FieldErrorDetail> errors) {
        if (rotationDeg == null) {
            return;
        }
        if (rotationDeg < ROTATION_MIN || rotationDeg > ROTATION_MAX) {
            errors.add(new HmiErrorResponse.FieldErrorDetail(path, "out of range"));
        }
    }

    private static void validateTriangleVerts(
            String symbolKey,
            List<HmiNormPoint> verts,
            String path,
            List<HmiErrorResponse.FieldErrorDetail> errors) {
        if (!"TRIANGLE".equals(symbolKey)) {
            if (verts != null && !verts.isEmpty()) {
                errors.add(new HmiErrorResponse.FieldErrorDetail(path, "not allowed"));
            }
            return;
        }
        if (verts == null || verts.isEmpty()) {
            return;
        }
        if (verts.size() != 3) {
            errors.add(new HmiErrorResponse.FieldErrorDetail(path, "must have 3 points"));
            return;
        }
        for (int i = 0; i < 3; i++) {
            HmiNormPoint p = verts.get(i);
            if (p == null || p.x() == null || p.y() == null || !Double.isFinite(p.x()) || !Double.isFinite(p.y())) {
                errors.add(new HmiErrorResponse.FieldErrorDetail(path + "[" + i + "]", "invalid"));
                continue;
            }
            if (p.x() < 0 || p.x() > 1 || p.y() < 0 || p.y() > 1) {
                errors.add(new HmiErrorResponse.FieldErrorDetail(path + "[" + i + "]", "out of range"));
            }
        }
    }

    private void validateLabel(String text, String path, List<HmiErrorResponse.FieldErrorDetail> errors) {
        if (text == null || text.isBlank() || text.length() > 128) {
            errors.add(new HmiErrorResponse.FieldErrorDetail(path, "invalid length"));
            return;
        }
        if (text.contains("<") || text.contains(">")) {
            errors.add(new HmiErrorResponse.FieldErrorDetail(path, "invalid characters"));
        }
    }

    private static void validateIoLikeField(
            String tagCode,
            Integer fractionDigits,
            Boolean showUnit,
            String path,
            List<HmiErrorResponse.FieldErrorDetail> errors) {
        if (isBlank(tagCode)) {
            errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".tagCode", "required"));
        }
        requireNonNull(fractionDigits, path + ".fractionDigits", errors);
        requireNonNull(showUnit, path + ".showUnit", errors);
        if (fractionDigits != null && (fractionDigits < 0 || fractionDigits > 6)) {
            errors.add(new HmiErrorResponse.FieldErrorDetail(path + ".fractionDigits", "out of range"));
        }
    }

    private static void requireNonNull(Object value, String field, List<HmiErrorResponse.FieldErrorDetail> errors) {
        if (value == null) {
            errors.add(new HmiErrorResponse.FieldErrorDetail(field, "required"));
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}