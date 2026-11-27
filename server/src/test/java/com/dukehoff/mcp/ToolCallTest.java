/*
 * Copyright 2026 Dukehoff GmbH
 * SPDX-License-Identifier: Apache-2.0
 */
package com.dukehoff.mcp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.List;
import java.util.Set;
import org.junit.Test;

public class ToolCallTest {

    @Test
    public void describingNamesOnlyTheClientsTools() {
        assertTrue(ToolCall.describing(Set.of("rename"), () -> Offered.has("rename")));
        assertFalse(ToolCall.describing(Set.of("rename"), () -> Offered.has("debug")));
    }

    @Test
    public void aCallSeesItsToolsAndItsWritePermissions() throws Exception {
        List<String> registered = ToolCall.in(Set.of("rename"), List.of("../shared"), () -> {
            assertTrue(Offered.has("rename"));
            return WriteBoundary.registered();
        });
        assertEquals(List.of("../shared"), registered);
    }

    /** The next call on this thread of the pool must not inherit the previous client's context. */
    @Test
    public void theContextIsClearedAfterwards() throws Exception {
        ToolCall.describing(Set.of("rename"), () -> null);
        assertTrue(Offered.has("anything"));

        ToolCall.in(Set.of("rename"), List.of("../shared"), () -> null);
        assertTrue(Offered.has("anything"));
        assertEquals(List.of(), WriteBoundary.registered());
    }

    @Test
    public void theContextIsClearedWhenTheToolFails() {
        try {
            ToolCall.in(Set.of("rename"), List.of("../shared"), () -> {
                throw new IllegalStateException("the tool failed");
            });
            fail("the exception should reach the caller");
        } catch (Exception ex) {
            assertEquals("the tool failed", ex.getMessage());
        }
        assertTrue(Offered.has("anything"));
        assertEquals(List.of(), WriteBoundary.registered());
    }
}
