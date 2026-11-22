// Square Chess: the buddies' artwork is not open source and is not part of this repository.
// SPDX-License-Identifier: GPL-3.0-or-later
package com.dataespresso.squarechess

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Suppress("UNUSED_PARAMETER")
@Composable fun BuddyFigure(buddy: Buddy, outfit: Outfit, pose: BuddyPose, modifier: Modifier, mono: Boolean = false,
                            description: String? = null, animate: Boolean = true, trigger: Any? = null, tapToReplay: Boolean = false) {
    Spacer(modifier)
}
