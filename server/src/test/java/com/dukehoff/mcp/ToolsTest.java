/*
 * Copyright 2026 Dukehoff GmbH
 * SPDX-License-Identifier: Apache-2.0
 */
package com.dukehoff.mcp;

import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;

import java.io.File;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ToolsTest {

    @Rule
    public final TemporaryFolder temporary = new TemporaryFolder();

    /** One client calls many times: its folder's tools are built once. */
    @Test
    public void theSameFolderGetsTheSameTools() throws Exception {
        File folder = temporary.newFolder("session");
        List<Tool> tools = Tools.forWorkspace(folder);
        assertSame(tools, Tools.forWorkspace(folder));
        assertSame(tools, Tools.forWorkspace(new File(folder, "sub/..")));
        assertSame("the IDE server shares them", tools, IdeServer.toolsFor(folder.getPath()));
    }

    @Test
    public void differentFoldersDoNotShareTools() throws Exception {
        List<Tool> first = Tools.forWorkspace(temporary.newFolder("first"));
        List<Tool> second = Tools.forWorkspace(temporary.newFolder("second"));
        assertNotSame(first, second);
        assertNotSame(first, Tools.forWorkspace(null));
    }

    /** Without a folder a relative path must name one file; the IDE server's clients keep the first match. */
    @Test
    public void allOpenProjectsAreStricterThanTheIdeServer() {
        assertSame(Tools.forWorkspace(null), Tools.forWorkspace(null));
        assertNotSame(Tools.forWorkspace(null), IdeServer.toolsFor(null));
    }

    @Test
    public void aMissingFolderIsRefused() {
        try {
            Tools.forWorkspace(new File(temporary.getRoot(), "missing"));
            fail("a missing folder should be refused");
        } catch (IllegalArgumentException expected) {
        }
    }
}
