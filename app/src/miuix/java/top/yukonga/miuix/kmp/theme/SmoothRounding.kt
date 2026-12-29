// Copyright 2025, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package top.yukonga.miuix.kmp.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// 改动：本机没有 com.kyant.shapes（平滑圆角），一律用普通圆角，并去掉 LocalSmoothRounding 开关

/**
 * Returns a [RoundedCornerShape].
 */
@Composable
fun miuixShape(cornerRadius: Dp): Shape {
    return remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
}

/**
 * Returns a [CircleShape].
 */
@Composable
fun miuixCapsuleShape(): Shape = CircleShape

/**
 * Returns a [RoundedCornerShape] with individual corner radii.
 */
@Composable
fun miuixUnevenShape(
    topStart: Dp = 0.dp,
    topEnd: Dp = 0.dp,
    bottomEnd: Dp = 0.dp,
    bottomStart: Dp = 0.dp,
): Shape {
    return remember(topStart, topEnd, bottomEnd, bottomStart) {
        RoundedCornerShape(
            topStart = topStart,
            topEnd = topEnd,
            bottomEnd = bottomEnd,
            bottomStart = bottomStart,
        )
    }
}
