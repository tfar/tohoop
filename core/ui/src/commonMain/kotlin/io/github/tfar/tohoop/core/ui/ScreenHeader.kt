package io.github.tfar.tohoop.core.ui

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.ui.resources.Res
import io.github.tfar.tohoop.core.ui.resources.ic_expand_more
import org.jetbrains.compose.resources.painterResource

/**
 * Top bar of a screen: optional navigation slot, a title (a heading for screen readers), an
 * optional status line, and actions. It pads itself for the status bar (edge-to-edge).
 * With [onTitleClick], the title is a button with a menu arrow; [titleMenu] shows its menu.
 */
@Composable
public fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    navigation: @Composable () -> Unit = {},
    onTitleClick: (() -> Unit)? = null,
    /** What the title button does, for screen readers, for example "Shared folders". */
    titleClickLabel: String? = null,
    titleMenu: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    Surface(color = MaterialTheme.colorScheme.surface, modifier = modifier) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(
                            WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                        ),
                    ).heightIn(min = 64.dp)
                    .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            navigation()
            Column(
                Modifier
                    .weight(1f)
                    .then(
                        if (onTitleClick !=
                            null
                        ) {
                            Modifier.clickable(
                                onClickLabel = titleClickLabel,
                                role = Role.Button,
                                onClick = onTitleClick,
                            )
                        } else {
                            Modifier
                        },
                    ).padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Box {
                    TitleText(title, withMenuArrow = onTitleClick != null)
                    titleMenu()
                }
                if (subtitle != null) {
                    // A new status cross-fades instead of jumping (ADR-0023).
                    Crossfade(
                        subtitle,
                        animationSpec = LocalMotion.current.defaultEffects(),
                        label = "subtitle",
                    ) { text ->
                        Text(
                            text,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
            }
            actions()
        }
    }
}

/** One line: many header actions must not push the title out. */
@Composable
private fun TitleText(
    title: String,
    withMenuArrow: Boolean,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).semantics { heading() },
        )
        if (withMenuArrow) Icon(painterResource(Res.drawable.ic_expand_more), contentDescription = null)
    }
}
