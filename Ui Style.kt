package com.example.dz_diag

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.SettingsInputAntenna
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

object AppColors {
    val Bg = Color(0xFFF3F6FB)          // fond clair comme Infocar
    val Card = Color.White
    val Stroke = Color(0xFFE6ECF5)
    val Primary = Color(0xFF0A84FF)     // bleu propre
    val Text = Color(0xFF0B1220)
    val SubText = Color(0xFF6B7280)
    val Banner = Color(0xFF0A2B66)      // bandeau bas
    val BannerBtn = Color(0xFF4B8BFF)
}

@Composable
fun AppBackground(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AppColors.Bg)
    ) { content() }
}

@Composable
fun TopBrandBar(
    title: String,
    onMenuClick: (() -> Unit)? = null,
    rightIcon: (@Composable (() -> Unit))? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onMenuClick != null) {
            IconButton(onClick = onMenuClick) {
                Icon(
                    imageVector = Icons.Filled.MoreVert, // ✅ remplace Menu
                    contentDescription = "Menu",
                    tint = AppColors.SubText
                )
            }
        } else {
            Spacer(Modifier.width(10.dp))
        }

        Spacer(Modifier.width(8.dp))
        Text(
            text = title,
            color = AppColors.Text,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.ExtraBold
        )

        Spacer(Modifier.weight(1f))

        if (rightIcon != null) rightIcon()
    }
}

@Composable
fun FeatureCard(
    title: String,
    icon: ImageVector,
    badgeText: String? = null,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(22.dp)

    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = AppColors.Card)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .border(1.dp, AppColors.Stroke, shape)
                .padding(12.dp)
        ) {
            if (badgeText != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .clip(RoundedCornerShape(12.dp))
                        .background(AppColors.Primary.copy(alpha = 0.12f))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        badgeText,
                        color = AppColors.Primary,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = AppColors.Primary,
                modifier = Modifier
                    .size(44.dp)
                    .align(Alignment.Center)
            )

            Text(
                text = title,
                color = AppColors.Text,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(bottom = 4.dp)
            )
        }
    }
}

@Composable
fun BottomConnectBanner(
    statusText: String,
    actionText: String,
    onAction: () -> Unit
) {
    val shape = RoundedCornerShape(18.dp)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = AppColors.Banner)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    statusText,
                    color = Color.White.copy(alpha = 0.9f),
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    actionText,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(Modifier.width(12.dp))

            FilledTonalButton(
                onClick = onAction,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = AppColors.BannerBtn,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.SettingsInputAntenna, // ✅ remplace Bluetooth
                    contentDescription = null
                )
                Spacer(Modifier.width(8.dp))
                Text("Connecter")
            }
        }
    }
}
