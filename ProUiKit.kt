package com.example.dz_diag

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ═══════════════════════════════════════════════════════════════════════════════
//  THÈME  — GARAGE INDUSTRIEL AMBER
//  Ambiance : atelier mécanique pro, orange brûlé, acier sombre, LED ambrée
// ═══════════════════════════════════════════════════════════════════════════════

object ProColors {
    // ── Fonds ────────────────────────────────────────────────────────────────
    val BgTop    = Color(0xFF0F0D0A)   // noir charbon
    val BgBottom = Color(0xFF17130D)   // brun très sombre
    val Bg       = BgTop

    // ── Surfaces ─────────────────────────────────────────────────────────────
    val Card     = Color(0xFF1C1914)   // acier sombre
    val CardHigh = Color(0xFF252018)   // card surélevée
    val Stroke   = Color(0xFF2E2920)   // bordure subtile
    val StrokeHigh = Color(0xFF3D3628) // bordure active

    // ── Texte ─────────────────────────────────────────────────────────────────
    val Text     = Color(0xFFF5EDD8)   // blanc cassé chaud
    val Sub      = Color(0xFF8A7D68)   // gris brun

    // ── Accent principal — AMBER ORANGE ───────────────────────────────────────
    val Primary  = Color(0xFFE8860A)   // orange brûlé
    val PrimaryLight = Color(0xFFFFA333) // orange vif
    val Accent   = Color(0xFFFFCC44)   // amber doré

    // ── États ─────────────────────────────────────────────────────────────────
    val Good     = Color(0xFF4ADE80)   // vert LED
    val Warn     = Color(0xFFFFCC44)   // amber
    val Bad      = Color(0xFFFF4444)   // rouge
    val Info     = Color(0xFF38BDF8)   // bleu ciel

    // ── Gradients ─────────────────────────────────────────────────────────────
    val GradientBg = Brush.verticalGradient(listOf(BgTop, BgBottom))
    val GradientCard = Brush.linearGradient(
        listOf(Color(0xFF221E17), Color(0xFF1A1712))
    )
    val GradientPrimary = Brush.linearGradient(
        listOf(Color(0xFFE8860A), Color(0xFFFF6B00))
    )
    val GradientDanger = Brush.linearGradient(
        listOf(Color(0xFFFF4444), Color(0xFFCC2200))
    )
}

// ═══════════════════════════════════════════════════════════════════════════════
//  FOND APP
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun ProBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ProColors.GradientBg)
    ) { content() }
}

// ═══════════════════════════════════════════════════════════════════════════════
//  HEADER
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun ProHeader(
    title: String,
    statusText: String,
    statusColor: Color,
    rightAction: @Composable (() -> Unit)? = null
) {
    // Ligne de séparation dorée en bas du header
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                drawLine(
                    color = ProColors.Stroke,
                    start = Offset(0f, size.height),
                    end = Offset(size.width, size.height),
                    strokeWidth = 1f
                )
            }
            .padding(horizontal = 18.dp, vertical = 16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {

            // Logo / titre
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {

                    // Icône "moteur" à gauche du titre
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(ProColors.Primary.copy(0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.CarRepair, contentDescription = null,
                            tint = ProColors.Primary, modifier = Modifier.size(18.dp))
                    }

                    Text(
                        text = title,
                        color = ProColors.Text,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 22.sp,
                        letterSpacing = 1.5.sp
                    )
                }

                Spacer(Modifier.height(6.dp))

                // Badge statut
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(RoundedCornerShape(50))
                            .background(statusColor)
                    )
                    Text(
                        statusText,
                        color = statusColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            rightAction?.invoke()
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
//  SECTION TITLE
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun ProSectionTitle(title: String, subtitle: String) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Barre verticale orange
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(16.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(ProColors.Primary)
            )
            Text(
                text = title.uppercase(),
                color = ProColors.Text,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.5.sp,
                fontFamily = FontFamily.Monospace
            )
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = subtitle,
            color = ProColors.Sub,
            fontSize = 11.sp
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
//  MODULE CARD  — refonte complète
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun ProModuleCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    badge: String? = null,
    accent: Color = ProColors.Primary,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(ProColors.Card)
            .border(
                width = 1.dp,
                color = ProColors.Stroke,
                shape = shape
            )
            .clickable { onClick() }
    ) {
        // Ligne colorée gauche
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(accent.copy(0.9f), accent.copy(0.2f))
                    )
                )
        )

        Row(
            modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Icône
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(accent.copy(0.12f))
                    .border(1.dp, accent.copy(0.25f), RoundedCornerShape(13.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(24.dp)
                )
            }

            Spacer(Modifier.width(14.dp))

            Column(Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        title,
                        color = ProColors.Text,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    if (!badge.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(accent.copy(0.18f))
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        ) {
                            Text(
                                badge,
                                color = accent,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.5.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(subtitle, color = ProColors.Sub, fontSize = 12.sp)
            }

            // Chevron
            Icon(
                Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = ProColors.Sub.copy(0.6f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
//  QUICK ACTIONS ROW
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun ProQuickActionsRow(
    actions: List<Triple<String, ImageVector, () -> Unit>>,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        actions.forEach { (label, icon, onClick) ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ProColors.Card)
                    .border(1.dp, ProColors.Stroke, RoundedCornerShape(12.dp))
                    .clickable { onClick() }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(icon, contentDescription = null,
                        tint = ProColors.Primary, modifier = Modifier.size(20.dp))
                    Text(label, color = ProColors.Sub, fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold, letterSpacing = 0.3.sp)
                }
            }
        }
    }
}