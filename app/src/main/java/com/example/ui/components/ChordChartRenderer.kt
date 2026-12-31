package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.chord.AccidentalSpelling
import com.example.domain.chord.ChartLine
import com.example.domain.chord.ChartToken
import com.example.domain.chord.ChordTransposer
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChordChartView(
    content: String,
    semitones: Int,
    originalKey: String,
    spelling: AccidentalSpelling,
    fontScale: Float = 1.0f,
    modifier: Modifier = Modifier
) {
    val lines = remember(content, semitones, originalKey, spelling) {
        ChordTransposer.parseChartLines(
            content = content,
            semitones = semitones,
            originalKey = originalKey,
            spelling = spelling
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        lines.forEach { line ->
            when (line) {
                is ChartLine.Blank -> {
                    Spacer(modifier = Modifier.height(4.dp))
                }
                is ChartLine.DocumentTitle -> {
                    Text(
                        text = line.title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = (17 * fontScale).sp,
                            lineHeight = (22 * fontScale).sp
                        ),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                    )
                }
                is ChartLine.SectionHeader -> {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = CircleShape,
                        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                    ) {
                        Text(
                            text = line.title,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontSize = (13.5f * fontScale).sp,
                                lineHeight = (18 * fontScale).sp
                            ),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
                        )
                    }
                }
                is ChartLine.LyricCue -> {
                    Text(
                        text = line.text,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = (13.5f * fontScale).sp,
                            lineHeight = (18 * fontScale).sp,
                            fontStyle = FontStyle.Italic
                        ),
                        color = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                    )
                }
                is ChartLine.Reference -> {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BookmarkBorder,
                                contentDescription = "Referencia",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size((15 * fontScale).dp)
                            )
                            Text(
                                text = line.label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontSize = (13 * fontScale).sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
                is ChartLine.MeasureRow -> {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(18.dp),
                        border = expressiveHairlineBorder(0.38f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (line.startsWithRepeat) {
                                Text(
                                    text = "||:",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = (17 * fontScale).sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.align(Alignment.CenterVertically)
                                )
                            }
                            line.bars.forEachIndexed { index, barTokens ->
                                if (index > 0 || line.hasLeadingBar) {
                                    Text(
                                        text = "|",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Normal,
                                        fontSize = (17 * fontScale).sp,
                                        color = MaterialTheme.colorScheme.outline,
                                        modifier = Modifier.align(Alignment.CenterVertically)
                                    )
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    barTokens.forEach { token ->
                                        when (token) {
                                            is ChartToken.Chord -> ChordChip(
                                                chord = token.display,
                                                beatAnnotation = token.beatAnnotation,
                                                fontScale = fontScale
                                            )
                                            is ChartToken.Text -> Text(
                                                text = token.value,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontSize = (15 * fontScale).sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                            if (line.endsWithRepeat) {
                                Text(
                                    text = ":||",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = (17 * fontScale).sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.align(Alignment.CenterVertically)
                                )
                                line.repeatMultiplier?.let { count ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier.align(Alignment.CenterVertically)
                                    ) {
                                        Text(
                                            text = count,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = (12 * fontScale).sp,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            } else if (line.hasTrailingBar) {
                                Text(
                                    text = "|",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Normal,
                                    fontSize = (17 * fontScale).sp,
                                    color = MaterialTheme.colorScheme.outline,
                                    modifier = Modifier.align(Alignment.CenterVertically)
                                )
                            }
                        }
                    }
                }
                is ChartLine.PlainText -> {
                    Text(
                        text = line.text,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = (14 * fontScale).sp
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ChordChip(
    chord: String,
    beatAnnotation: String?,
    fontScale: Float
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        val slashIdx = chord.indexOf('/')
        val isSlashChord = slashIdx > 0 && chord.getOrNull(slashIdx + 1)?.isLetter() == true
        if (isSlashChord) {
            val mainPart = chord.substring(0, slashIdx)
            val bassPart = chord.substring(slashIdx)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = mainPart,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = (16.5f * fontScale).sp,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = bassPart,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = (14f * fontScale).sp,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        } else {
            Text(
                text = chord,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = (16.5f * fontScale).sp,
                color = MaterialTheme.colorScheme.primary
            )
        }
        if (beatAnnotation != null) {
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer,
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(
                    text = beatAnnotation,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = (11f * fontScale).sp,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
        }
    }
}

@Composable
fun TranspositionControlCard(
    originalKey: String,
    semitones: Int,
    spelling: AccidentalSpelling,
    onStepSemitones: (Int) -> Unit,
    onSelectTargetKey: (String) -> Unit,
    onSelectSpelling: (AccidentalSpelling) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentKey = remember(originalKey, semitones, spelling) {
        ChordTransposer.transposeKeyName(originalKey, semitones, spelling)
    }
    val capoSuggestions = remember(currentKey) {
        ChordTransposer.suggestCapoShapes(currentKey)
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(26.dp),
        border = expressiveHairlineBorder(0.45f),
        tonalElevation = 0.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.transpose_key_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = currentKey,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("current_key_label")
                        )
                        val offsetLabel = when {
                            semitones > 0 -> "+$semitones st"
                            semitones < 0 -> "$semitones st"
                            else -> stringResource(R.string.transpose_original_label, originalKey)
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(50)
                        ) {
                            Text(
                                text = offsetLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (semitones != 0 || spelling != AccidentalSpelling.AUTO) {
                        TextButton(
                            onClick = onReset,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("reset_transpose_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RestartAlt,
                                contentDescription = stringResource(R.string.transpose_reset),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(text = "0")
                        }
                    }

                    FilledTonalIconButton(
                        onClick = { onStepSemitones(-1) },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("transpose_down_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = stringResource(R.string.transpose_semitone_down)
                        )
                    }

                    FilledTonalIconButton(
                        onClick = { onStepSemitones(1) },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("transpose_up_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.transpose_semitone_up)
                        )
                    }
                }
            }

            // Direct 12-key selector strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ChordTransposer.ALL_KEYS.forEach { keyCandidate ->
                    val normalizedCurrent = currentKey.removeSuffix("m").removeSuffix("min")
                    val candidateSemitone = ChordTransposer.parseNoteToSemitone(
                        keyCandidate.take(1),
                        keyCandidate.drop(1)
                    )
                    val currentSemitone = ChordTransposer.parseNoteToSemitone(
                        normalizedCurrent.take(1),
                        normalizedCurrent.drop(1)
                    )
                    val isSelected = candidateSemitone != null && candidateSemitone == currentSemitone
                    FilterChip(
                        selected = isSelected,
                        onClick = { onSelectTargetKey(keyCandidate) },
                        shape = CircleShape,
                        label = {
                            Text(
                                text = keyCandidate,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = isSelected,
                            borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier.testTag("key_chip_$keyCandidate")
                    )
                }
            }

            // Spelling preference + Capo suggestions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AccidentalSpelling.entries.forEach { mode ->
                    val selected = spelling == mode
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectSpelling(mode) },
                        shape = CircleShape,
                        label = {
                            Text(
                                text = mode.labelEs,
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier.testTag("spelling_chip_${mode.name.lowercase()}")
                    )
                }
                if (capoSuggestions.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(4.dp))
                    capoSuggestions.take(2).forEach { (fret, shape) ->
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            shape = RoundedCornerShape(50)
                        ) {
                            Text(
                                text = "${stringResource(R.string.transpose_capo_prefix)} $fret: $shape",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
