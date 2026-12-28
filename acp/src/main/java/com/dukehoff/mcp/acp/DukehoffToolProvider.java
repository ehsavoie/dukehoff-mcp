/*
 * Copyright 2026 Dukehoff GmbH
 * SPDX-License-Identifier: Apache-2.0
 */
package com.dukehoff.mcp.acp;

import com.dukehoff.mcp.Tool;
import com.dukehoff.mcp.ToolCall;
import com.dukehoff.mcp.Tools;
import com.dukehoff.mcp.Workspace.AmbiguousPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.netbeans.modules.acp.mcp.spi.McpCallContext;
import org.netbeans.modules.acp.mcp.spi.McpToolProvider;
import org.openide.util.lookup.ServiceProvider;

/**
 * The Java tools on the MCP endpoint of NetBeans' ACP plugin, so that the agents in the IDE's chat
 * use the same index and refactorings as an agent in a terminal. The plugin discovers this provider
 * in the lookup and lists the tools next to its own.
 * <p>
 * Each call names its client ({@link McpCallContext}). The tools work on the projects open in the IDE
 * in the session's folder, or containing it: relative paths resolve against that folder, and writes
 * stay inside it plus the session's additional folders. Without a folder they work on all open
 * projects, where a relative path must resolve to a single file. Descriptions name only the tools the
 * client is offered.
 * <p>
 * A refactoring that would write outside these bounds changes nothing. Unlike a terminal client, an
 * ACP session has no way to ask its user about such a change, so the {@code allow_outside} argument
 * is left out of the schemas and dropped from a call's arguments.
 */
@ServiceProvider(service = McpToolProvider.class)
public final class DukehoffToolProvider implements McpToolProvider {

    /** The argument a terminal client passes after asking its user; not offered here. */
    private static final String ALLOW_OUTSIDE = "allow_outside";

    @Override
    public List<McpToolDefinition> getTools(McpCallContext context) {
        Map<String, Tool> tools = tools(context);
        return ToolCall.describing(offered(context, tools), () -> {
            List<McpToolDefinition> definitions = new ArrayList<>(tools.size());
            for (Tool tool : tools.values()) {
                definitions.add(new McpToolDefinition(tool.name(), tool.description(), withoutAllowOutside(tool)));
            }
            return definitions;
        });
    }

    @Override
    public Map<String, Object> executeTool(String name, Map<String, Object> arguments, McpCallContext context)
            throws Exception {
        Map<String, Tool> tools = tools(context);
        Tool tool = tools.get(name);
        if (tool == null) {
            throw new IllegalArgumentException("Unknown tool: " + name);
        }
        Map<String, Object> args = new LinkedHashMap<>(arguments);
        args.remove(ALLOW_OUTSIDE);
        List<String> allowWrites = context.allowedWrites().stream().map(Path::toString).toList();
        Tool.Result result;
        try {
            result = ToolCall.in(offered(context, tools), allowWrites, () -> tool.call(args));
        } catch (AmbiguousPathException ex) {
            result = Tool.Result.error(ex.getMessage());
        }
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("status", result.error() ? "error" : "ok");
        // the endpoint sends the text key as the call's content and reads the status as isError
        answer.put("text", result.text());
        return answer;
    }

    /** The tools for the context's folder by name, in the order they are offered. */
    private static Map<String, Tool> tools(McpCallContext context) {
        Path workspace = context.workspace();
        Map<String, Tool> byName = new LinkedHashMap<>();
        for (Tool tool : Tools.forWorkspace(workspace == null ? null : workspace.toFile())) {
            byName.put(tool.name(), tool);
        }
        return byName;
    }

    /** The tools the client sees: all of them for a listing that is not for a client. */
    private static Set<String> offered(McpCallContext context, Map<String, Tool> tools) {
        return context.offeredTools().isEmpty() ? new LinkedHashSet<>(tools.keySet()) : context.offeredTools();
    }

    /** The tool's schema without {@value #ALLOW_OUTSIDE}, which this provider does not accept. */
    private static Map<String, Object> withoutAllowOutside(Tool tool) {
        Map<String, Object> schema = tool.inputSchema();
        if (!(schema.get("properties") instanceof Map<?, ?> properties) || !properties.containsKey(ALLOW_OUTSIDE)) {
            return schema;
        }
        Map<Object, Object> offered = new LinkedHashMap<>(properties);
        offered.remove(ALLOW_OUTSIDE);
        Map<String, Object> without = new LinkedHashMap<>(schema);
        without.put("properties", offered);
        return without;
    }
}
