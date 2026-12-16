package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.simulation.FluidesScriptParser
import com.example.simulation.FluidesScriptSamples
import com.example.simulation.MaterialCatalog
import com.example.simulation.SavedFluidesScript
import com.example.simulation.ScriptBlockKind
import com.example.simulation.ScriptDiagnosticSeverity

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FluidesScriptSheet(
    scriptText: String,
    savedScripts: List<SavedFluidesScript>,
    onScriptTextChange: (String) -> Unit,
    onRunScript: (String) -> Unit,
    onSaveScript: (String) -> Unit,
    onDeleteSavedScript: (String) -> Unit,
    onResetScript: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val parsed = remember(scriptText) { FluidesScriptParser.parse(scriptText) }

    val quickTokens = remember {
        listOf(
            "@typ.Powder." to "@typ.Powder.",
            "@typ.FluidMix." to "@typ.FluidMix.",
            "@typ.Fluid." to "@typ.Fluid.",
            "@typ.Tap." to "@typ.Tap.",
            "@typ.Solid." to "@typ.Solid.",
            "@name:()" to "@name:(Custom)",
            "@color:#" to "@color:#38BDF8",
            "@maker{}%" to "@maker{water(50), kerosene(50)}%",
            "@maker{}g" to "@maker{oxidiser_salt(60), charcoal_dust(40)}g",
            "@flameability:" to "@flameability:18/25",
            "@pos:(x,y)" to "@pos:(81, 60)",
            "@.fluides" to "@.fluides"
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Code,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = "Fluides Script",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = "Create custom powders, fluid mixes, custom fluids, taps & solids with code. Draft stays saved.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onResetScript,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("reset_fluides_script_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = "Reset script to starter template",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Starter Templates
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(FluidesScriptSamples.PRESETS, key = { it.first }) { (title, template) ->
                    FilterChip(
                        selected = scriptText.trim() == template.trim(),
                        onClick = { onScriptTextChange(template) },
                        label = { Text(title, maxLines = 1) },
                        modifier = Modifier.testTag("script_preset_${title.lowercase().replace(' ', '_')}")
                    )
                }
            }

            // Saved User Scripts (persistent until manually deleted)
            if (savedScripts.isNotEmpty()) {
                Text(
                    text = "Saved Scripts (${savedScripts.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(savedScripts, key = { it.id }) { saved ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .clip(MaterialTheme.shapes.small)
                                .clickable { onScriptTextChange(saved.scriptText) }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp)
                            ) {
                                Text(
                                    text = saved.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                IconButton(
                                    onClick = { onDeleteSavedScript(saved.id) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Delete ${saved.name}",
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Code Editor Field with live Fluides Script syntax highlighting
            val scriptVisualTransformation = remember { FluidesScriptVisualTransformation() }
            OutlinedTextField(
                value = scriptText,
                onValueChange = onScriptTextChange,
                label = { Text("Script Code (@typ.<Type>. ... @.fluides)") },
                textStyle = TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = Color(0xFFE2E8F0)
                ),
                visualTransformation = scriptVisualTransformation,
                minLines = 7,
                maxLines = 14,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("fluides_script_input")
            )

            // Compact syntax color key
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(
                    listOf(
                        "@typ" to Color(0xFF38BDF8),
                        "@key" to Color(0xFFC084FC),
                        "material" to Color(0xFF34D399),
                        "#hex" to Color(0xFFF472B6),
                        "num/ratio" to Color(0xFFFDBA74),
                        "%|g|ml" to Color(0xFFFBBF24),
                        "// note" to Color(0xFF64748B)
                    ),
                    key = { it.first }
                ) { (token, col) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(col)
                        )
                        Text(
                            text = token,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp
                            ),
                            color = col
                        )
                    }
                }
            }

            // Quick Insert Chips
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(quickTokens, key = { it.first }) { (label, snippet) ->
                    AssistChip(
                        onClick = {
                            val sep = if (scriptText.isEmpty() || scriptText.endsWith("\n")) "" else "\n"
                            onScriptTextChange(scriptText + sep + snippet)
                        },
                        label = {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace)
                            )
                        }
                    )
                }
            }

            // Live Syntax Preview & Diagnostics
            OutlinedCard(
                colors = CardDefaults.outlinedCardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (parsed.isValid) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = if (parsed.hasErrors) MaterialTheme.colorScheme.error else Color(0xFF22C55E),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (parsed.hasErrors) {
                                "${parsed.diagnostics.count { it.severity == ScriptDiagnosticSeverity.ERROR }} syntax issue(s)"
                            } else {
                                "Ready • ${parsed.blocks.size} block(s) parsed"
                            },
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = if (parsed.hasErrors) MaterialTheme.colorScheme.error else Color(0xFF86EFAC)
                        )
                    }

                    parsed.blocks.forEachIndexed { idx, blk ->
                        val title = blk.name ?: blk.baseMaterialId?.let { MaterialCatalog.displayName(it).substringBefore(" (") } ?: blk.kind.label
                        val summary = when (blk.kind) {
                            ScriptBlockKind.POWDER -> {
                                val unitLbl = if (blk.unit.suffix == "g") "g" else "%"
                                "${blk.ingredients.size} powder(s) [$unitLbl]"
                            }
                            ScriptBlockKind.FLUID_MIX -> "${blk.ingredients.size} fluid(s) • ${blk.mode ?: "blended"}"
                            ScriptBlockKind.FLUID -> {
                                val fc = if (blk.flameabilityXX != null && blk.flameabilityYY != null) {
                                    "Flameability ${blk.flameabilityXX.toString().padStart(2, '0')}/${blk.flameabilityYY.toString().padStart(2, '0')}"
                                } else {
                                    "Custom liquid"
                                }
                                "$fc • ${blk.ingredients.size} mix base"
                            }
                            ScriptBlockKind.TAP -> "Yellow Tap → ${blk.baseMaterialId?.let { MaterialCatalog.displayName(it).substringBefore(" (") } ?: "Pick fluid/powder"}"
                            ScriptBlockKind.SOLID, ScriptBlockKind.SCENE -> "Solid/Scene action"
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            blk.colorArgb?.let { argb ->
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color(argb))
                                        .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                                )
                            }
                            Text(
                                text = "#${idx + 1} [${blk.kind.label}] $title — $summary",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    parsed.diagnostics.take(3).forEach { diag ->
                        Text(
                            text = "Line ${diag.line}: ${diag.message}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (diag.severity == ScriptDiagnosticSeverity.ERROR) {
                                MaterialTheme.colorScheme.error
                            } else {
                                Color(0xFFFBBF24)
                            }
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(0.8f)
                ) {
                    Text("Close")
                }
                FilledTonalIconButton(
                    onClick = { onSaveScript(scriptText) },
                    enabled = parsed.isValid,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("save_fluides_script_button")
                ) {
                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = "Save script")
                }
                Button(
                    onClick = { onRunScript(scriptText) },
                    enabled = parsed.isValid,
                    modifier = Modifier
                        .weight(1.8f)
                        .testTag("run_fluides_script_button")
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Run & Apply")
                }
            }
        }
    }
}

