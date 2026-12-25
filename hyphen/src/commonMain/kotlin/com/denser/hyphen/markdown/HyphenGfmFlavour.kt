package com.denser.hyphen.markdown

import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.flavours.commonmark.CommonMarkMarkerProcessor
import org.intellij.markdown.flavours.gfm.GFMConstraints
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import org.intellij.markdown.flavours.gfm.HighlightDelimiterParser
import org.intellij.markdown.flavours.gfm.StrikeThroughDelimiterParser
import org.intellij.markdown.flavours.gfm.table.GitHubTableMarkerProvider
import org.intellij.markdown.parser.LookaheadText
import org.intellij.markdown.parser.MarkerProcessor
import org.intellij.markdown.parser.MarkerProcessorFactory
import org.intellij.markdown.parser.ProductionHolder
import org.intellij.markdown.parser.constraints.MarkdownConstraints
import org.intellij.markdown.parser.constraints.getCharsEaten
import org.intellij.markdown.parser.markerblocks.MarkerBlockProvider
import org.intellij.markdown.parser.markerblocks.providers.CodeBlockProvider
import org.intellij.markdown.parser.markerblocks.providers.SetextHeaderProvider
import org.intellij.markdown.parser.sequentialparsers.EmphasisLikeParser
import org.intellij.markdown.parser.sequentialparsers.SequentialParser
import org.intellij.markdown.parser.sequentialparsers.SequentialParserManager
import org.intellij.markdown.parser.sequentialparsers.impl.AutolinkParser
import org.intellij.markdown.parser.sequentialparsers.impl.BacktickParser
import org.intellij.markdown.parser.sequentialparsers.impl.EmphStrongDelimiterParser
import org.intellij.markdown.parser.sequentialparsers.impl.ImageParser
import org.intellij.markdown.parser.sequentialparsers.impl.InlineLinkParser
import org.intellij.markdown.parser.sequentialparsers.impl.ReferenceLinkParser

internal class HyphenGfmFlavour : GFMFlavourDescriptor(
    useSafeLinks = false,
    absolutizeAnchorLinks = false,
) {
    override val markerProcessorFactory: MarkerProcessorFactory = object : MarkerProcessorFactory {
        override fun createMarkerProcessor(productionHolder: ProductionHolder): MarkerProcessor<*> {
            return HyphenMarkerProcessor(productionHolder)
        }
    }

    override val sequentialParserManager: SequentialParserManager = object : SequentialParserManager() {
        override fun getParserSequence(): List<SequentialParser> = listOf(
            BacktickParser(),
            ImageParser(),
            InlineLinkParser(),
            ReferenceLinkParser(),
            AutolinkParser(listOf(MarkdownTokenTypes.AUTOLINK, GFMTokenTypes.GFM_AUTOLINK)),
            EmphasisLikeParser(
                EmphStrongDelimiterParser(),
                StrikeThroughDelimiterParser(),
                HighlightDelimiterParser(),
            ),
        )
    }

    private class HyphenMarkerProcessor(
        productionHolder: ProductionHolder,
    ) : CommonMarkMarkerProcessor(productionHolder, GFMConstraints.BASE) {

        private val providers: List<MarkerBlockProvider<StateInfo>> =
            super.getMarkerBlockProviders()
                .filterNot { it is CodeBlockProvider || it is SetextHeaderProvider } +
                GitHubTableMarkerProvider()

        override fun getMarkerBlockProviders(): List<MarkerBlockProvider<StateInfo>> = providers

        override fun populateConstraintsTokens(
            pos: LookaheadText.Position,
            constraints: MarkdownConstraints,
            productionHolder: ProductionHolder,
        ) {
            if (constraints !is GFMConstraints || !constraints.hasCheckbox()) {
                super.populateConstraintsTokens(pos, constraints, productionHolder)
                return
            }

            val line = pos.currentLine
            var bracketOffsetInLine = pos.offsetInCurrentLine
            while (bracketOffsetInLine < line.length && line[bracketOffsetInLine] != '[') {
                bracketOffsetInLine++
            }
            if (bracketOffsetInLine == line.length) {
                super.populateConstraintsTokens(pos, constraints, productionHolder)
                return
            }

            val lastType = constraints.types.lastOrNull()
            val markerTokenType = when (lastType) {
                '>' -> MarkdownTokenTypes.BLOCK_QUOTE
                '.', ')' -> MarkdownTokenTypes.LIST_NUMBER
                else -> MarkdownTokenTypes.LIST_BULLET
            }

            val lineStartAbs = pos.offset - pos.offsetInCurrentLine
            val bracketAbs = lineStartAbs + bracketOffsetInLine
            val eatenEnd = minOf(
                lineStartAbs + constraints.getCharsEaten(line),
                pos.nextLineOrEofOffset,
            )

            productionHolder.addProduction(
                listOf(
                    SequentialParser.Node(pos.offset until bracketAbs, markerTokenType),
                    SequentialParser.Node(bracketAbs until eatenEnd, GFMTokenTypes.CHECK_BOX),
                )
            )
        }
    }
}

internal class HyphenNormalizedCharSequence private constructor(
    private val source: String,
    private val bulletIndices: Set<Int>,
) : CharSequence {

    override val length: Int get() = source.length

    override fun get(index: Int): Char {
        val ch = source[index]
        return when {
            ch == '\u00A0' -> ' '
            index in bulletIndices -> '-'
            else -> ch
        }
    }

    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence {
        if (startIndex == endIndex) return ""
        val sb = StringBuilder(endIndex - startIndex)
        for (i in startIndex until endIndex) {
            sb.append(get(i))
        }
        return sb.toString()
    }

    companion object {
        fun wrap(source: String): CharSequence {
            var hasNbsp = false
            var bulletIndices: MutableSet<Int>? = null

            var i = 0
            while (i < source.length) {
                var j = i
                while (j < source.length && (source[j] == ' ' || source[j] == '\t')) {
                    j++
                }
                if (j + 1 < source.length &&
                    source[j] == '•' &&
                    (source[j + 1] == ' ' || source[j + 1] == '\u00A0')
                ) {
                    if (bulletIndices == null) bulletIndices = HashSet()
                    bulletIndices.add(j)
                }
                while (i < source.length && source[i] != '\n') {
                    if (source[i] == '\u00A0') hasNbsp = true
                    i++
                }
                i++
            }

            return if (!hasNbsp && bulletIndices == null) {
                source
            } else {
                HyphenNormalizedCharSequence(source, bulletIndices ?: emptySet())
            }
        }
    }
}
