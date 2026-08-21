// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm

import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Test

class MarkdownRenderingTest {
    @Test
    fun `markdownToHtml renders bold, italic, and inline code`() {
        val result = markdownToHtml("This is **bold**, *italic*, and `code`.")

        assertThat(result, containsString("<strong>bold</strong>"))
        assertThat(result, containsString("<em>italic</em>"))
        assertThat(result, containsString("<code>code</code>"))
    }

    @Test
    fun `markdownToHtml renders a heading`() {
        val result = markdownToHtml("### Section title")

        assertThat(result, containsString("<h3>Section title</h3>"))
    }

    @Test
    fun `markdownToHtml renders a bullet list`() {
        val result = markdownToHtml("- first\n- second")

        assertThat(result, containsString("<ul>"))
        assertThat(result, containsString("<li>first</li>"))
        assertThat(result, containsString("<li>second</li>"))
    }

    @Test
    fun `markdownToHtml renders an ordered list`() {
        val result = markdownToHtml("1. first\n2. second")

        assertThat(result, containsString("<ol>"))
        assertThat(result, containsString("<li>first</li>"))
        assertThat(result, containsString("<li>second</li>"))
    }

    @Test
    fun `markdownToHtml escapes raw HTML in the source instead of rendering it`() {
        val result = markdownToHtml("<script>alert(1)</script>")

        assertThat(result, not(containsString("<script>")))
        assertThat(result, containsString("&lt;script&gt;"))
    }

    @Test
    fun `markdownToHtml does not treat asterisks inside bold as italic`() {
        val result = markdownToHtml("**bold** and *italic*")

        assertThat(result, containsString("<strong>bold</strong>"))
        assertThat(result, containsString("<em>italic</em>"))
        assertThat(result, not(containsString("<em>bold</em>")))
    }
}
