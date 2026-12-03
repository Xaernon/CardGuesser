package com.example.cardguesser.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cardguesser.shared.generated.resources.Res
import cardguesser.shared.generated.resources.back
import cardguesser.shared.generated.resources.reason_category
import cardguesser.shared.generated.resources.reason_name
import cardguesser.shared.generated.resources.reason_obscure
import cardguesser.shared.generated.resources.reason_offensive
import cardguesser.shared.generated.resources.reason_other
import cardguesser.shared.generated.resources.reason_picture
import cardguesser.shared.generated.resources.report_back
import cardguesser.shared.generated.resources.report_comment
import cardguesser.shared.generated.resources.report_hint
import cardguesser.shared.generated.resources.report_pick_reason
import cardguesser.shared.generated.resources.report_privacy
import cardguesser.shared.generated.resources.report_queued
import cardguesser.shared.generated.resources.report_queued_hint
import cardguesser.shared.generated.resources.report_refused
import cardguesser.shared.generated.resources.report_refused_hint
import cardguesser.shared.generated.resources.report_send
import cardguesser.shared.generated.resources.report_sending
import cardguesser.shared.generated.resources.report_sent
import cardguesser.shared.generated.resources.report_sent_hint
import cardguesser.shared.generated.resources.report_title
import com.example.cardguesser.data.Category
import com.example.cardguesser.data.WordEntry
import com.example.cardguesser.game.WordResult
import com.example.cardguesser.platform.EmojiIcon
import com.example.cardguesser.report.MAX_REPORT_COMMENT
import com.example.cardguesser.report.ReportReason
import com.example.cardguesser.report.ReportSender
import com.example.cardguesser.report.SendResult
import com.example.cardguesser.report.buildReport
import com.example.cardguesser.ui.components.AppText
import com.example.cardguesser.ui.components.CircleButton
import com.example.cardguesser.ui.components.Glyph
import com.example.cardguesser.ui.components.GlyphIcon
import com.example.cardguesser.ui.components.PillButton
import com.example.cardguesser.ui.components.RemoteImage
import com.example.cardguesser.ui.components.pressable
import com.example.cardguesser.ui.theme.LocalFontFamily
import com.example.cardguesser.ui.theme.LocalPalette
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private val ReportReason.label: StringResource
    get() = when (this) {
        ReportReason.Name -> Res.string.reason_name
        ReportReason.Picture -> Res.string.reason_picture
        ReportReason.Obscure -> Res.string.reason_obscure
        ReportReason.Category -> Res.string.reason_category
        ReportReason.Offensive -> Res.string.reason_offensive
        ReportReason.Other -> Res.string.reason_other
    }

