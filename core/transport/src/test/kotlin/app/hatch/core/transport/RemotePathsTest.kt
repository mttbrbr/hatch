package app.hatch.core.transport

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RemotePathsTest {
    @Test fun join() {
        assertEquals("/home/u/a.txt", RemotePaths.join("/home/u", "a.txt"))
        assertEquals("/a", RemotePaths.join("/", "a"))
    }

    @Test fun rejectsTraversalAndSeparators() {
        listOf("", ".", "..", "a/b", "../etc", "a\u0000b", "line\nbreak").forEach {
            assertFalse(RemotePaths.isValidName(it), it)
            assertThrows(IllegalArgumentException::class.java) { RemotePaths.join("/x", it) }
        }
        assertTrue(RemotePaths.isValidName(".bashrc"))
    }

    @Test fun parent() {
        assertEquals("/home", RemotePaths.parent("/home/u"))
        assertEquals("/", RemotePaths.parent("/home"))
        assertEquals("/", RemotePaths.parent("/"))
        assertEquals("/a", RemotePaths.parent("/a/b/"))
    }

    @Test fun localNameIsSafe() {
        assertEquals("passwd", RemotePaths.localName("../../passwd".substringAfterLast('/')))
        assertEquals("evil", RemotePaths.localName("..evil"))
        assertEquals("ab", RemotePaths.localName("a/b"))
        assertEquals("file", RemotePaths.localName("..."))
        assertEquals("x.txt", RemotePaths.localName("x\u0000.txt"))
    }
}
