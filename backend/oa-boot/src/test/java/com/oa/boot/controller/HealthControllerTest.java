package com.oa.boot.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.oa.common.api.Result;

class HealthControllerTest {

    private final HealthController controller = new HealthController("oa");

    @Test
    void healthReturnsUpWrappedInResult() {
        Result<HealthController.HealthResponse> result = controller.health();

        assertEquals(0, result.code());
        assertEquals("操作成功", result.message());
        assertNotNull(result.timestamp());
        assertNotNull(result.data());
        assertEquals("UP", result.data().status());
        assertEquals("oa", result.data().service());
        assertNotNull(result.data().timestamp());
        assertTrue(result.data().timestamp().toString().endsWith("Z"));
    }
}