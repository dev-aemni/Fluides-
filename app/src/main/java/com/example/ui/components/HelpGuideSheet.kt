package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import com.example.simulation.AppReleaseInfo
import com.example.simulation.HelpContextProvider
import com.example.simulation.MaterialType
import com.example.ui.theme.JetBrainsMonoFamily

private sealed interface MarkdownBlock {
    val sectionNumber: Int

    data class Heading1(override val sectionNumber: Int, val text: String) : MarkdownBlock
    data class Heading2(override val sectionNumber: Int, val text: String) : MarkdownBlock
    data class Heading3(override val sectionNumber: Int, val text: String) : MarkdownBlock
    data class Blockquote(override val sectionNumber: Int, val text: String) : MarkdownBlock
    data class Bullet(override val sectionNumber: Int, val indentLevel: Int, val text: String) : MarkdownBlock
    data class Numbered(override val sectionNumber: Int, val numberLabel: String, val indentLevel: Int, val text: String) : MarkdownBlock
    data class Paragraph(override val sectionNumber: Int, val text: String) : MarkdownBlock
    data class Divider(override val sectionNumber: Int) : MarkdownBlock
}

@Composable
fun HelpGuideSheet(
    onCopyHelpContext: () -> Unit,
    onDismiss: () -> Unit
) {
    val tabs = remember {
        listOf(
            "All",
            "Controls",
            "Flameability XX/YY",
            "Physics",
            "Materials",
            "Recipes & Builds"
        )
    }
    var selectedTab by remember { mutableIntStateOf(0) }

    val allBlocks = remember {
        parseMarkdownDocument(HelpContextProvider.FULL_HELP_CONTEXT)
    }

    val visibleBlocks = remember(selectedTab, allBlocks) {
        when (selectedTab) {
            0 -> allBlocks
            1 -> allBlocks.filter { it.sectionNumber == 1 }
            2 -> allBlocks.filter { it.sectionNumber == 2 }
            3 -> allBlocks.filter { it.sectionNumber == 3 }
            4 -> allBlocks.filter { it.sectionNumber == 4 }
            5 -> allBlocks.filter { it.sectionNumber == 5 || it.sectionNumber == 6 }
            else -> allBlocks
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 2.dp
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Description,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Fluides Reference Guide",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "App version ${AppReleaseInfo.appVersionName} • ${AppReleaseInfo.CURRENT_RELEASE_TITLE}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "How it works, Flameability XX/YY & color-matched materials",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("help_close_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Close help"
                                )
                            }
                        }

                        Button(
                            onClick = onCopyHelpContext,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .testTag("help_copy_context_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Copy Help Context",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(tabs.size) { index ->
                                FilterChip(
                                    selected = selectedTab == index,
                                    onClick = { selectedTab = index },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    label = {
                                        Text(
                                            text = tabs[index],
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1
                                        )
                                    }
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SelectionContainer(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("help_markdown_list")
                    ) {
                        itemsIndexed(
                            items = visibleBlocks,
                            key = { idx, block -> "${block.sectionNumber}_${block::class.simpleName}_$idx" }
                        ) { _, block ->
                            MarkdownBlockView(block = block)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MarkdownBlockView(block: MarkdownBlock) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val codeBg = primary.copy(alpha = 0.14f)

    when (block) {
        is MarkdownBlock.Heading1 -> {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp)
            ) {
                Text(
                    text = renderInlineMarkdown(
                        source = block.text,
                        baseColor = onSurface,
                        boldColor = onSurface,
                        codeTextColor = primary,
                        codeBgColor = codeBg
                    ),
                    style = MaterialTheme.typography.headlineSmall,
                    color = onSurface
                )
                Box(
                    modifier = Modifier
                        .width(56.dp)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(primary)
                )
            }
        }

        is MarkdownBlock.Heading2 -> {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, primary.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 4.dp, height = 18.dp)
                            .clip(CircleShape)
                            .background(primary)
                    )
                    Text(
                        text = renderInlineMarkdown(
                            source = block.text,
                            baseColor = primary,
                            boldColor = primary,
                            codeTextColor = primary,
                            codeBgColor = codeBg
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        color = primary
                    )
                }
            }
        }

        is MarkdownBlock.Heading3 -> {
            Text(
                text = renderInlineMarkdown(
                    source = block.text,
                    baseColor = secondary,
                    boldColor = secondary,
                    codeTextColor = primary,
                    codeBgColor = codeBg
                ),
                style = MaterialTheme.typography.titleSmall,
                color = secondary,
                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
            )
        }

        is MarkdownBlock.Blockquote -> {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(topEnd = 12.dp, bottomEnd = 12.dp, topStart = 4.dp, bottomStart = 4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp)
            ) {
                Row(modifier = Modifier.height(IntrinsicSize.Min)) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .fillMaxHeight()
                            .background(primary)
                    )
                    Text(
                        text = renderInlineMarkdown(
                            source = block.text,
                            baseColor = onSurfaceVariant,
                            boldColor = onSurface,
                            codeTextColor = primary,
                            codeBgColor = codeBg
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        lineHeight = 21.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }
        }

        is MarkdownBlock.Bullet -> {
            val startIndent = (block.indentLevel * 14).dp
            val leadingMaterial = remember(block.text) { extractLeadingMaterial(block.text) }
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = startIndent)
            ) {
                if (leadingMaterial != null) {
                    Box(
                        modifier = Modifier
                            .padding(top = 5.dp)
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        leadingMaterial.composeAccentColor,
                                        leadingMaterial.composeBaseColor
                                    )
                                )
                            )
                            .border(0.8.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .padding(top = 7.dp)
                            .size(if (block.indentLevel > 0) 5.dp else 6.dp)
                            .clip(CircleShape)
                            .background(
                                if (block.indentLevel > 0) secondary.copy(alpha = 0.85f) else primary
                            )
                    )
                }
                Text(
                    text = renderInlineMarkdown(
                        source = block.text,
                        baseColor = onSurfaceVariant,
                        boldColor = onSurface,
                        codeTextColor = primary,
                        codeBgColor = codeBg
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    lineHeight = 20.sp,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        is MarkdownBlock.Numbered -> {
            val startIndent = (block.indentLevel * 14).dp
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = startIndent)
            ) {
                Text(
                    text = "${block.numberLabel}.",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = primary,
                    modifier = Modifier.padding(top = 2.dp)
                )
                Text(
                    text = renderInlineMarkdown(
                        source = block.text,
                        baseColor = onSurfaceVariant,
                        boldColor = onSurface,
                        codeTextColor = primary,
                        codeBgColor = codeBg
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    lineHeight = 20.sp,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        is MarkdownBlock.Paragraph -> {
            Text(
                text = renderInlineMarkdown(
                    source = block.text,
                    baseColor = onSurfaceVariant,
                    boldColor = onSurface,
                    codeTextColor = primary,
                    codeBgColor = codeBg
                ),
                style = MaterialTheme.typography.bodyMedium,
                lineHeight = 20.sp,
                modifier = Modifier.fillMaxWidth()
            )
        }

        is MarkdownBlock.Divider -> {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                modifier = Modifier.padding(vertical = 4.dp)
            )
        }
    }
}

private fun parseMarkdownDocument(markdown: String): List<MarkdownBlock> {
    val blocks = mutableListOf<MarkdownBlock>()
    var currentSection = 0
    val numberedRegex = Regex("""^(\s*)(\d+)\.\s+(.*)$""")

    val lines = markdown.lines()
    var i = 0
    while (i < lines.size) {
        val raw = lines[i]
        val trimmed = raw.trim()

        if (trimmed.isEmpty()) {
            i++
            continue
        }

        when {
            trimmed == "---" -> {
                blocks += MarkdownBlock.Divider(currentSection)
            }

            trimmed.startsWith("# ") -> {
                blocks += MarkdownBlock.Heading1(currentSection, trimmed.removePrefix("# ").trim())
            }

            trimmed.startsWith("## ") -> {
                val headingText = trimmed.removePrefix("## ").trim()
                val numPrefix = headingText.substringBefore('.').trim().toIntOrNull()
                if (numPrefix != null) {
                    currentSection = numPrefix
                }
                blocks += MarkdownBlock.Heading2(currentSection, headingText)
            }

            trimmed.startsWith("### ") -> {
                blocks += MarkdownBlock.Heading3(currentSection, trimmed.removePrefix("### ").trim())
            }

            trimmed.startsWith(">") -> {
                val quoteLines = mutableListOf<String>()
                var qIdx = i
                while (qIdx < lines.size && lines[qIdx].trim().startsWith(">")) {
                    quoteLines += lines[qIdx].trim().removePrefix(">").trim()
                    qIdx++
                }
                blocks += MarkdownBlock.Blockquote(currentSection, quoteLines.joinToString(" "))
                i = qIdx - 1
            }

            trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                val leadingSpaces = raw.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
                val indentLevel = (leadingSpaces / 2).coerceAtMost(2)
                blocks += MarkdownBlock.Bullet(
                    sectionNumber = currentSection,
                    indentLevel = indentLevel,
                    text = trimmed.drop(2).trim()
                )
            }

            else -> {
                val match = numberedRegex.matchEntire(raw)
                if (match != null) {
                    val indentLevel = (match.groupValues[1].length / 2).coerceAtMost(2)
                    blocks += MarkdownBlock.Numbered(
                        sectionNumber = currentSection,
                        numberLabel = match.groupValues[2],
                        indentLevel = indentLevel,
                        text = match.groupValues[3].trim()
                    )
                } else {
                    blocks += MarkdownBlock.Paragraph(currentSection, trimmed)
                }
            }
        }
        i++
    }
    return blocks
}

private val materialLookupByName: Map<String, MaterialType> by lazy {
    buildMap {
        MaterialType.entries.forEach { mat ->
            put(mat.displayName, mat)
            put(mat.effectiveDisplayName(), mat)
        }
        put("Kerosene", MaterialType.KEROSENE)
        put("Petrol", MaterialType.PETROL)
        put("Thermite", MaterialType.THERMITE)
        put("LOX", MaterialType.LOX)
        put("H₂O₂", MaterialType.PEROXIDE)
        put("LN₂", MaterialType.LIQUID_NITROGEN)
        put("Steel", MaterialType.STEEL)
        put("Basalt", MaterialType.BASALT)
        put("Sand", MaterialType.SAND)
        put("Hydrox", MaterialType.HYDROX)
        put("Tin", MaterialType.TIN)
        put("Concrete", MaterialType.CONCRETE)
        put("Brick", MaterialType.BRICK)
        put("Plank", MaterialType.PLANK)
        put("Exploder", MaterialType.EXPLODER)
    }
}

private fun extractLeadingMaterial(text: String): MaterialType? {
    if (!text.startsWith("**")) return null
    val end = text.indexOf("**", 2)
    if (end <= 2) return null
    return materialLookupByName[text.substring(2, end)]
}

private fun renderInlineMarkdown(
    source: String,
    baseColor: Color,
    boldColor: Color,
    codeTextColor: Color,
    codeBgColor: Color
): AnnotatedString = buildAnnotatedString {
    pushStyle(SpanStyle(color = baseColor))
    appendInlineTokens(
        input = source,
        boldColor = boldColor,
        codeTextColor = codeTextColor,
        codeBgColor = codeBgColor
    )
    pop()
}

private fun AnnotatedString.Builder.appendInlineTokens(
    input: String,
    boldColor: Color,
    codeTextColor: Color,
    codeBgColor: Color
) {
    var index = 0
    val len = input.length
    while (index < len) {
        when {
            input.startsWith("`", index) -> {
                val end = input.indexOf('`', index + 1)
                if (end > index) {
                    val codeText = input.substring(index + 1, end)
                    val matchedMat = materialLookupByName[codeText]
                    val pillTextColor = matchedMat?.composeReadableNameColor ?: codeTextColor
                    val pillBgColor = matchedMat?.composeReadableNameColor?.copy(alpha = 0.16f) ?: codeBgColor
                    pushStyle(
                        SpanStyle(
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.5.sp,
                            color = pillTextColor,
                            background = pillBgColor
                        )
                    )
                    append(" $codeText ")
                    pop()
                    index = end + 1
                } else {
                    append('`')
                    index++
                }
            }

            input.startsWith("**", index) -> {
                val end = input.indexOf("**", index + 2)
                if (end > index + 1) {
                    val inner = input.substring(index + 2, end)
                    val matchedColor = materialLookupByName[inner]?.composeReadableNameColor ?: boldColor
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold, color = matchedColor))
                    appendInlineTokens(inner, matchedColor, codeTextColor, codeBgColor)
                    pop()
                    index = end + 2
                } else {
                    append("**")
                    index += 2
                }
            }

            input.startsWith("*", index) -> {
                val end = input.indexOf('*', index + 1)
                if (end > index) {
                    val inner = input.substring(index + 1, end)
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    appendInlineTokens(inner, boldColor, codeTextColor, codeBgColor)
                    pop()
                    index = end + 1
                } else {
                    append('*')
                    index++
                }
            }

            else -> {
                append(input[index])
                index++
            }
        }
    }
}