/** Lets players flag words of the round that was just played: pick words, say what's wrong, send. */
@Composable
fun ReportScreen(
    category: Category,
    results: List<WordResult>,
    gameLanguage: String,
    imagesEnabled: Boolean,
    sender: ReportSender,
    onBack: () -> Unit,
) {
    val palette = LocalPalette.current
    val words = remember(results) { results.map { it.entry }.distinctBy { it.name } }
    // ticked words -> chosen reason (null until one is picked)
    val picked = remember { mutableStateMapOf<String, ReportReason?>() }
    var comment by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var outcome by remember { mutableStateOf<SendResult?>(null) }
    val scope = rememberCoroutineScope()

    val ready = picked.isNotEmpty() && picked.values.all { it != null } && !sending

    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircleButton(Glyph.Back, stringResource(Res.string.back), onClick = onBack, size = 48.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                AppText(stringResource(Res.string.report_title), size = 26.sp, weight = FontWeight.Bold, maxLines = 1)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EmojiIcon(category.icon, 13.dp)
                    Spacer(Modifier.width(6.dp))
                    AppText(category.name, size = 14.sp, color = palette.textMuted, maxLines = 1)
                }
            }
        }

        val done = outcome
        if (done != null && done != SendResult.Limited) {
            Outcome(done, onBack)
            return@Column
        }

        Spacer(Modifier.height(12.dp))
        AppText(stringResource(Res.string.report_hint), size = 14.sp, weight = FontWeight.Medium, color = palette.textMuted)
        Spacer(Modifier.height(10.dp))

        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 12.dp),
        ) {
            items(words, key = { it.name }) { entry ->
                val ticked = entry.name in picked
                WordRow(
                    entry,
                    ticked = ticked,
                    reason = picked[entry.name],
                    showImage = imagesEnabled,
                    onToggle = { if (ticked) picked.remove(entry.name) else picked[entry.name] = null },
                    onReason = { picked[entry.name] = it },
                )
            }
            item {
                Spacer(Modifier.height(6.dp))
                CommentField(comment, onChange = { comment = it.take(MAX_REPORT_COMMENT) })
                Spacer(Modifier.height(10.dp))
                AppText(
                    stringResource(Res.string.report_privacy),
                    size = 12.sp,
                    weight = FontWeight.Medium,
                    color = palette.textMuted,
                    lineHeight = 16.sp,
                )
            }
        }

        if (done == SendResult.Limited) {
            AppText(
                stringResource(Res.string.report_refused_hint),
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                size = 13.sp,
                color = palette.danger,
                align = TextAlign.Center,
            )
        }
        // Opaque backing: the dimmed (disabled) button would otherwise show the theme's decorations through it.
        Box(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 16.dp).clip(CircleShape).background(palette.background)) {
        PillButton(
            stringResource(if (sending) Res.string.report_sending else Res.string.report_send),
            onClick = {
                sending = true
                val report = buildReport(
                    category.id, category.name, gameLanguage,
                    picked.mapValues { it.value ?: ReportReason.Other }, comment,
                )
                scope.launch {
                    outcome = sender.send(report)
                    sending = false
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = ready,
            padding = PaddingValues(horizontal = 12.dp, vertical = 16.dp),
        )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WordRow(
    entry: WordEntry,
    ticked: Boolean,
    reason: ReportReason?,
    showImage: Boolean,
    onToggle: () -> Unit,
    onReason: (ReportReason) -> Unit,
) {
    val palette = LocalPalette.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(palette.surface.copy(alpha = if (ticked) 1f else 0.6f)),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .pressable(role = Role.Checkbox, onClick = onToggle)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(if (ticked) palette.accent else palette.surfaceHigh),
                contentAlignment = Alignment.Center,
            ) {
                if (ticked) GlyphIcon(Glyph.Check, palette.onAccent, size = 15.dp)
            }
            Spacer(Modifier.width(12.dp))
            val image = entry.image
            if (showImage && image != null) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(palette.background)) {
                    RemoteImage(image, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
                Spacer(Modifier.width(12.dp))
            }
            AppText(entry.name, modifier = Modifier.weight(1f), size = 18.sp, weight = FontWeight.Bold, maxLines = 2)
        }
        AnimatedVisibility(ticked) {
            Column(Modifier.padding(start = 14.dp, end = 10.dp, bottom = 12.dp)) {
                AppText(
                    stringResource(Res.string.report_pick_reason),
                    size = 13.sp,
                    weight = FontWeight.Medium,
                    color = if (reason == null) palette.accent else palette.textMuted,
                )
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ReportReason.entries.forEach { r ->
                        val on = r == reason
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .background(if (on) palette.accent else palette.surfaceHigh)
                                .pressable(role = Role.RadioButton, onClick = { onReason(r) })
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        ) {
                            AppText(
                                stringResource(r.label),
                                size = 13.sp,
                                weight = FontWeight.Bold,
                                color = if (on) palette.onAccent else palette.text,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentField(value: String, onChange: (String) -> Unit) {
    val palette = LocalPalette.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(palette.surface)
            .border(1.dp, palette.surfaceHigh, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppText(stringResource(Res.string.report_comment), Modifier.weight(1f), size = 13.sp, color = palette.textMuted)
            AppText("${value.length}/$MAX_REPORT_COMMENT", size = 12.sp, color = palette.textMuted)
        }
        Spacer(Modifier.height(4.dp))
        BasicTextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            textStyle = TextStyle(
                fontFamily = LocalFontFamily.current,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = palette.text,
            ),
            cursorBrush = SolidColor(palette.accent),
            maxLines = 4,
        )
    }
}

@Composable
private fun Outcome(result: SendResult, onBack: () -> Unit) {
    val palette = LocalPalette.current
    val (title, hint, good) = when (result) {
        SendResult.Sent -> Triple(Res.string.report_sent, Res.string.report_sent_hint, true)
        SendResult.Queued -> Triple(Res.string.report_queued, Res.string.report_queued_hint, true)
        else -> Triple(Res.string.report_refused, Res.string.report_refused_hint, false)
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 360.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(72.dp).clip(CircleShape).background(if (good) palette.success else palette.danger),
                contentAlignment = Alignment.Center,
            ) {
                GlyphIcon(if (good) Glyph.Check else Glyph.Cross, Color.White, size = 30.dp, stroke = 4.dp)
            }
            Spacer(Modifier.height(18.dp))
            AppText(stringResource(title), size = 24.sp, weight = FontWeight.Bold, align = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            AppText(stringResource(hint), size = 15.sp, weight = FontWeight.Medium, color = palette.textMuted, align = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            PillButton(stringResource(Res.string.report_back), onClick = onBack)
        }
    }
}
