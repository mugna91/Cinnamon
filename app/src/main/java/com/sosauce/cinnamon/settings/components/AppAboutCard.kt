package com.sosauce.cinnamon.settings.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.sosauce.cinnamon.core.ui.components.AppIcon
import com.sosauce.cinnamon.core.utils.SUPPORT_PAGE
import com.sosauce.nekobites.utils.appVersion

/**
 * NekoBites' AboutCard with the app's own icon: the library's draws the old pink one, its colors
 * can't be changed.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppAboutCard(
    appName: String,
    updateLink: String
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val colors = MaterialTheme.colorScheme

    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.surfaceContainer,
        contentColor = colors.onSurface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(10.dp)
        ) {
            AppIcon(size = 100.dp)
            Spacer(Modifier.padding(start = 5.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = appName,
                    style = MaterialTheme.typography.headlineMediumEmphasized
                )
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = CircleShape,
                    color = colors.onSurface.copy(alpha = 0.1f),
                    contentColor = colors.onSurface
                ) {
                    Text(
                        text = "v${context.appVersion}",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
            }
            FilledIconButton(
                onClick = { uriHandler.openUri(updateLink) },
                shapes = IconButtonDefaults.shapes()
            ) {
                Icon(
                    painter = painterResource(com.sosauce.nekobites.R.drawable.github),
                    contentDescription = null
                )
            }
            FilledIconButton(
                onClick = { uriHandler.openUri(SUPPORT_PAGE) },
                shapes = IconButtonDefaults.shapes()
            ) {
                Icon(
                    painter = painterResource(com.sosauce.nekobites.R.drawable.favorite_filled),
                    contentDescription = null
                )
            }
        }
    }
}
