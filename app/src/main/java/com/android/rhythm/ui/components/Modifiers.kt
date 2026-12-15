package com.android.rhythm.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.Modifier

/**
 * Click, plus long click when given.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.combinedClickableCompat(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
): Modifier = when (onLongClick) {
    null -> clickable(onClick = onClick)
    else -> combinedClickable(onClick = onClick, onLongClick = onLongClick)
}
