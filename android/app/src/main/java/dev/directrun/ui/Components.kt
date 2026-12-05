@file:OptIn(ExperimentalMaterial3Api::class)

package dev.directrun.ui

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class Tone { NEUTRAL, POSITIVE, WARNING, DANGER, INFO, ACCENT }

@Composable
fun Tone.contentColor(): Color = when (this) {
    Tone.NEUTRAL -> Dusk.Muted
    Tone.POSITIVE -> Dusk.Accent
    Tone.WARNING -> Dusk.Apricot
    Tone.DANGER -> Dusk.DuskRose
    Tone.INFO -> Dusk.Ink2
    Tone.ACCENT -> Dusk.Accent
}

@Composable
fun Tone.containerColor(): Color = contentColor().copy(alpha = 0.12f)

/** A status word beside a small dot. Nothing is set in tracked capitals. */
@Composable
fun StatusWord(
    text: String,
    tone: Tone = Tone.NEUTRAL,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
) {
    val singleLine = maxLines == 1
    Row(
        modifier = modifier,
        verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
    ) {
        Box(
            Modifier
                .padding(top = if (singleLine) 0.dp else 6.dp)
                .size(6.dp)
                .clip(CircleShape)
                .background(tone.contentColor())
        )
        Spacer(Modifier.width(7.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = tone.contentColor(),
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Smoked glass with a lit top edge. No blur is claimed below Android 12. */
fun Modifier.glassSurface(
    shape: Shape = RoundedCornerShape(18.dp),
): Modifier = this
    .clip(shape)
    .background(Dusk.Glass, shape)
    .border(1.dp, Dusk.GlassEdge, shape)
    .drawBehind {
        drawLine(
            color = Dusk.GlassLit,
            start = Offset(0f, 1f),
            end = Offset(size.width, 1f),
            strokeWidth = 1.dp.toPx(),
        )
    }

@Composable
fun HeroBlock(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .glassSurface()
            .padding(horizontal = 20.dp, vertical = 22.dp),
        content = content,
    )
}

@Composable
fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    trailing: @Composable (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .glassSurface()
            .padding(contentPadding),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = Dusk.Muted,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(9.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (subtitle != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = Dusk.Muted,
                    )
                }
            }
            trailing?.invoke()
        }
        Spacer(Modifier.height(14.dp))
        content()
    }
}

@Composable
fun SectionHeader(
    title: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) {
                Text(actionLabel, color = Dusk.Accent)
            }
        }
    }
}

@Composable
fun ScreenHeader(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(4.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Dusk.Muted,
            )
        }
        trailing?.invoke()
    }
}

/**
 * A ruled row. The value uses tabular figures so columns of numbers align, and
 * a monospaced face only where the material is an address or a symbol.
 */
@Composable
fun LedgerRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    mono: Boolean = false,
    tone: Tone = Tone.NEUTRAL,
    showRule: Boolean = true,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = Dusk.Muted,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(16.dp))
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = if (mono) FontFamily.Monospace else null,
                    fontFeatureSettings = TabularFigures,
                    fontWeight = FontWeight.Medium,
                ),
                color = if (tone == Tone.NEUTRAL) Dusk.Ink else tone.contentColor(),
                modifier = Modifier.weight(1.35f),
            )
        }
        if (showRule) {
            HorizontalDivider(thickness = Dp.Hairline, color = Dusk.GlassRule)
        }
    }
}

@Composable
fun TallyRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    tone: Tone = Tone.NEUTRAL,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = Dusk.Muted,
                modifier = Modifier.weight(1f),
            )
            Text(
                value,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFeatureSettings = TabularFigures,
                ),
                color = if (tone == Tone.NEUTRAL) Dusk.Ink else tone.contentColor(),
            )
        }
        HorizontalDivider(thickness = Dp.Hairline, color = Dusk.GlassRule)
    }
}

@Composable
fun InfoBanner(
    title: String,
    message: String,
    tone: Tone,
    modifier: Modifier = Modifier,
    action: @Composable (() -> Unit)? = null,
) {
    val accent = tone.contentColor()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                drawLine(
                    color = accent,
                    start = Offset(0.5f, 0f),
                    end = Offset(0.5f, size.height),
                    strokeWidth = 2.dp.toPx(),
                )
            }
            .padding(start = 14.dp, top = 6.dp, bottom = 6.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = Dusk.Ink)
        Spacer(Modifier.height(4.dp))
        Text(message, style = MaterialTheme.typography.bodySmall, color = Dusk.Muted)
        if (action != null) {
            Spacer(Modifier.height(8.dp))
            action()
        }
    }
}

@Composable
fun EmptyPanel(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodySmall,
            color = Dusk.Muted,
            modifier = Modifier.padding(horizontal = 16.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(14.dp))
            TextButton(onClick = onAction) {
                Text(actionLabel, color = Dusk.Accent)
            }
        }
    }
}

@Composable
fun ClickableRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: ImageVector? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (leading != null) {
                Icon(
                    leading,
                    contentDescription = null,
                    tint = Dusk.Muted,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(11.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Dusk.Muted,
                )
            }
            if (trailing != null) {
                trailing()
            } else {
                Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = Dusk.Muted,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(thickness = Dp.Hairline, color = Dusk.GlassRule)
    }
}

/** Tabs are a ruled list with a dot, never boxed segments. */
@Composable
fun RuledTabs(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            labels.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                Row(
                    modifier = Modifier
                        .selectable(
                            selected = selected,
                            onClick = { onSelect(index) },
                            role = Role.Tab,
                        )
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(if (selected) 6.dp else 4.dp)
                            .clip(CircleShape)
                            .background(if (selected) Dusk.Accent else Dusk.Rule)
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) Dusk.Ink else Dusk.Muted,
                    )
                }
            }
        }
        HorizontalDivider(thickness = Dp.Hairline, color = Dusk.Rule)
    }
}

@Composable
fun OverlayScaffold(
    title: String,
    subtitle: String?,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Surface(color = Dusk.Paper) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.statusBarsPadding()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 58.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = Dusk.Ink,
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (subtitle != null) {
                            Text(
                                subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = Dusk.Muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        content = actions,
                    )
                    Spacer(Modifier.width(6.dp))
                }
                ThinDivider()
            }
            Box(Modifier.weight(1f)) {
                content(PaddingValues(0.dp))
            }
            Column(Modifier.navigationBarsPadding()) {
                bottomBar()
            }
        }
    }
}

@Composable
fun ThinDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        thickness = Dp.Hairline,
        color = Dusk.Rule,
    )
}

/** The system animator scale is the reduced-motion signal on Android. */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }
}

/** One reveal per screen at most, and none at all when motion is reduced. */
@Composable
fun Reveal(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (rememberReducedMotion()) {
        Box(modifier) { content() }
        return
    }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(durationMillis = 520, easing = FastOutSlowInEasing))
    }
    Box(
        modifier = modifier.graphicsLayer {
            alpha = progress.value
            translationY = (1f - progress.value) * 14.dp.toPx()
        }
    ) {
        content()
    }
}
