package com.denser.hyphen.markdown

import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.model.MarkupStyleRange
import com.denser.hyphen.model.TriggerConfig
import com.denser.hyphen.state.BlockStyleManager
import org.intellij.markdown.IElementType
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import org.intellij.markdown.parser.CancellationToken
import org.intellij.markdown.parser.MarkdownParser

internal object JetBrainsMarkdownEngine {

    private val flavour = HyphenGfmFlavour()
    private val parser = MarkdownParser(flavour, true, CancellationToken.NonCancellable)

    private val PASSTHROUGH_TYPES = setOf(
        MarkdownElementTypes.CODE_FENCE,
        GFMElementTypes.TABLE,
        MarkdownTokenTypes.HORIZONTAL_RULE,
        MarkdownElementTypes.IMAGE,
        MarkdownElementTypes.FULL_REFERENCE_LINK,
        MarkdownElementTypes.SHORT_REFERENCE_LINK,
        MarkdownElementTypes.LINK_DEFINITION,
        MarkdownElementTypes.HTML_BLOCK,
    )

    private val HEADING_STYLE_BY_TYPE = mapOf(
        MarkdownElementTypes.ATX_1 to MarkupStyle.H1,
        MarkdownElementTypes.ATX_2 to MarkupStyle.H2,
        MarkdownElementTypes.ATX_3 to MarkupStyle.H3,
        MarkdownElementTypes.ATX_4 to MarkupStyle.H4,
        MarkdownElementTypes.ATX_5 to MarkupStyle.H5,
        MarkdownElementTypes.ATX_6 to MarkupStyle.H6,
    )

    fun processIncremental(
        rawText: CharSequence,
        cursorPosition: Int,
        triggerConfigs: List<TriggerConfig>,
        parseRange: IntRange?,
    ): MarkdownProcessor.IncrementalResult? {
        if (rawText.isEmpty()) return null

        if (parseRange != null) {
            val rangeStart = parseRange.first.coerceIn(0, rawText.length)
            val rangeEnd = if (parseRange.isEmpty()) {
                rangeStart
            } else {
                (parseRange.last + 1).coerceIn(rangeStart, rawText.length)
            }
            val slice = rawText.substring(rangeStart, rangeEnd)
            val localCursor = (cursorPosition - rangeStart).coerceIn(0, slice.length)

            val localResult = process(slice, localCursor, triggerConfigs, parseRange = null)
                ?: return null

            val shiftedSpans = localResult.newSpans.map { span ->
                span.copy(start = span.start + rangeStart, end = span.end + rangeStart)
            }
            val shiftedDeletions = localResult.rawDeletions.map { del ->
                (del.first + rangeStart)..(del.last + rangeStart)
            }
            return MarkdownProcessor.IncrementalResult(
                replaceStart = rangeStart,
                replaceEnd = rangeEnd,
                replacementText = localResult.cleanText,
                cleanLength = rawText.length - (rangeEnd - rangeStart) + localResult.cleanText.length,
                newSpans = shiftedSpans,
                newCursorPosition = localResult.newCursorPosition + rangeStart,
                explicitlyClosedStyles = localResult.explicitlyClosedStyles,
                rawDeletions = shiftedDeletions,
            )
        }

        val fullText = if (rawText is String) rawText else rawText.toString()
        val result = process(fullText, cursorPosition, triggerConfigs, parseRange = null) ?: return null
        return MarkdownProcessor.IncrementalResult(
            replaceStart = 0,
            replaceEnd = fullText.length,
            replacementText = result.cleanText,
            cleanLength = result.cleanText.length,
            newSpans = result.newSpans,
            newCursorPosition = result.newCursorPosition,
            explicitlyClosedStyles = result.explicitlyClosedStyles,
            rawDeletions = result.rawDeletions,
        )
    }

