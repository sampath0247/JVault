package com.jvault.objects;

import com.jvault.BaseJVaultTest;
import com.jvault.commands.InitCommand;
import com.jvault.repository.Repository;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TreeTest extends BaseJVaultTest {

    @Test
    void testDeterministicTreeBuildAndInvalidEntryNames() throws Exception {
        new InitCommand().execute();
        ObjectStore store = new ObjectStore(Repository.current());

        String b1 = "1".repeat(64);
        String b2 = "2".repeat(64);

        String treeA = Tree.buildFromIndex(Map.of("b.txt", b2, "dir/a.txt", b1), store);
        String treeB = Tree.buildFromIndex(Map.of("dir/a.txt", b1, "b.txt", b2), store);
        assertEquals(treeA, treeB);

        Tree root = store.readTree(treeA);
        assertEquals(2, root.getEntries().size());
        assertEquals("b.txt", root.getEntries().get(0).getName());
        assertEquals("dir", root.getEntries().get(1).getName());

        // Reject ".", "..", and path separators in TreeEntry
        assertThrows(IllegalArgumentException.class, () -> new TreeEntry(TreeEntry.Type.BLOB, ".", b1));
        assertThrows(IllegalArgumentException.class, () -> new TreeEntry(TreeEntry.Type.BLOB, "..", b1));
        assertThrows(IllegalArgumentException.class, () -> new TreeEntry(TreeEntry.Type.BLOB, "../escape", b1));
    }
}