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

import com.dukehoff.mcp.ToolCall;
import com.dukehoff.mcp.Workspace;
import com.dukehoff.mcp.WriteBoundary;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.netbeans.api.project.Project;
import org.netbeans.api.project.ui.OpenProjects;
import org.netbeans.modules.acp.mcp.spi.McpCallContext;
import org.netbeans.modules.acp.mcp.spi.McpToolProvider.McpToolDefinition;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;

public class DukehoffToolProviderTest {

    private static final McpCallContext OPEN_PROJECTS = McpCallContext.OPEN_PROJECTS;
    private static final String RELATIVE = "src/main/java/Example.java";
    private static final String CONTENTS = "class Example { int value() { return 1; } }\n";

    @Rule
    public final TemporaryFolder temporary = new TemporaryFolder();

    private final DukehoffToolProvider provider = new DukehoffToolProvider();

    @Test
    public void offersTheJavaToolsUnderTheirOwnNames() {
        List<String> names = provider.getTools(OPEN_PROJECTS).stream().map(McpToolDefinition::name).toList();
        assertTrue(names.toString(), names.containsAll(List.of("find_usages", "rename", "outline", "diagnostics")));
        // none of the names the ACP plugin's own providers use
        assertFalse(names.toString(), names.contains("rename_symbol"));
        assertFalse(names.toString(), names.contains("find_symbol_usages"));
    }

    /** The registry tells the providers' tools apart by the names of the IDE's own listing. */
    @Test
    public void theNamesDoNotDependOnTheClient() throws Exception {
        Path folder = temporary.newFolder("session").toPath();
        McpCallContext session = new McpCallContext(folder, List.of(), Set.of("rename"));
        assertEquals(names(OPEN_PROJECTS), names(session));
    }

    @Test
    public void everyToolHasADescriptionAndAnObjectSchema() {
        for (McpToolDefinition tool : provider.getTools(OPEN_PROJECTS)) {
            assertNotNull(tool.name(), tool.description());
            assertFalse(tool.name(), tool.description().isBlank());
            assertTrue(tool.name(), tool.inputSchema().get("properties") instanceof Map);
        }
    }

    /**
     * An ACP session has no way to ask the user about writes outside its folders: no listing offers
     * allow_outside, whatever folders the session has.
     */
    @Test
    public void noToolTakesAllowOutside() throws Exception {
        Path folder = temporary.newFolder("session").toPath();
        Path further = temporary.newFolder("further").toPath();
        McpCallContext session = new McpCallContext(folder, List.of(further), Set.of("rename"));
        for (McpCallContext context : List.of(OPEN_PROJECTS, session)) {
            assertTrue(names(context).contains("rename"));
            for (McpToolDefinition tool : provider.getTools(context)) {
                assertFalse(tool.name(), properties(tool).containsKey("allow_outside"));
            }
        }
    }

    @Test
    public void descriptionsNameOnlyTheOfferedTools() {
        McpCallContext client = new McpCallContext(null, List.of(), Set.of("outline", "find_usages"));
        String outline = description(client, "outline");
        assertTrue(outline, outline.contains("find_usages"));
        assertFalse(outline, outline.contains("find_implementations"));
    }

    /** The IDE's own listing is for no client: it describes the tools as if every tool were offered. */
    @Test
    public void theIdesListingNamesAllTools() {
        String outline = description(OPEN_PROJECTS, "outline");
        assertTrue(outline, outline.contains("find_usages"));
        assertTrue(outline, outline.contains("find_implementations"));
    }

    @Test
    public void anUnknownToolIsABadRequest() throws Exception {
        try {
            provider.executeTool("no_such_tool", Map.of(), OPEN_PROJECTS);
            fail("an unknown tool should be refused");
        } catch (IllegalArgumentException ex) {
            assertTrue(ex.getMessage(), ex.getMessage().contains("no_such_tool"));
        }
    }

