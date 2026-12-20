// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LicenceTextTest {
    @Test fun `lines that were cut for width are joined into one`() {
        assertEquals(
            "Permission is hereby granted, free of charge, to any person obtaining a copy of this software",
            unwrapped("Permission is hereby granted, free of charge, to any person obtaining a copy\nof this software"),
        )
    }

    @Test fun `a heading of short lines keeps its lines`() {
        assertEquals(
            "GNU GENERAL PUBLIC LICENSE\nVersion 3, 29 June 2007",
            unwrapped("                    GNU GENERAL PUBLIC LICENSE\n                       Version 3, 29 June 2007"),
        )
    }

    @Test fun `every point of a list starts a line of its own`() {
        assertEquals(
            "* Redistributions of source code must retain the above copyright notice.\n" +
                "* Redistributions in binary form must reproduce the above copyright notice.",
            unwrapped(
                "    * Redistributions of source code must retain the above copyright\nnotice.\n" +
                    "    * Redistributions in binary form must reproduce the above\ncopyright notice."
            ),
        )
        assertEquals(
            "a) The work must carry prominent notices stating that you modified it.\nb) The work must carry prominent notices too.",
            unwrapped(
                "    a) The work must carry prominent notices stating that you modified\n    it.\n" +
                    "    b) The work must carry prominent notices too."
            ),
        )
    }

    @Test fun `a blank line still parts two paragraphs`() {
        assertEquals(listOf("MIT License", "Copyright (c) Microsoft Corporation"), licenceParagraphs("MIT License\n\nCopyright (c) Microsoft Corporation\n"))
        assertEquals(listOf("One", "Two"), licenceParagraphs("One\r\n   \r\n\r\nTwo"))
    }

    @Test fun `not a word of any text that comes with the app is lost, added or moved`() {
        val texts = File("src/main/assets/licenses").listFiles().orEmpty()
        assertTrue("the texts are where the test looks for them", texts.size >= 5)
        fun words(text: String) = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        texts.forEach { assertEquals(it.name, words(it.readText()), words(licenceParagraphs(it.readText()).joinToString("\n\n"))) }
    }
}
