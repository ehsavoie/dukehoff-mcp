/*
 * Copyright 2026 Dukehoff GmbH
 * SPDX-License-Identifier: Apache-2.0
 */
package com.dukehoff.mcp;

import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.function.Supplier;

/**
 * The context of one client's request, for a caller that offers the tools itself ({@link Tools}).
 * Which tools the client has ({@link Offered}) and where its registration allows writes
 * ({@link WriteBoundary}) are thread locals the tools read while they run, because one set of tools
 * serves every client of a server. A caller that leaves them unset gets descriptions naming tools
 * the agent does not have, and a thread of its pool keeps the previous call's write permissions.
 */
public final class ToolCall {

    private ToolCall() {
    }

    /**
     * Reads descriptions and schemas, which name only tools of this client.
     *
     * @param offered the names of the tools the client sees
     */
    public static <T> T describing(Set<String> offered, Supplier<T> body) {
        Offered.set(offered);
        try {
            return body.get();
        } finally {
            Offered.clear();
        }
    }

    /**
     * Calls a tool.
     *
     * @param offered the names of the tools the client sees
     * @param allowWrites folders the client's registration allows besides the workspace; empty for a
     *     client that has no way to ask the user about writes outside the open projects
     */
    public static <T> T in(Set<String> offered, List<String> allowWrites, Callable<T> body) throws Exception {
        Offered.set(offered);
        WriteBoundary.set(allowWrites);
        try {
            return body.call();
        } finally {
            Offered.clear();
            WriteBoundary.clear();
        }
    }
}
