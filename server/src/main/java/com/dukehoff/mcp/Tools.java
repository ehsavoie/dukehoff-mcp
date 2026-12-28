/*
 * Copyright 2026 Dukehoff GmbH
 * SPDX-License-Identifier: Apache-2.0
 */
package com.dukehoff.mcp;

import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.openide.filesystems.FileUtil;

/**
 * The Java tools, for a module that offers them inside an IDE instead of over this server's own
 * protocol: the NetBeans module com.dukehoff.mcp.acp publishes them to the agents of the IDE's ACP
 * plugin, which runs its own MCP endpoint and discovers tool providers in the lookup.
 * <p>
 * A caller that is not {@link McpServer} owns what the protocol otherwise does: it sets the context
 * of each call ({@link ToolCall}) and translates {@link Tool.Result} into its own answer.
 */
public final class Tools {

    /** Built once per workspace: building the tools is not free, and one client calls many times. */
    private static final Map<Key, List<Tool>> WORKSPACES = new ConcurrentHashMap<>();

    private Tools() {
    }

    /**
     * The tools working on the projects open in the IDE in {@code folder}, or containing it
     * ({@link Workspace#ofOpenProjects(File)}): relative paths resolve against the folder, and writes
     * stay inside it plus the folders {@link ToolCall#in} allows. Without a folder, all open projects,
     * where a relative path must resolve to a single file across them. Nothing is opened or primed,
     * and each call sees the projects open at that moment. The tools are stateless and may be kept and
     * called from several threads; the same folder gets the same tools.
     *
     * @param folder the client's folder, or {@code null} for all open projects
     * @throws IllegalArgumentException if the folder is not an existing folder
     */
    public static List<Tool> forWorkspace(File folder) {
        return forWorkspace(folder, true);
    }

    /**
     * {@link #forWorkspace(File)}, shared with {@link IdeServer}, whose clients without a folder keep the
     * first open project a relative path matches.
     */
    static List<Tool> forWorkspace(File folder, boolean rejectAmbiguousPaths) {
        File dir = folder == null ? null : FileUtil.normalizeFile(folder);
        if (dir != null && !dir.isDirectory()) {
            throw new IllegalArgumentException("not a folder: " + folder);
        }
        // a relative path resolves against a folder, so the choice matters only without one
        Key key = new Key(dir, dir == null && rejectAmbiguousPaths);
        return WORKSPACES.computeIfAbsent(key,
                k -> McpArgsProcessor.tools(Workspace.ofOpenProjects(k.folder(), k.rejectAmbiguousPaths())));
    }

    private record Key(File folder, boolean rejectAmbiguousPaths) {
    }
}