private class FluidesScriptVisualTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        return TransformedText(
            text = FluidesScriptSyntaxHighlighter.highlight(text.text),
            offsetMapping = OffsetMapping.Identity
        )
    }
}

object FluidesScriptSyntaxHighlighter {
    private val COLOR_HEADER = Color(0xFF38BDF8)    // @typ.Powder., @.fluides
    private val COLOR_DIRECTIVE = Color(0xFFC084FC) // @name:, @maker, @color:
    private val COLOR_UNIT = Color(0xFFFBBF24)      // % | g | ml
    private val COLOR_NUMBER = Color(0xFFFDBA74)    // 45, 18/22, -6.5
    private val COLOR_KEYWORD = Color(0xFF5EEAD4)   // true, blended, cyan
    private val COLOR_UNKNOWN_MAT = Color(0xFF34D399)
    private val COLOR_COMMENT = Color(0xFF64748B)   // // comment
    private val COLOR_PUNCT = Color(0xFF94A3B8)     // { } ( ) , :

    private val BLOCK_HEADER_REGEX = Regex("@typ\\.[A-Za-z_][A-Za-z0-9_]*\\.?|@\\.fluides\\b")
    private val DIRECTIVE_REGEX = Regex("@[A-Za-z_][A-Za-z0-9_]*:?")
    private val HEX_COLOR_REGEX = Regex("#[0-9A-Fa-f]{6,8}\\b")
    private val NUMBER_RATIO_REGEX = Regex("(?<![A-Za-z0-9_#])[-+]?\\d+(?:\\.\\d+)?(?:/\\d{1,2})?")
    private val UNIT_AFTER_BRACE_REGEX = Regex("(?<=\\})(%|g|ml)\\b", RegexOption.IGNORE_CASE)
    private val IDENT_REGEX = Regex("\\b[A-Za-z][A-Za-z0-9_]*\\b")
    private val PUNCT_REGEX = Regex("[{}(),:]")

    private val KEYWORDS = setOf(
        "true", "false", "yes", "no", "on", "off",
        "blended", "layered", "amber", "orange", "blue", "magenta", "purple",
        "cyan", "crimson", "red", "yellow", "gold", "white", "emerald", "green",
        "hydrocarbon", "aqueous", "amphiphilic", "metal", "none", "immiscible"
    )

    private fun findCommentStart(line: String): Int {
        var inParens = false
        for (i in 0 until line.length - 1) {
            val c = line[i]
            if (c == '(') inParens = true
            else if (c == ')') inParens = false
            else if (!inParens && c == '/' && line[i + 1] == '/') {
                return i
            }
        }
        return -1
    }