    fun process(
        rawText: String,
        cursorPosition: Int,
        triggerConfigs: List<TriggerConfig>,
        parseRange: IntRange?,
    ): MarkdownProcessor.ProcessResult? {
        if (rawText.isEmpty()) return null

        if (parseRange != null) {
            val inc = processIncremental(rawText, cursorPosition, triggerConfigs, parseRange)
                ?: return null
            return MarkdownProcessor.ProcessResult(
                cleanText = rawText.substring(0, inc.replaceStart) + inc.replacementText + rawText.substring(inc.replaceEnd),
                newSpans = inc.newSpans,
                newCursorPosition = inc.newCursorPosition,
                explicitlyClosedStyles = inc.explicitlyClosedStyles,
                rawDeletions = inc.rawDeletions,
            )
        }

        val normalizedInput = normalizeMarkdownInput(rawText)
        val root = parser.buildMarkdownTreeFromString(normalizedInput as CharSequence)

        val mentionSchemes = triggerConfigs.map { it.scheme }.toHashSet()
        val deletions = mutableListOf<IntRange>()
        val rawSpans = mutableListOf<MarkupStyleRange>()
        val closedStyles = mutableSetOf<MarkupStyle>()
        val excludedTriggerRanges = mutableListOf<IntRange>()

        val ctx = WalkContext(
            rawText = rawText,
            cursorPosition = cursorPosition,
            mentionSchemes = mentionSchemes,
            deletions = deletions,
            rawSpans = rawSpans,
            closedStyles = closedStyles,
            excludedTriggerRanges = excludedTriggerRanges,
        )

        walkNode(root, ctx, inBlockQuote = false, parentType = null)

        if (triggerConfigs.isNotEmpty()) {
            TriggerMentionScanner.scan(
                rawText = rawText,
                cursorPosition = cursorPosition,
                mentionSchemes = mentionSchemes,
                triggerConfigs = triggerConfigs,
                excludedTriggerRanges = excludedTriggerRanges,
                deletions = deletions,
                rawSpans = rawSpans,
                closedStyles = closedStyles,
            )
        }

        val mergedDeletions = mergeNonOverlappingRanges(deletions)
        if (mergedDeletions.isEmpty() && rawSpans.isEmpty()) {
            return null
        }

        val cleanText = applyDeletions(rawText, mergedDeletions)
        val deletionMapper = MarkdownProcessor.DeletionMapper(mergedDeletions)
        val cleanSpans = rawSpans.mapNotNull { span ->
            val cleanStart = deletionMapper.map(span.start, cleanText.length)
            val cleanEnd = deletionMapper.map(span.end, cleanText.length)
            if (cleanStart < cleanEnd) span.copy(start = cleanStart, end = cleanEnd) else null
        }
        val cleanCursor = deletionMapper.map(cursorPosition, cleanText.length)

        return MarkdownProcessor.ProcessResult(
            cleanText = cleanText,
            newSpans = cleanSpans,
            newCursorPosition = cleanCursor,
            explicitlyClosedStyles = closedStyles,
            rawDeletions = mergedDeletions,
        )
    }

    private class WalkContext(
        val rawText: String,
        val cursorPosition: Int,
        val mentionSchemes: Set<String>,
        val deletions: MutableList<IntRange>,
        val rawSpans: MutableList<MarkupStyleRange>,
        val closedStyles: MutableSet<MarkupStyle>,
        val excludedTriggerRanges: MutableList<IntRange>,
    )

