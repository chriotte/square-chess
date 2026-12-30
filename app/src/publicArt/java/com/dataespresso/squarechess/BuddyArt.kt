// Square Chess, open source build: stand-ins for the buddies' artwork, which is not open source and
// ships only in the Play Store app. This build hides the Playroom and the Buddy pieces (see Edition.kt).
// SPDX-License-Identifier: GPL-3.0-or-later
package com.dataespresso.squarechess

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.github.bhlangonijr.chesslib.Piece

@Suppress("UNUSED_PARAMETER")
@Composable fun BuddyFigure(buddy: Buddy, outfit: Outfit, pose: BuddyPose, modifier: Modifier, mono: Boolean = false,
                            description: String? = null, animate: Boolean = true, trigger: Any? = null, tapToReplay: Boolean = false) {
    Spacer(modifier)
}

@Suppress("UNUSED_PARAMETER")
fun buddyDrawable(piece: Piece, eink: Boolean): Int = pieceDrawable(piece)

@Suppress("UNUSED_PARAMETER")
fun foodDrawable(piece: Piece, eink: Boolean): Int = pieceDrawable(piece)