    fun highlight(text: String): AnnotatedString {
        if (text.isEmpty()) return AnnotatedString("")
        val builder = AnnotatedString.Builder(text)
        var lineStart = 0
        val lines = text.split('\n')

        for (lineIdx in lines.indices) {
            val line = lines[lineIdx]
            val commentStart = findCommentStart(line)
            val codeEnd = if (commentStart >= 0) commentStart else line.length
            val code = line.substring(0, codeEnd)

            // 1. Punctuation / braces
            for (m in PUNCT_REGEX.findAll(code)) {
                builder.addStyle(
                    SpanStyle(color = COLOR_PUNCT),
                    lineStart + m.range.first,
                    lineStart + m.range.last + 1
                )
            }

            // 2. Identifiers (materials in their live color, booleans/keywords in mint)
            for (m in IDENT_REGEX.findAll(code)) {
                val startAbs = lineStart + m.range.first
                val endAbs = lineStart + m.range.last + 1
                val prevChar = if (m.range.first > 0) code[m.range.first - 1] else ' '
                if (prevChar == '@' || prevChar == '.' || prevChar == '#') continue

                val word = m.value
                val lower = word.lowercase()
                if (lower in KEYWORDS) {
                    builder.addStyle(
                        SpanStyle(color = COLOR_KEYWORD, fontWeight = FontWeight.Medium),
                        startAbs,
                        endAbs
                    )
                } else {
                    val matId = FluidesScriptParser.resolveMaterialId(word)
                    if (matId != null) {
                        builder.addStyle(
                            SpanStyle(
                                color = MaterialCatalog.readableNameColor(matId),
                                fontWeight = FontWeight.SemiBold
                            ),
                            startAbs,
                            endAbs
                        )
                    } else if (prevChar == '{' || prevChar == ',' || prevChar == ':' || prevChar == ' ') {
                        builder.addStyle(
                            SpanStyle(color = COLOR_UNKNOWN_MAT),
                            startAbs,
                            endAbs
                        )
                    }
                }
            }

            // 3. Numbers & Flameability XX/YY ratios
            for (m in NUMBER_RATIO_REGEX.findAll(code)) {
                builder.addStyle(
                    SpanStyle(color = COLOR_NUMBER, fontWeight = FontWeight.Medium),
                    lineStart + m.range.first,
                    lineStart + m.range.last + 1
                )
            }

            // 4. Units (% | g | ml) right after @maker{...}
            for (m in UNIT_AFTER_BRACE_REGEX.findAll(code)) {
                builder.addStyle(
                    SpanStyle(color = COLOR_UNIT, fontWeight = FontWeight.Bold),
                    lineStart + m.range.first,
                    lineStart + m.range.last + 1
                )
            }

            // 5. Hex color literals (#RRGGBB / #AARRGGBB) shown in their actual tinted pill
            for (m in HEX_COLOR_REGEX.findAll(code)) {
                val parsed = FluidesScriptParser.parseHexColor(m.value)
                val fg = if (parsed != null) ensureReadableOnDark(parsed) else COLOR_KEYWORD
                val bg = if (parsed != null) Color(parsed).copy(alpha = 0.22f) else Color.Transparent
                builder.addStyle(
                    SpanStyle(
                        color = fg,
                        background = bg,
                        fontWeight = FontWeight.SemiBold
                    ),
                    lineStart + m.range.first,
                    lineStart + m.range.last + 1
                )
            }

            // 6. Directives (@name:, @maker, @color:) & Block delimiters (@typ.*, @.fluides)
            for (m in DIRECTIVE_REGEX.findAll(code)) {
                builder.addStyle(
                    SpanStyle(color = COLOR_DIRECTIVE, fontWeight = FontWeight.SemiBold),
                    lineStart + m.range.first,
                    lineStart + m.range.last + 1
                )
            }
            for (m in BLOCK_HEADER_REGEX.findAll(code)) {
                builder.addStyle(
                    SpanStyle(color = COLOR_HEADER, fontWeight = FontWeight.Bold),
                    lineStart + m.range.first,
                    lineStart + m.range.last + 1
                )
            }

            // 7. Inline/line comments
            if (commentStart >= 0) {
                builder.addStyle(
                    SpanStyle(color = COLOR_COMMENT, fontStyle = FontStyle.Italic),
                    lineStart + commentStart,
                    lineStart + line.length
                )
            }

            lineStart += line.length + 1
        }
        return builder.toAnnotatedString()
    }

    private fun ensureReadableOnDark(argb: Int): Color {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val lum = 0.2126f * r + 0.7152f * g + 0.0722f * b
        val base = Color(argb)
        return when {
            lum < 0.02f -> Color(0xFFCBD5E1)
            lum < 0.35f -> androidx.compose.ui.graphics.lerp(base, Color.White, ((0.35f - lum) / (1f - lum)).coerceIn(0f, 0.75f))
            else -> base
        }
    }
}