    @Test
    public void scopedRewriteRequiresAnAbsolutePathWhenTwoProjectsMatch() throws Exception {
        Path first = projectFolder("first");
        Path second = projectFolder("second");
        Project[] projects = {project(first), project(second)};
        OpenProjects open = OpenProjects.getDefault();
        open.open(projects, false);
        try {
            Map<String, Object> result = provider.executeTool("apply_rule", Map.of(
                    "rule", "1 => 2 ;;", "paths", List.of(RELATIVE)), OPEN_PROJECTS);
            assertEquals(result.toString(), "error", result.get("status"));
            String message = (String) result.get("text");
            assertTrue(message, message.contains("Use an absolute path"));
            assertTrue(message, message.contains(normalized(first.resolve(RELATIVE))));
            assertTrue(message, message.contains(normalized(second.resolve(RELATIVE))));
            assertEquals(CONTENTS, Files.readString(first.resolve(RELATIVE)));
            assertEquals(CONTENTS, Files.readString(second.resolve(RELATIVE)));
        } finally {
            open.close(projects);
        }
    }

    /** The session's folder picks the file a relative path names. */
    @Test
    public void aRelativePathResolvesAgainstTheSessionsFolder() throws Exception {
        Path first = projectFolder("first");
        Path second = projectFolder("second");
        // not Java: outline stops at the file it found, before any compilation
        String notes = "notes.txt";
        Files.writeString(first.resolve(notes), "first\n");
        Files.writeString(second.resolve(notes), "second\n");
        Project[] projects = {project(first), project(second)};
        OpenProjects open = OpenProjects.getDefault();
        open.open(projects, false);
        try {
            Map<String, Object> ambiguous = provider.executeTool("outline", Map.of("file", notes), OPEN_PROJECTS);
            assertTrue(ambiguous.toString(), String.valueOf(ambiguous.get("text")).contains("Use an absolute path"));

            McpCallContext session = new McpCallContext(first, List.of(), Set.of());
            Map<String, Object> result = provider.executeTool("outline", Map.of("file", notes), session);
            assertEquals(result.toString(), "Not a Java source file: " + notes, result.get("text"));
        } finally {
            open.close(projects);
        }
    }

    /**
     * Writes stay in the session's folder plus its additional folders. A refactoring across two projects
     * needs the Java index, so this checks the bounds the refactorings apply to the files they would change.
     */
    @Test
    public void writesStayInTheSessionsFoldersUnlessItAllowsMore() throws Exception {
        Path first = projectFolder("first");
        Path second = projectFolder("second");
        File other = second.resolve(RELATIVE).toFile();
        Workspace workspace = Workspace.ofOpenProjects(first.toFile());
        List<String> allowed = List.of(second.toString());
        assertEquals(List.of(other), WriteBoundary.outside(List.of(other), workspace.writableRoots(List.of())));
        assertEquals(List.of(), ToolCall.in(Set.of(), allowed,
                () -> WriteBoundary.outside(List.of(other), workspace.writableRoots(List.of()))));
    }

    private List<String> names(McpCallContext context) {
        return provider.getTools(context).stream().map(McpToolDefinition::name).toList();
    }

    private String description(McpCallContext context, String name) {
        return provider.getTools(context).stream().filter(t -> t.name().equals(name))
                .map(McpToolDefinition::description).findFirst().orElseThrow();
    }

    private static Map<?, ?> properties(McpToolDefinition tool) {
        return (Map<?, ?>) tool.inputSchema().get("properties");
    }

    /** A project folder with {@value #RELATIVE}. */
    private Path projectFolder(String name) throws Exception {
        Path folder = temporary.newFolder(name).toPath();
        Path file = folder.resolve(RELATIVE);
        Files.createDirectories(file.getParent());
        Files.writeString(file, CONTENTS);
        return folder;
    }

    private static String normalized(Path path) {
        return FileUtil.normalizeFile(path.toFile()).getPath();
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
