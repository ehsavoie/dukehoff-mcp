/*
 * Copyright 2026 Dukehoff GmbH
 * SPDX-License-Identifier: Apache-2.0
 */
package com.dukehoff.mcp.acp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.netbeans.api.project.Project;
import org.netbeans.api.project.ui.OpenProjects;
import org.netbeans.modules.acp.mcp.spi.McpToolProvider.McpToolDefinition;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;

public class DukehoffToolProviderTest {

    @Rule
    public final TemporaryFolder temporary = new TemporaryFolder();

    private final DukehoffToolProvider provider = new DukehoffToolProvider();

    @Test
    public void offersTheJavaToolsUnderTheirOwnNames() {
        List<String> names = provider.getTools().stream().map(McpToolDefinition::name).toList();
        assertTrue(names.toString(), names.containsAll(List.of("find_usages", "rename", "outline", "diagnostics")));
        // none of the names the ACP plugin's own providers use
        assertFalse(names.toString(), names.contains("rename_symbol"));
        assertFalse(names.toString(), names.contains("find_symbol_usages"));
    }

    @Test
    public void everyToolHasADescriptionAndAnObjectSchema() {
        for (McpToolDefinition tool : provider.getTools()) {
            assertNotNull(tool.name(), tool.description());
            assertFalse(tool.name(), tool.description().isBlank());
            assertTrue(tool.name(), tool.inputSchema().get("properties") instanceof Map);
        }
    }

    /** A session has no way to ask the user about writes outside the open projects. */
    @Test
    public void noToolTakesAllowOutside() {
        for (McpToolDefinition tool : provider.getTools()) {
            Map<?, ?> properties = (Map<?, ?>) tool.inputSchema().get("properties");
            assertFalse(tool.name(), properties.containsKey("allow_outside"));
            // the tool's own schema is left untouched for the other clients
        }
        assertTrue(provider.getTools().stream().anyMatch(t -> t.name().equals("rename")));
    }

    @Test
    public void anUnknownToolIsABadRequest() throws Exception {
        try {
            provider.executeTool("no_such_tool", Map.of());
            fail("an unknown tool should be refused");
        } catch (IllegalArgumentException ex) {
            assertTrue(ex.getMessage(), ex.getMessage().contains("no_such_tool"));
        }
    }

    @Test
    public void scopedRewriteRequiresAnAbsolutePathWhenTwoProjectsMatch() throws Exception {
        Path first = temporary.newFolder("first").toPath();
        Path second = temporary.newFolder("second").toPath();
        String relative = "src/main/java/Example.java";
        Path firstFile = first.resolve(relative);
        Path secondFile = second.resolve(relative);
        Files.createDirectories(firstFile.getParent());
        Files.createDirectories(secondFile.getParent());
        String contents = "class Example { int value() { return 1; } }\n";
        Files.writeString(firstFile, contents);
        Files.writeString(secondFile, contents);
        Project[] projects = {project(first), project(second)};
        OpenProjects open = OpenProjects.getDefault();
        open.open(projects, false);
        try {
            Map<String, Object> result = provider.executeTool("apply_rule", Map.of(
                    "rule", "1 => 2 ;;", "paths", List.of(relative)));
            assertEquals(result.toString(), "error", result.get("status"));
            String message = (String) result.get("text");
            assertTrue(message, message.contains("Use an absolute path"));
            assertTrue(message, message.contains(FileUtil.normalizeFile(firstFile.toFile()).getPath()));
            assertTrue(message, message.contains(FileUtil.normalizeFile(secondFile.toFile()).getPath()));
            assertEquals(contents, Files.readString(firstFile));
            assertEquals(contents, Files.readString(secondFile));
        } finally {
            open.close(projects);
        }
    }

    private static Project project(Path directory) {
        FileObject folder = FileUtil.toFileObject(directory);
        assertNotNull(directory.toString(), folder);
        return new Project() {
            @Override
            public FileObject getProjectDirectory() {
                return folder;
            }

            @Override
            public Lookup getLookup() {
                return Lookup.EMPTY;
            }
        };
    }
}
