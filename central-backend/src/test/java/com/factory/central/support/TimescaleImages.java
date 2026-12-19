package com.factory.central.support;

import org.testcontainers.utility.DockerImageName;

/** Single switch for Timescale Testcontainers image tag (`2.32.3-pg16`). */
public final class TimescaleImages {

    public static final String IMAGE = "timescale/timescaledb:2.32.3-pg16";

    public static final DockerImageName DOCKER_IMAGE = DockerImageName.parse(IMAGE);

    private TimescaleImages() {}
}