    private fun walkNode(
        node: ASTNode,
        ctx: WalkContext,
        inBlockQuote: Boolean,
        parentType: IElementType?,
    ) {
        val type = node.type

        if (type in PASSTHROUGH_TYPES) {
            emitPassthrough(ctx, node.startOffset, node.endOffset)
            return
        }

        when (type) {
            MarkdownElementTypes.STRONG ->
                if (handleDelimited(node, ctx, 2, MarkupStyle.Bold, inBlockQuote, checkUnmatched = true)) return

            MarkdownElementTypes.EMPH ->
                if (handleDelimited(node, ctx, 1, MarkupStyle.Italic, inBlockQuote, checkUnmatched = true)) return

            GFMElementTypes.STRIKETHROUGH ->
                if (handleDelimited(node, ctx, 2, MarkupStyle.Strikethrough, inBlockQuote, requiredMarker = "~~")) return

            GFMElementTypes.HIGHLIGHT ->
                if (handleDelimited(node, ctx, 2, MarkupStyle.Highlight, inBlockQuote)) return

            MarkdownElementTypes.CODE_SPAN -> {
                handleCodeSpan(node, ctx)
                return
            }

            MarkdownElementTypes.INLINE_LINK -> {
                handleInlineLink(node, ctx, inBlockQuote)
                return
            }

            MarkdownElementTypes.AUTOLINK -> {
                handleExplicitAutolink(node, ctx)
                return
            }

            GFMTokenTypes.GFM_AUTOLINK -> {
                handleGfmAutolink(node, ctx)
                return
            }

            in HEADING_STYLE_BY_TYPE -> {
                val headingStyle = HEADING_STYLE_BY_TYPE.getValue(type)
                if (!inBlockQuote) {
                    handleAtxHeading(node, headingStyle, ctx)
                } else {
                    node.children.forEach { child ->
                        if (child.type == MarkdownTokenTypes.ATX_CONTENT) {
                            pairUnderlineTagsInBlock(child, ctx)
                        }
                        walkNode(child, ctx, inBlockQuote = true, parentType = type)
                    }
                }
                return
            }

            MarkdownElementTypes.BLOCK_QUOTE -> {
                handleBlockQuote(node, ctx)
                return
            }

            MarkdownElementTypes.LIST_ITEM -> {
                handleListItem(node, ctx, inBlockQuote, parentType)
                return
            }

            MarkdownElementTypes.PARAGRAPH -> {
                if (!inBlockQuote && parentType != MarkdownElementTypes.LIST_ITEM) {
                    detectDeepIndentedListLines(node, ctx)
                }
                pairUnderlineTagsInBlock(node, ctx)
            }

            GFMTokenTypes.CELL -> {
                pairUnderlineTagsInBlock(node, ctx)
            }
        }

        for (child in node.children) {
            walkNode(child, ctx, inBlockQuote = inBlockQuote, parentType = type)
        }
    }

    private fun emitPassthrough(ctx: WalkContext, start: Int, end: Int) {
        if (start >= end) return
        ctx.rawSpans += MarkupStyleRange(
            style = MarkupStyle.Passthrough(ctx.rawText.substring(start, end)),
            start = start,
            end = end,
        )
        ctx.excludedTriggerRanges += start until end
    }

    private fun handleDelimited(
        node: ASTNode,
        ctx: WalkContext,
        markerLen: Int,
        style: MarkupStyle,
        inBlockQuote: Boolean,
        checkUnmatched: Boolean = false,
        requiredMarker: String? = null,
    ): Boolean {
        val start = node.startOffset
        val end = node.endOffset
        if (end - start <= markerLen * 2) return false
        if (checkUnmatched && start > 0 && ctx.rawText[start - 1] == ctx.rawText[start] && ctx.cursorPosition == end) {
            return false
        }
        if (requiredMarker != null &&
            (!ctx.rawText.startsWith(requiredMarker, start) || !ctx.rawText.startsWith(requiredMarker, end - markerLen))
        ) {
            return false
        }

        val innerStart = start + markerLen
        val innerEnd = end - markerLen
        addDeletion(ctx, start, innerStart)
        addDeletion(ctx, innerEnd, end)
        ctx.rawSpans += MarkupStyleRange(style, innerStart, innerEnd)
        if (ctx.cursorPosition == end) ctx.closedStyles += style
        walkChildrenInRange(node, ctx, innerStart, innerEnd, inBlockQuote)
        return true
    }

    private fun walkChildrenInRange(
        node: ASTNode,
        ctx: WalkContext,
        start: Int,
        end: Int,
        inBlockQuote: Boolean,
        parentType: IElementType = node.type,
    ) {
        for (child in node.children) {
            if (child.endOffset <= start || child.startOffset >= end) continue
            walkNode(child, ctx, inBlockQuote = inBlockQuote, parentType = parentType)
        }
    }

