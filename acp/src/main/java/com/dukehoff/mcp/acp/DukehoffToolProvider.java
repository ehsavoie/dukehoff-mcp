/*
 * Copyright 2026 Dukehoff GmbH
 * SPDX-License-Identifier: Apache-2.0
 */
package com.dukehoff.mcp.acp;

import com.dukehoff.mcp.Tool;
import com.dukehoff.mcp.ToolCall;
import com.dukehoff.mcp.Tools;
import com.dukehoff.mcp.Workspace.AmbiguousPathException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.netbeans.modules.acp.mcp.spi.McpToolProvider;
import org.openide.util.lookup.ServiceProvider;

/**
 * The Java tools on the MCP endpoint of NetBeans' ACP plugin, so that the agents in the IDE's chat
 * use the same index and refactorings as an agent in a terminal. The tools work on the projects open
 * in the IDE; the plugin discovers this provider in the lookup and lists them next to its own.
 * The ACP SPI supplies no session directory, so a relative path must resolve to a single file
 * across the open projects.
 * <p>
 * Writes stay inside the open projects: unlike a terminal client, an ACP session has no way to ask
 * the user about a refactoring that would reach outside them, so the {@code allow_outside} argument
 * is left out of the schemas and dropped from a call's arguments.
 */
@ServiceProvider(service = McpToolProvider.class)
public final class DukehoffToolProvider implements McpToolProvider {

    /** The argument a terminal client passes after asking the user; not offered here. */
    private static final String ALLOW_OUTSIDE = "allow_outside";

    /** Built on the first use: the tools reach into the Java infrastructure. */
    private volatile Map<String, Tool> tools;

    @Override
    public List<McpToolDefinition> getTools() {
        Map<String, Tool> all = tools();
        return ToolCall.describing(all.keySet(), () -> {
            List<McpToolDefinition> definitions = new ArrayList<>(all.size());
            for (Tool tool : all.values()) {
                definitions.add(new McpToolDefinition(tool.name(), tool.description(), schema(tool)));
            }
            return definitions;
        });
    }

    @Override
    public Map<String, Object> executeTool(String name, Map<String, Object> arguments) throws Exception {
        Map<String, Tool> all = tools();
        Tool tool = all.get(name);
        if (tool == null) {
            throw new IllegalArgumentException("Unknown tool: " + name);
        }
        Map<String, Object> args = new LinkedHashMap<>(arguments);
        args.remove(ALLOW_OUTSIDE);
        // an empty registered allowlist: writes are bounded by the open projects
        Tool.Result result;
        try {
            result = ToolCall.in(all.keySet(), List.of(), () -> tool.call(args));
        } catch (AmbiguousPathException ex) {
            result = Tool.Result.error(ex.getMessage());
        }
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("status", result.error() ? "error" : "ok");
        // the endpoint sends the text key as the call's content and reads the status as isError
        answer.put("text", result.text());
        return answer;
    }

    /** The tools by name, in the order they are offered. */
    private Map<String, Tool> tools() {
        Map<String, Tool> built = tools;
        if (built == null) {
            synchronized (this) {
                if (tools == null) {
                    Map<String, Tool> byName = new LinkedHashMap<>();
                    for (Tool tool : Tools.ofOpenProjects()) {
                        byName.put(tool.name(), tool);
                    }
                    tools = byName;
                }
                built = tools;
            }
        }
        return built;
    }

    /** The tool's schema without {@value #ALLOW_OUTSIDE}, which this provider does not accept. */
    private static Map<String, Object> schema(Tool tool) {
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
