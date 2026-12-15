package com.factory.central.registry;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.registry")
public class RegistryProperties {

    /**
     * OPC UA simulation endpoint used when seeding tag mappings.
     * Override with OPC_ENDPOINT_URL when Prosys advertises a hostname
     * (e.g. opc.tcp://Tanmay:53530/OPCUA/SimulationServer).
     */
    private String opcEndpointUrl = "opc.tcp://localhost:53530/OPCUA/SimulationServer";

    /** When false, RegistrySeedRunner skips INDORE/PUNE demo seed (cold-start dry runs). */
    private boolean seedEnabled = false;

    public boolean isSeedEnabled() {
        return seedEnabled;
    }

    public void setSeedEnabled(boolean seedEnabled) {
        this.seedEnabled = seedEnabled;
    }

    public String getOpcEndpointUrl() {
        return opcEndpointUrl;
    }

    public void setOpcEndpointUrl(String opcEndpointUrl) {
        this.opcEndpointUrl = opcEndpointUrl;
    }
}
