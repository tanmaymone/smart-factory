package com.factory.edge.command;

import static org.assertj.core.api.Assertions.assertThat;

import com.factory.edge.config.EdgeConfigProperties;
import com.factory.edge.mqtt.MqttProperties;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("EDGE-M44")
class MqttCommandClientIdTest {

    @Test
    void stableCommandClientIdSkipsRedundantSiteSuffix() {
        MqttProperties mqtt = new MqttProperties();
        mqtt.setClientId("plant-edge-indore");

        EdgeConfigProperties cfg = new EdgeConfigProperties();
        cfg.setConfigSyncEnabled(true);
        cfg.setSiteId("INDORE");

        assertThat(MqttCommandClient.commandClientId(mqtt, cfg)).isEqualTo("plant-edge-indore-commands");
    }

    @Test
    void insertsSiteSuffixWhenClientIdOmitsSite() {
        MqttProperties mqtt = new MqttProperties();
        mqtt.setClientId("plant-edge");

        EdgeConfigProperties cfg = new EdgeConfigProperties();
        cfg.setConfigSyncEnabled(true);
        cfg.setSiteId("INDORE");

        assertThat(MqttCommandClient.commandClientId(mqtt, cfg)).isEqualTo("plant-edge-INDORE-commands");
    }
}