/*
 * Copyright 2026 Dukehoff GmbH
 * SPDX-License-Identifier: Apache-2.0
 */
package com.dukehoff.mcp;

import java.util.List;

/**
 * The Java tools, for a module that offers them inside an IDE instead of over this server's own
 * protocol: the NetBeans module com.dukehoff.mcp.acp publishes them to the agents of the IDE's ACP
 * plugin, which runs its own MCP endpoint and discovers tool providers in the lookup.
 * <p>
 * A caller that is not {@link McpServer} owns what the protocol otherwise does: it sets the context
 * of each call ({@link ToolCall}) and translates {@link Tool.Result} into its own answer.
 */
public final class Tools {

    private Tools() {
    }

    /**
     * The tools working on the projects open in the IDE ({@link Workspace#ofOpenProjects()}): nothing
     * is opened or primed, and each call sees the projects open at that moment. The tools are
     * stateless and may be kept and called from several threads. Relative paths must resolve
     * to a single target across the open projects.
     */
    public static List<Tool> ofOpenProjects() {
        return McpArgsProcessor.tools(Workspace.ofOpenProjects(null, true));
    }
}
