package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.domain.CastPortraitGate
import com.example.domain.PosterUrlUpgrader
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PerformanceTier

private val MonogramCenter = Color(0xFF1A1E2A)
private val MonogramEdge = Color(0xFF0A0C12)
private val MonogramRing = Color(0xFFC9D1DC)
private val MonogramText = Color(0xFFE7ECF3)
private val TopFaceAlignment = BiasAlignment(horizontalBias = 0f, verticalBias = -0.55f)

/**
 * Bespoke dark-luxury monogram fallback avatar:
 * deep obsidian/charcoal radial surface, razor-thin brushed-silver ring,
 * and crisp 1-2 uppercase initials. Ultra-lightweight in Eco-Vault.
 */
@Composable
fun MonogramAvatar(
    name: String,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val initials = remember(name) { CastPortraitGate.monogramInitials(name) }
    val isEcoVault = tier.activeTier == PerformanceTier.ECO_VAULT
    val fontSize = remember(size, initials.length) {
        val base = size.value * if (initials.length > 1) 0.32f else 0.38f
        base.coerceIn(11f, 26f).sp
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .then(
                if (isEcoVault) {
                    Modifier.background(Color(0xFF12151E))
                } else {
                    Modifier.background(
                        Brush.radialGradient(
                            colors = listOf(MonogramCenter, MonogramEdge)
                        )
                    )
                }
            )
            .border(
                width = 0.85.dp,
                color = MonogramRing.copy(alpha = if (isEcoVault) 0.28f else 0.42f),
                shape = CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initials,
            color = MonogramText,
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = fontSize,
            letterSpacing = 0.8.sp,
            maxLines = 1
        )
    }
}

/**
 * Circular portrait avatar with smart top-biased face centering so heads/eyes are never clipped,
 * falling back seamlessly to [MonogramAvatar] when missing, placeholder, or failed to load.
 */
@Composable
fun CastPortraitAvatar(
    name: String,
    imageUrl: String?,
    size: Dp,
    contentDescription: String? = name,
    requestWidthPx: Int = 342,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val verifiedUrl = remember(imageUrl, requestWidthPx) {
        imageUrl?.takeIf { CastPortraitGate.isValidPortraitUrl(it) }?.let {
            PosterUrlUpgrader.upgradeForWidth(it, requestWidthPx, isBackdrop = false)
        }
    }
    var loadFailed by remember(verifiedUrl) { mutableStateOf(false) }

    if (verifiedUrl == null || loadFailed) {
        MonogramAvatar(name = name, size = size, modifier = modifier)
    } else {
        val request = remember(context, verifiedUrl) {
            ImageRequest.Builder(context)
                .data(verifiedUrl)
                .crossfade(true)
                .build()
        }
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(MonogramEdge)
                .border(0.85.dp, MonogramRing.copy(alpha = 0.30f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                alignment = TopFaceAlignment,
                filterQuality = FilterQuality.High,
                onError = { loadFailed = true },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
