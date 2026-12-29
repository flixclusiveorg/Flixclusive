package com.flixclusive.feature.splashScreen.component

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.flixclusive.core.presentation.common.components.GradientCircularProgressIndicator
import com.flixclusive.core.presentation.mobile.theme.FlixclusiveTheme
import com.flixclusive.feature.splashScreen.TagSize
import kotlinx.coroutines.delay
import com.flixclusive.core.drawables.R as UiCommonR
import com.flixclusive.core.strings.R as LocaleR

@Stable
@Composable
internal fun getGradientColors() =
    listOf(
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.tertiary,
    )

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun LoadingTag(modifier: Modifier = Modifier) {
    val gradientColors = getGradientColors()

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
    ) {
        Tag()

        GradientCircularProgressIndicator(colors = gradientColors)
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun Tag() {
    val gradientColors = getGradientColors()

    Box(
        modifier = Modifier
    ) {
        Image(
            painter = painterResource(UiCommonR.drawable.flixclusive_tag),
            contentDescription = stringResource(id = LocaleR.string.flixclusive_tag_content_desc),
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .width(TagSize)
                .graphicsLayer(alpha = 0.99F)
                .drawWithCache {
                    onDrawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.linearGradient(colors = gradientColors),
                            blendMode = BlendMode.SrcAtop,
                        )
                    }
                },
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Preview
@Composable
private fun LoadingTagPreview() {
    var isLoading by remember { mutableStateOf(false) }

    LaunchedEffect(isLoading) {
        delay(3000L)
        isLoading = !isLoading
    }

    FlixclusiveTheme {
        Surface(
            modifier =
                Modifier
                    .fillMaxSize(),
        ) {
            LoadingTag()
        }
    }
}
