package com.example.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.domain.EmblemKind

/**
 * Displays an official cached TMDB/AniList franchise logo badge (replacing the monogram icon),
 * falling back seamlessly to NovaEmblemBadge when no logo is available or offline.
 */
@Composable
fun FranchiseLogoBadge(
    franchiseName: String,
    logoUrl: String?,
    emblem: EmblemKind,
    monogram: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
    height: Dp = 38.dp
) {
    var failed by remember(logoUrl) { mutableStateOf(false) }
    val showRemoteLogo = !logoUrl.isNullOrBlank() && !failed

    if (!showRemoteLogo) {
        NovaEmblemBadge(
            emblem = emblem,
            monogram = monogram,
            accentColor = accentColor,
            modifier = modifier,
            size = height
        )
        return
    }

    val shape = RoundedCornerShape((height.value * 0.28f).dp)
    Box(
        modifier = modifier
            .height(height)
            .widthIn(min = height, max = 96.dp)
            .clip(shape)
            .background(
                Brush.radialGradient(
                    listOf(
                        accentColor.copy(alpha = 0.22f),
                        Color(0xFF0E0E16)
                    )
                )
            )
            .border(1.dp, accentColor.copy(alpha = 0.42f), shape)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(logoUrl)
                .crossfade(180)
                .build(),
            contentDescription = "$franchiseName logo",
            contentScale = ContentScale.Fit,
            onError = { failed = true },
            modifier = Modifier.fillMaxSize()
        )
    }
}
