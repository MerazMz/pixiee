package me.meraz.pixiee.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumNameTest {
    @Test
    fun `names are a single visible directory and never a path`() {
        listOf("", " ", ".", "..", ".hidden", "A/B", "A\\B", "../Camera", "a\nb", "a.", "a\u0000b").forEach {
            assertFalse(it, validAlbumName(it))
        }
        assertTrue(validAlbumName("Summer 2026"))
        assertTrue(validAlbumName("旅行 📷"))
    }
}
