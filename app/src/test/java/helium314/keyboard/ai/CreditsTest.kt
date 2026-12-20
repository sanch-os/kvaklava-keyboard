// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

/** The licences screen promises the full texts. They have to be in the app, and be the right ones. */
@RunWith(RobolectricTestRunner::class)
class CreditsTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    private fun bundled(path: String) = context.assets.open(path).bufferedReader().use { it.readText() }

    private fun inRepository(name: String): String =
        generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, name) }.first { it.isFile }.readText()

    private fun String.plain() = replace("\r\n", "\n").trim()

    @Test fun `the full text of every licence on the list comes with the app`() {
        val named = CREDITS.flatMap { group -> group.credits.flatMap { it.licences.toList() } }.toSet() + Licence.GPL_3
        named.forEach { assertTrue(it.title, bundled(it.asset).length > 500) }
    }

    @Test fun `the two long texts are the ones kept in the repository`() {
        assertEquals(inRepository("LICENSE"), bundled(Licence.GPL_3.asset))
        assertEquals(inRepository("LICENSE-Apache-2.0"), bundled(Licence.APACHE_2.asset))
    }

    @Test fun `each text is the licence it is filed under, with the name of who holds the rights`() {
        assertTrue(bundled(Licence.GPL_3.asset).contains("GNU GENERAL PUBLIC LICENSE\n                       Version 3, 29 June 2007"))
        assertTrue(bundled(Licence.APACHE_2.asset).contains("Apache License\n                           Version 2.0, January 2004"))
        bundled(Licence.MIT_ONNX_RUNTIME.asset).let {
            assertTrue(it.startsWith("MIT License\n\nCopyright (c) Microsoft Corporation\n"))
            assertTrue(it.contains("The above copyright notice and this permission notice shall be included in all"))
        }
        bundled(Licence.BSD_PROTOBUF.asset).let {
            assertTrue(it.startsWith("Copyright 2008 Google Inc.  All rights reserved.\n"))
            assertTrue(it.contains("Neither the name of Google Inc. nor the names of its"))
        }
    }

    @Test fun `what the Apache libraries ask to be shown with them is shown`() {
        val shown = bundled(NOTICES_ASSET).plain()
        val asked = ClassLoader.getSystemClassLoader().getResources("META-INF/NOTICE.txt").toList()
        listOf("commons-compress", "commons-io", "commons-codec", "commons-lang3").forEach { library ->
            val notice = asked.single { "/$library-" in it.toString() }.readText().plain()
            assertTrue("$library asks for:\n$notice", notice in shown)
        }
    }

    @Test fun `every piece of work is credited once, to someone`() {
        val credits = CREDITS.flatMap { it.credits }
        assertEquals(credits.map { it.name }.distinct(), credits.map { it.name })
        credits.forEach { assertTrue(it.name, it.by.isNotBlank()) }
    }
}