    private fun handleCodeSpan(node: ASTNode, ctx: WalkContext) {
        val start = node.startOffset
        val end = node.endOffset
        ctx.excludedTriggerRanges += start until end

        var openTicks = 0
        while (start + openTicks < end && ctx.rawText[start + openTicks] == '`') {
            openTicks++
        }
        var closeTicks = 0
        while (end - closeTicks - 1 >= start + openTicks && ctx.rawText[end - closeTicks - 1] == '`') {
            closeTicks++
        }
        if (openTicks == 0 || closeTicks != openTicks) return

        var innerStart = start + openTicks
        var innerEnd = end - closeTicks
        if (innerStart >= innerEnd) return

        // CommonMark 6.1: trim single space padding around backtick content
        if (innerEnd - innerStart >= 2 &&
            ctx.rawText[innerStart] == ' ' &&
            ctx.rawText[innerEnd - 1] == ' ' &&
            (innerStart until innerEnd).any { ctx.rawText[it] != ' ' }
        ) {
            innerStart++
            innerEnd--
        }

        addDeletion(ctx, start, innerStart)
        addDeletion(ctx, innerEnd, end)
        ctx.rawSpans += MarkupStyleRange(MarkupStyle.InlineCode, innerStart, innerEnd)
        if (ctx.cursorPosition == end) ctx.closedStyles += MarkupStyle.InlineCode
    }

    private fun handleAtxHeading(node: ASTNode, headingStyle: MarkupStyle, ctx: WalkContext) {
        val start = node.startOffset
        val end = node.endOffset
        val atxHeader = node.children.firstOrNull { it.type == MarkdownTokenTypes.ATX_HEADER } ?: return

        var contentStart = atxHeader.endOffset
        while (contentStart < end && isHeadingSepChar(ctx.rawText[contentStart])) {
            contentStart++
        }

        var contentEnd = end
        while (contentEnd > contentStart && isHeadingSepChar(ctx.rawText[contentEnd - 1])) {
            contentEnd--
        }

        if (contentStart >= contentEnd) {
            ctx.excludedTriggerRanges += start until end
            return
        }

        val effectiveEnd = trimTrailingAtxHashes(ctx.rawText, contentStart, end)

        addDeletion(ctx, start, contentStart)
        if (effectiveEnd < end) {
            addDeletion(ctx, effectiveEnd, end)
        }
        ctx.rawSpans += MarkupStyleRange(headingStyle, contentStart, effectiveEnd)

        val atxContent = node.children.firstOrNull { it.type == MarkdownTokenTypes.ATX_CONTENT }
        if (atxContent != null) {
            pairUnderlineTagsInBlock(atxContent, ctx)
            walkChildrenInRange(atxContent, ctx, contentStart, effectiveEnd, inBlockQuote = false, parentType = node.type)
        }
    }

    private fun trimTrailingAtxHashes(text: String, contentStart: Int, lineEnd: Int): Int {
        var pos = lineEnd
        while (pos > contentStart && isHeadingSepChar(text[pos - 1])) {
            pos--
        }
        val hashEnd = pos
        while (pos > contentStart && text[pos - 1] == '#') {
            pos--
        }
        if (pos < hashEnd && (pos == contentStart || isHeadingSepChar(text[pos - 1]))) {
            var beforeHashes = pos
            while (beforeHashes > contentStart && isHeadingSepChar(text[beforeHashes - 1])) {
                beforeHashes--
            }
            if (beforeHashes > contentStart) {
                return beforeHashes
            }
        }
        return lineEnd
    }

