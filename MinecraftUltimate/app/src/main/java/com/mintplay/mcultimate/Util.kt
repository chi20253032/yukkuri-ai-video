package com.mintplay.mcultimate

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged

fun Modifier.onSizeChangedCompat(cb: (Int) -> Unit): Modifier = this.onSizeChanged { cb(it.width.coerceAtLeast(1)) }
