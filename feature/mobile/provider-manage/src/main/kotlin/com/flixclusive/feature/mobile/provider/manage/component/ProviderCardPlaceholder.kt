package com.flixclusive.feature.mobile.provider.manage.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.flixclusive.core.presentation.common.extensions.shimmerEffect
import com.flixclusive.core.presentation.common.theme.Elevations
import com.flixclusive.core.presentation.mobile.components.Placeholder
import com.flixclusive.core.presentation.mobile.theme.FlixclusiveTheme

private const val CAPABILITY_CHIPS = 3

@Composable
internal fun ProviderCardPlaceholder(modifier: Modifier = Modifier) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .shimmerEffect()
            .background(
                color = MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp),
                shape = CardDefaults.shape,
            ).fillMaxWidth()
            .height(70.dp)
            .padding(horizontal = 10.dp),
    ) {
        Placeholder(
            elevation = Elevations.LEVEL_5,
            modifier = Modifier.size(40.dp),
        )

        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
        ) {
            Placeholder(
                elevation = Elevations.LEVEL_5,
                modifier = Modifier.size(width = 130.dp, height = 16.dp),
            )

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(CAPABILITY_CHIPS) {
                    Placeholder(
                        elevation = Elevations.LEVEL_5,
                        modifier = Modifier.size(width = 50.dp, height = 14.dp),
                    )
                }
            }
        }

        Placeholder(
            elevation = Elevations.LEVEL_5,
            modifier = Modifier.size(20.dp),
        )

        Placeholder(
            elevation = Elevations.LEVEL_5,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Preview
@Composable
private fun ProviderCardPlaceholderPreview() {
    FlixclusiveTheme {
        Surface {
            ProviderCardPlaceholder()
        }
    }
}
