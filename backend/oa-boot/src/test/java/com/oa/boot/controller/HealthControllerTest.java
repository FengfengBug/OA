package com.oa.boot.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.junit.jupiter.api.Test;

class HealthControllerTest {

    private final HealthController controller = new HealthController("oa");

    @Test
    void healthReturnsUp() {
        HealthController.HealthResponse response = controller.health();

        assertEquals("UP", response.status());
        assertEquals("oa", response.service());
        assertNotNull(response.timestamp());
    }
}