    private fun handleInlineLink(node: ASTNode, ctx: WalkContext, inBlockQuote: Boolean) {
        val linkText = node.children.firstOrNull { it.type == MarkdownElementTypes.LINK_TEXT } ?: return
        if (containsNodeType(linkText, MarkdownElementTypes.IMAGE)) {
            emitPassthrough(ctx, node.startOffset, node.endOffset)
            return
        }

        val innerStart = linkText.startOffset + 1
        val innerEnd = linkText.endOffset - 1
        if (innerStart >= innerEnd) {
            ctx.excludedTriggerRanges += node.startOffset until node.endOffset
            return
        }

        val destNode = node.children.firstOrNull { it.type == MarkdownElementTypes.LINK_DESTINATION }
        val rawDest = destNode?.let { ctx.rawText.substring(it.startOffset, it.endOffset) } ?: ""
        val cleanDest = cleanLinkDestination(rawDest)

        ctx.excludedTriggerRanges += node.startOffset until node.endOffset
        addDeletion(ctx, linkText.startOffset, innerStart)
        addDeletion(ctx, innerEnd, node.endOffset)

        val mention = TriggerMentionScanner.parseMentionDestination(
            cleanDest,
            ctx.rawText.substring(innerStart, innerEnd),
            ctx.mentionSchemes,
        )
        if (mention != null) {
            ctx.rawSpans += MarkupStyleRange(mention, innerStart, innerEnd)
            if (ctx.cursorPosition == node.endOffset) ctx.closedStyles += mention
        } else {
            val linkStyle = MarkupStyle.Link(cleanDest)
            ctx.rawSpans += MarkupStyleRange(linkStyle, innerStart, innerEnd)
            if (ctx.cursorPosition == node.endOffset) ctx.closedStyles += linkStyle
            walkChildrenInRange(linkText, ctx, innerStart, innerEnd, inBlockQuote)
        }
    }

    private fun handleExplicitAutolink(node: ASTNode, ctx: WalkContext) {
        val start = node.startOffset
        val end = node.endOffset
        ctx.excludedTriggerRanges += start until end
        if (end - start <= 2) return

        val url = ctx.rawText.substring(start + 1, end - 1)
        if (!isSupportedUrlScheme(url)) return

        addDeletion(ctx, start, start + 1)
        addDeletion(ctx, end - 1, end)
        val style = MarkupStyle.Link(url)
        ctx.rawSpans += MarkupStyleRange(style, start + 1, end - 1)
        if (ctx.cursorPosition == end) ctx.closedStyles += style
    }

