package com.factory.central.hmi.ast;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.factory.central.hmi.domain.HmiErrorCode;
import com.factory.central.hmi.domain.HmiException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import java.util.List;
import org.junit.jupiter.api.Test;

class HmiJsonCodecTest {

    @Test
    void parsesLifecycleDraftFixture() throws Exception {
        String json =
                """
                {
                  "canvasWidth": 800,
                  "canvasHeight": 600,
                  "elements": [
                    {
                      "type": "IO_FIELD",
                      "id": "t1",
                      "x": 10, "y": 10, "width": 120, "height": 40, "z": 1,
                      "click": {"type": "NONE"},
                      "rules": [
                        {"op": "GT", "tagCode": "REACTOR_TEMP_C", "value": 50.0,
                         "effect": {"kind": "FILL_COLOR", "color": "#FF0000"}}
                      ],
                      "tagCode": "REACTOR_TEMP_C",
                      "fractionDigits": 1,
                      "showUnit": true
                    }
                  ]
                }
                """;
        var root = new ObjectMapper().readTree(json);
        HmiJsonCodec codec = new HmiJsonCodec();
        var elements = codec.parseElements(root.get("elements"));
        HmiAstValidator validator = new HmiAstValidator(new com.factory.central.hmi.HmiProperties());
        validator.validateDraft(root.get("canvasWidth").asInt(), root.get("canvasHeight").asInt(), elements);
        assertThat(elements).hasSize(1);
    }

    @Test
    void omittedGeometryFieldFailsAstValidationNotSilentZero() throws Exception {
        HmiJsonCodec codec = new HmiJsonCodec();
        ObjectMapper mapper = new ObjectMapper();
        ArrayNode elements = mapper.createArrayNode();
        elements.add(mapper.readTree(
                """
                {
                  "type": "STATIC_TEXT_BOX",
                  "id": "t",
                  "y": 0, "width": 10, "height": 10, "z": 0,
                  "click": {"type": "NONE"},
                  "rules": [],
                  "text": "Hi"
                }
                """));
        HmiAstValidator validator = new HmiAstValidator(new com.factory.central.hmi.HmiProperties());
        List<HmiElement> parsed = codec.parseElements(elements);
        assertThatThrownBy(() -> validator.validateDraft(800, 600, parsed))
                .isInstanceOf(HmiException.class)
                .satisfies(ex -> assertThat(((HmiException) ex).getCode()).isEqualTo(HmiErrorCode.AST_INVALID));
    }

    @Test
    void omittedIoFieldFractionDigitsFailsAstValidation() throws Exception {
        HmiJsonCodec codec = new HmiJsonCodec();
        ObjectMapper mapper = new ObjectMapper();
        ArrayNode elements = mapper.createArrayNode();
        elements.add(mapper.readTree(
                """
                {
                  "type": "IO_FIELD",
                  "id": "a",
                  "x": 0, "y": 0, "width": 80, "height": 30, "z": 0,
                  "click": {"type": "NONE"},
                  "rules": [],
                  "tagCode": "T",
                  "showUnit": false
                }
                """));
        HmiAstValidator validator = new HmiAstValidator(new com.factory.central.hmi.HmiProperties());
        var parsed = codec.parseElements(elements);
        assertThatThrownBy(() -> validator.validateDraft(800, 600, parsed))
                .isInstanceOf(HmiException.class)
                .satisfies(ex -> assertThat(((HmiException) ex).getCode()).isEqualTo(HmiErrorCode.AST_INVALID));
    }

    @Test
    void parsesWriteFieldElement() throws Exception {
        HmiJsonCodec codec = new HmiJsonCodec();
        var elements = codec.parseElements(new ObjectMapper().readTree(
                """
                [{"type":"WRITE_FIELD","id":"w1","x":0,"y":0,"width":80,"height":30,"z":0,
                  "click":{"type":"NONE"},"rules":[],"tagCode":"T","fractionDigits":1,"showUnit":true}]
                """));
        assertThat(elements.getFirst()).isInstanceOf(WriteFieldElement.class);
    }

