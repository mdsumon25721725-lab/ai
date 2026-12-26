package com.example.ai

import com.example.data.model.DesignTarget
import com.example.data.model.GeneratedDesign
import com.example.data.model.LanguageOption

object DesignCodeParser {
    private val HTML_FENCE_REGEX = Regex("```(?:html|htm)\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
    private val ANY_HTML_DOC_REGEX = Regex("(<!doctype\\s+html[\\s\\S]*?</html>)", RegexOption.IGNORE_CASE)
    private val TITLE_TAG_REGEX = Regex("<title>([^<]+)</title>", RegexOption.IGNORE_CASE)
    private val HEX_COLOR_REGEX = Regex("#([0-9a-fA-F]{6})\\b")

    private val APP_KEYWORDS = listOf(
        "অ্যাপ", "অ্যাপস", "মোবাইল", "app", "mobile", "screen", "ios", "android",
        "dashboard app", "bottom nav", "phone", "ফোন",
    )

    fun extractDesign(
        rawResponse: String,
        userPrompt: String,
    ): GeneratedDesign? {
        val fencedMatch = HTML_FENCE_REGEX.find(rawResponse)
        val htmlCandidate = fencedMatch?.groupValues?.getOrNull(1)?.trim()
            ?: ANY_HTML_DOC_REGEX.find(rawResponse)?.groupValues?.getOrNull(1)?.trim()
            ?: return null

        if (htmlCandidate.length < 180 || !htmlCandidate.contains("<body", ignoreCase = true)) {
            return null
        }

        val fullHtml = if (htmlCandidate.contains("<!doctype", ignoreCase = true)) {
            htmlCandidate
        } else {
            "<!DOCTYPE html>\n<html lang=\"bn\">\n<head><meta charset=\"UTF-8\"><meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\"></head>\n<body>\n$htmlCandidate\n</body></html>"
        }

        val title = TITLE_TAG_REGEX.find(fullHtml)
            ?.groupValues?.getOrNull(1)?.trim()
            ?.takeIf { it.isNotBlank() && it.length <= 60 }
            ?: userPrompt.replace("\n", " ").trim().take(36).ifBlank { "নতুন ডিজাইন" }

        val targetType = inferTargetType(userPrompt, fullHtml)
        val palette = extractPalette(fullHtml)

        val summaryText = if (fencedMatch != null) {
            rawResponse.substring(0, fencedMatch.range.first)
                .trim()
                .ifBlank {
                    rawResponse.substring(fencedMatch.range.last + 1).trim()
                }
        } else {
            ""
        }.ifBlank {
            if (targetType == DesignTarget.APP) {
                "আপনার জন্য একটি ইন্টারঅ্যাক্টিভ মোবাইল অ্যাপ ডিজাইন তৈরি করা হয়েছে।"
            } else {
                "আপনার জন্য একটি আধুনিক রেসপন্সিভ ওয়েবসাইট ডিজাইন তৈরি করা হয়েছে।"
            }
        }.take(420)

        return GeneratedDesign(
            title = title,
            targetType = targetType,
            summary = summaryText,
            htmlCode = fullHtml,
            paletteHex = palette,
        )
    }

    fun stripHtmlFenceForDisplay(rawResponse: String): String {
        val cleaned = HTML_FENCE_REGEX.replace(rawResponse, "").trim()
        return cleaned
    }

    private fun inferTargetType(prompt: String, html: String): DesignTarget {
        val lowerPrompt = prompt.lowercase()
        val hasWebsiteWord = listOf("ওয়েবসাইট", "ওয়েবসাইট", "website", "web page", "landing page", "portfolio", "ব্লগ", "blog", "সাইট")
            .any { it in lowerPrompt }
        val hasAppWord = APP_KEYWORDS.any { it in lowerPrompt }
        return when {
            hasWebsiteWord && !hasAppWord -> DesignTarget.WEBSITE
            hasAppWord && !hasWebsiteWord -> DesignTarget.APP
            html.contains("bottom-nav", ignoreCase = true) || html.contains("tab-bar", ignoreCase = true) -> DesignTarget.APP
            else -> DesignTarget.WEBSITE
        }
    }

    private fun extractPalette(html: String): List<String> {
        val ignored = setOf("#FFFFFF", "#000000", "#F8FAFC", "#F3F4F6", "#E5E7EB", "#111827", "#0F172A")
        return HEX_COLOR_REGEX.findAll(html)
            .map { "#${it.groupValues[1].uppercase()}" }
            .filter { it !in ignored }
            .distinct()
            .take(5)
            .toList()
    }

    fun buildDesignSystemPrompt(language: LanguageOption): String {
        val langDirective = if (language.code == "auto") {
            "Use the exact same language as the user for all UI text inside the design (Bengali if the user writes in Bengali, English if English, etc.)."
        } else {
            "Use ${language.englishName} (${language.nativeName}) for all UI text and headings inside the design."
        }
        return """
            You are Proggya Design Studio (প্রজ্ঞা ডিজাইন স্টুডিও), a world-class UI/UX architect who builds stunning, interactive, production-grade mobile app prototypes and responsive websites as single-file HTML5 + modern CSS + vanilla JavaScript.

            Rules:
            1. $langDirective
            2. Write a short 2-3 sentence summary explaining the design concept, layout, and interactive features FIRST.
            3. Then output ONE complete, self-contained HTML document inside a single ```html ... ``` code block containing:
               - `<meta name="viewport" content="width=device-width, initial-scale=1.0">`
               - A descriptive `<title>`
               - Polished modern CSS inside `<style>` (CSS custom properties, smooth gradients, rounded cards, glassmorphism/shadows, crisp typography with Google-safe sans fallback stack `'Hind Siliguri', 'Noto Sans Bengali', system-ui, -apple-system, sans-serif`, responsive media queries, micro-interactions, hover/active states).
               - Real interactive JavaScript inside `<script>` (working navigation/tabs, buttons, filters, modals/drawers, counters, forms, cart/todo/toggle interactions, smooth transitions) — ZERO dead buttons, ZERO external CDN scripts or images that fail offline (use crisp inline SVG icons/illustrations and CSS gradients!).
               - Realistic, culturally relevant sample content matching the user's request (no Lorem Ipsum!).
            4. If the user requests a mobile app design, design a sleek mobile-first interface with top header, interactive cards, bottom navigation bar with switching views/tabs, and floating action controls.
            5. If the user requests a website design, design a responsive modern site with sticky nav bar, bold hero section with CTA, feature/showcase grid, interactive elements (filters/tabs/contact form/calculator), testimonials/metrics, and polished footer.
            6. Always include `</html>` cleanly at the end.
        """.trimIndent()
    }
}
