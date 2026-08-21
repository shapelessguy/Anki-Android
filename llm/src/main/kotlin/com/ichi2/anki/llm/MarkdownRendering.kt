// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm

import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer

private val markdownParser: Parser = Parser.builder().build()

// escapeHtml(true): raw HTML appearing in the LLM's reply is escaped rather than passed through
// as-is, since the result is assigned to a WebView element's innerHTML in the Reviewer.
private val htmlRenderer: HtmlRenderer = HtmlRenderer.builder().escapeHtml(true).build()

/**
 * Markdown -> HTML conversion for LLM replies injected into the Reviewer's WebView (Hint, More
 * info) -- otherwise they'd show up as literal text with the raw markdown syntax still in it.
 * Backed by commonmark-java (a spec-compliant CommonMark parser + HTML renderer), not a hand-
 * rolled regex pass, so headings, nested emphasis, links, code blocks, etc. all render correctly
 * instead of only whatever subset a bespoke parser happened to cover.
 */
fun markdownToHtml(markdown: String): String = htmlRenderer.render(markdownParser.parse(markdown)).trim()