    private fun handleGfmAutolink(node: ASTNode, ctx: WalkContext) {
        val start = node.startOffset
        val end = node.endOffset
        ctx.excludedTriggerRanges += start until end
        val url = ctx.rawText.substring(start, end)
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            return
        }
        ctx.rawSpans += MarkupStyleRange(MarkupStyle.Link(url), start, end)
    }

    private fun handleBlockQuote(node: ASTNode, ctx: WalkContext) {
        var lineStart = ctx.rawText.lastIndexOf('\n', (node.startOffset - 1).coerceAtLeast(0))
            .let { if (it == -1) 0 else it + 1 }
        val blockEnd = node.endOffset

        var quoteActive = false
        while (lineStart < blockEnd) {
            val nextNl = ctx.rawText.indexOf('\n', lineStart)
            val lineEnd = if (nextNl == -1 || nextNl > blockEnd) blockEnd else nextNl

            val hasLeadingQuoteWithSpace = lineStart + 1 < lineEnd &&
                ctx.rawText[lineStart] == '>' &&
                (ctx.rawText[lineStart + 1] == ' ' || ctx.rawText[lineStart + 1] == '\u00A0' || ctx.rawText[lineStart + 1] == '\t')
            val isEmptyQuoteContinuation = quoteActive && lineStart < lineEnd &&
                ctx.rawText[lineStart] == '>' &&
                (lineStart + 1 == lineEnd || ctx.rawText.substring(lineStart + 1, lineEnd).all { it == ' ' || it == '\t' || it == '\u00A0' })

            if (hasLeadingQuoteWithSpace || isEmptyQuoteContinuation) {
                quoteActive = true
                ctx.rawSpans += MarkupStyleRange(MarkupStyle.Blockquote, lineStart, lineEnd)
            }

            if (nextNl == -1 || nextNl >= blockEnd) break
            lineStart = nextNl + 1
        }

        for (child in node.children) {
            walkNode(child, ctx, inBlockQuote = true, parentType = node.type)
        }
    }

    private fun handleListItem(
        node: ASTNode,
        ctx: WalkContext,
        inBlockQuote: Boolean,
        parentType: IElementType?,
    ) {
        if (!inBlockQuote) {
            val lineStart = BlockStyleManager.lineStartAt(ctx.rawText, node.startOffset)
            val nextNl = ctx.rawText.indexOf('\n', node.startOffset)
            val firstLineEnd = if (nextNl == -1 || nextNl > node.endOffset) node.endOffset else nextNl

            if (lineStart < firstLineEnd) {
                matchListLineSpan(
                    rawText = ctx.rawText,
                    lineStart = lineStart,
                    lineEnd = firstLineEnd,
                    allowOrdered = parentType == MarkdownElementTypes.ORDERED_LIST,
                    allowBullet = parentType == MarkdownElementTypes.UNORDERED_LIST,
                )?.let { ctx.rawSpans += it }
            }
        }

        for (child in node.children) {
            walkNode(child, ctx, inBlockQuote = inBlockQuote, parentType = node.type)
        }
    }

    private fun detectDeepIndentedListLines(node: ASTNode, ctx: WalkContext) {
        var lineStart = BlockStyleManager.lineStartAt(ctx.rawText, node.startOffset)
        val blockEnd = node.endOffset

        while (lineStart < blockEnd) {
            val nextNl = ctx.rawText.indexOf('\n', lineStart)
            val lineEnd = if (nextNl == -1 || nextNl > blockEnd) blockEnd else nextNl

            val indentLen = BlockStyleManager.leadingIndentLength(ctx.rawText, lineStart, lineEnd)
            if (indentLen >= 4) {
                matchListLineSpan(
                    rawText = ctx.rawText,
                    lineStart = lineStart,
                    lineEnd = lineEnd,
                    allowOrdered = true,
                    allowBullet = true,
                )?.let { ctx.rawSpans += it }
            }

            if (nextNl == -1 || nextNl >= blockEnd) break
            lineStart = nextNl + 1
        }
    }

    private fun matchListLineSpan(
        rawText: String,
        lineStart: Int,
        lineEnd: Int,
        allowOrdered: Boolean,
        allowBullet: Boolean,
    ): MarkupStyleRange? {
        val indentLen = BlockStyleManager.leadingIndentLength(rawText, lineStart, lineEnd)
        val unindented = rawText.substring(lineStart + indentLen, lineEnd)
        return when {
            BlockStyleManager.matchCheckboxUncheckedPrefixLength(unindented) > 0 ->
                MarkupStyleRange(MarkupStyle.CheckboxUnchecked, lineStart + indentLen, lineEnd)
            BlockStyleManager.matchCheckboxCheckedPrefixLength(unindented) > 0 ->
                MarkupStyleRange(MarkupStyle.CheckboxChecked, lineStart + indentLen, lineEnd)
            allowOrdered && BlockStyleManager.matchOrderedPrefixLength(unindented) > 0 ->
                MarkupStyleRange(MarkupStyle.OrderedList, lineStart, lineEnd)
            allowBullet && BlockStyleManager.matchBulletPrefixLength(unindented) > 0 ->
                MarkupStyleRange(MarkupStyle.BulletList, lineStart, lineEnd)
            else -> null
        }
    }

    private fun pairUnderlineTagsInBlock(blockNode: ASTNode, ctx: WalkContext) {
        val openStack = ArrayDeque<ASTNode>()
        val tagLeaves = mutableListOf<ASTNode>()
        collectInlineHtmlTags(blockNode, tagLeaves)

        for (tag in tagLeaves) {
            val rawTag = ctx.rawText.substring(tag.startOffset, tag.endOffset)
            if (rawTag.equals("<u>", ignoreCase = true)) {
                openStack.addLast(tag)
            } else if (rawTag.equals("</u>", ignoreCase = true)) {
                if (openStack.isNotEmpty()) {
                    val opener = openStack.removeLast()
                    val innerStart = opener.endOffset
                    val innerEnd = tag.startOffset
                    if (innerStart < innerEnd) {
                        addDeletion(ctx, opener.startOffset, opener.endOffset)
                        addDeletion(ctx, tag.startOffset, tag.endOffset)
                        ctx.rawSpans += MarkupStyleRange(MarkupStyle.Underline, innerStart, innerEnd)
                        if (ctx.cursorPosition == tag.endOffset) {
                            ctx.closedStyles += MarkupStyle.Underline
                        }
                    }
                }
            }
        }
    }

    private fun collectInlineHtmlTags(node: ASTNode, out: MutableList<ASTNode>) {
        if (node.type in PASSTHROUGH_TYPES ||
            node.type == MarkdownElementTypes.CODE_SPAN ||
            node.type == MarkdownElementTypes.INLINE_LINK ||
            node.type == MarkdownElementTypes.AUTOLINK ||
            node.type == GFMTokenTypes.GFM_AUTOLINK
        ) {
            return
        }
        if (node.type == MarkdownTokenTypes.HTML_TAG) {
            out += node
            return
        }
        for (child in node.children) {
            collectInlineHtmlTags(child, out)
        }
    }

    private fun addDeletion(ctx: WalkContext, start: Int, endExclusive: Int) {
        if (start < endExclusive) {
            ctx.deletions += start..(endExclusive - 1)
            ctx.excludedTriggerRanges += start until endExclusive
        }
    }

    internal fun mergeNonOverlappingRanges(ranges: List<IntRange>): List<IntRange> {
        if (ranges.isEmpty()) return emptyList()
        val nonEmpty = ranges.filter { !it.isEmpty() }.sortedBy { it.first }
        if (nonEmpty.isEmpty()) return emptyList()
        val merged = mutableListOf(nonEmpty.first())
        for (i in 1 until nonEmpty.size) {
            val next = nonEmpty[i]
            val last = merged.last()
            if (next.first <= last.last + 1) {
                merged[merged.lastIndex] = last.first..maxOf(last.last, next.last)
            } else {
                merged += next
            }
        }
        return merged
    }

    private fun applyDeletions(rawText: String, deletions: List<IntRange>): String {
        if (deletions.isEmpty()) return rawText
        val sb = StringBuilder(rawText.length)
        var pos = 0
        for (del in deletions) {
            if (del.first > pos) {
                sb.appendRange(rawText, pos, del.first)
            }
            pos = del.last + 1
        }
        if (pos < rawText.length) {
            sb.appendRange(rawText, pos, rawText.length)
        }
        return sb.toString()
    }

    private fun cleanLinkDestination(rawDest: String): String {
        val unwrapped = if (rawDest.startsWith('<') && rawDest.endsWith('>') && rawDest.length >= 2) {
            rawDest.substring(1, rawDest.length - 1)
        } else {
            rawDest
        }
        if (!unwrapped.contains('\\')) return unwrapped
        val sb = StringBuilder(unwrapped.length)
        var i = 0
        while (i < unwrapped.length) {
            val ch = unwrapped[i]
            if (ch == '\\' && i + 1 < unwrapped.length) {
                val next = unwrapped[i + 1]
                if (next == '(' || next == ')' || next == '\\' || next == '<' || next == '>') {
                    sb.append(next)
                    i += 2
                    continue
                }
            }
            sb.append(ch)
            i++
        }
        return sb.toString()
    }

    private fun containsNodeType(node: ASTNode, target: IElementType): Boolean {
        if (node.type == target) return true
        return node.children.any { containsNodeType(it, target) }
    }

    private fun isSupportedUrlScheme(url: String): Boolean =
        url.startsWith("http://", ignoreCase = true) ||
            url.startsWith("https://", ignoreCase = true) ||
            url.startsWith("mailto:", ignoreCase = true)

    private fun isHeadingSepChar(c: Char): Boolean = c == ' ' || c == '\t' || c == '\u00A0'
}
