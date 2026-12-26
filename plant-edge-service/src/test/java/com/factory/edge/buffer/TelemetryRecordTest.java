package com.factory.edge.buffer;

import static org.assertj.core.api.Assertions.assertThat;

import org.eclipse.milo.opcua.stack.core.types.builtin.unsigned.Unsigned;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class TelemetryRecordTest {

    @Test
    @Tag("EDGE-NS")
    void normalizeOpcScalar_mapsUIntegerToInt32WireType() {
        Object normalized = TelemetryRecord.normalizeOpcScalar(Unsigned.uint(11));
        assertThat(normalized).isEqualTo(11);
        assertThat(TelemetryRecord.typeOf(normalized)).isEqualTo(TelemetryRecord.TYPE_INT32);
    }
}