    @Test
    void parsesOpenWriteModalClick() throws Exception {
        HmiJsonCodec codec = new HmiJsonCodec();
        ObjectMapper mapper = new ObjectMapper();
        var elements = codec.parseElements(mapper.readTree(
                """
                [{"type":"IO_FIELD","id":"a","x":0,"y":0,"width":80,"height":30,"z":0,
                  "click":{"type":"OPEN_WRITE_MODAL","tagCode":"T"},
                  "rules":[],"tagCode":"T","fractionDigits":0,"showUnit":false}]
                """));
        assertThat(elements.getFirst().click()).isInstanceOf(ClickOpenWriteModal.class);
    }

    @Test
    void explicitNullFractionDigitsRejectedByValidator() throws Exception {
        String json =
                """
                {
                  "type": "IO_FIELD",
                  "id": "a",
                  "x": 0, "y": 0, "width": 80, "height": 30, "z": 0,
                  "click": {"type": "NONE"},
                  "rules": [],
                  "tagCode": "T",
                  "fractionDigits": null,
                  "showUnit": false
                }
                """;
        HmiJsonCodec codec = new HmiJsonCodec();
        HmiAstValidator validator = new HmiAstValidator(new com.factory.central.hmi.HmiProperties());
        var element = codec.parseElements(new ObjectMapper().readTree("[" + json + "]"));
        assertThatThrownBy(() -> validator.validateDraft(800, 600, element))
                .isInstanceOf(HmiException.class)
                .satisfies(ex -> assertThat(((HmiException) ex).getCode()).isEqualTo(HmiErrorCode.AST_INVALID));
    }

    @Test
    void parsesPipeAndSymbolWithoutGroupId() throws Exception {
        HmiJsonCodec codec = new HmiJsonCodec();
        HmiAstValidator validator = new HmiAstValidator(new com.factory.central.hmi.HmiProperties());
        var elements = codec.parseElements(new ObjectMapper().readTree(
                """
                [
                  {"type":"PIPE","id":"c","x":40,"y":40,"width":160,"height":16,"z":1,
                    "click":{"type":"NONE"},"rules":[],"orientation":"HORIZONTAL",
                    "arrows":"NONE","strokeWidth":2,"rotationDeg":0},
                  {"type":"SYMBOL","id":"b","x":40,"y":40,"width":64,"height":64,"z":1,
                    "click":{"type":"NONE"},"rules":[],"symbolKey":"TRIANGLE",
                    "tagCode":null,"strokeWidth":2,"rotationDeg":0,"triangleVerts":null}
                ]
                """));
        validator.validateDraft(1280, 720, elements);
        assertThat(elements).hasSize(2);
    }

    @Test
    void parsesStudioPaletteFixture() throws Exception {
        String json =
                """
                [
                  {
                    "type": "STATIC_TEXT_BOX",
                    "id": "el_abc12345",
                    "x": 40, "y": 40, "width": 160, "height": 28, "z": 1,
                    "click": {"type": "NONE"},
                    "rules": [],
                    "text": "Label"
                  },
                  {
                    "type": "SYMBOL",
                    "id": "el_def67890",
                    "x": 40, "y": 40, "width": 64, "height": 64, "z": 1,
                    "click": {"type": "NONE"},
                    "rules": [],
                    "symbolKey": "TRIANGLE",
                    "tagCode": null,
                    "strokeWidth": 2,
                    "rotationDeg": 0,
                    "triangleVerts": null
                  },
                  {
                    "type": "PIPE",
                    "id": "el_pipe1234",
                    "x": 40, "y": 40, "width": 160, "height": 16, "z": 1,
                    "click": {"type": "NONE"},
                    "rules": [],
                    "orientation": "HORIZONTAL",
                    "arrows": "NONE",
                    "flowTagCode": null,
                    "strokeWidth": 2,
                    "rotationDeg": 0
                  }
                ]
                """;
        HmiJsonCodec codec = new HmiJsonCodec();
        HmiAstValidator validator = new HmiAstValidator(new com.factory.central.hmi.HmiProperties());
        var elements = codec.parseElements(new ObjectMapper().readTree(json));
        validator.validateDraft(1280, 720, elements);
        assertThat(elements).hasSize(3);
    }
}