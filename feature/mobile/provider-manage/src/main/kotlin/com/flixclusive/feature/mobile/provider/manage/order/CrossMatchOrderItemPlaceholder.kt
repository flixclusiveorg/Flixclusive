package com.flixclusive.feature.mobile.provider.manage.order

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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

@Composable
internal fun CrossMatchOrderItemPlaceholder(modifier: Modifier = Modifier) {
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
            .padding(horizontal = 15.dp),
    ) {
        Placeholder(
            elevation = Elevations.LEVEL_5,
            modifier = Modifier.size(20.dp),
        )

        Placeholder(
            elevation = Elevations.LEVEL_5,
            modifier = Modifier.size(40.dp),
        )

        Placeholder(
            elevation = Elevations.LEVEL_5,
            modifier = Modifier.size(width = 140.dp, height = 16.dp),
        )

        Spacer(modifier = Modifier.weight(1f))

        Placeholder(
            elevation = Elevations.LEVEL_5,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Preview
@Composable
private fun CrossMatchOrderItemPlaceholderPreview() {
    FlixclusiveTheme {
        Surface {
            CrossMatchOrderItemPlaceholder()
        }
    }
}
