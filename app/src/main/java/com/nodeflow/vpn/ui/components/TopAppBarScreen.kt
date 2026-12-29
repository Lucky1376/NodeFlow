package com.nodeflow.vpn.ui.components

import android.annotation.SuppressLint
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp

@Composable
fun TopAppbarScreen(
    title: String,
    scrollProgress: Float,
    content: LazyListScope.() -> Unit
) {
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp

    val width by animateDpAsState(
        targetValue = lerp(screenWidth, 200.dp, scrollProgress)
    )

    val cornerRadius by animateDpAsState(
        targetValue = (50f * scrollProgress).dp
    )

    val topPadding by animateDpAsState(
        targetValue = (16f * scrollProgress).dp
    )

    Box(Modifier.fillMaxSize()) {

        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = topPadding)
                .width(width)
                .height(55.dp)
                .clip(RoundedCornerShape(cornerRadius)),
            color = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(title, style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}