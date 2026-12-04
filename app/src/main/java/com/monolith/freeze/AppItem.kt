package com.monolith.freeze

import android.graphics.drawable.Drawable

data class AppItem(
    val packageName: String,
    val label: String,
    val icon: Drawable,
    val isSystem: Boolean,
    val isFrozen: Boolean,
    val isInFreezeList: Boolean,
    val isProtected: Boolean
)
