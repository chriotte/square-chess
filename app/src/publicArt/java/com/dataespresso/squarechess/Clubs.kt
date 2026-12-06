// Square Chess, open source build: clubs and groups are in the Play Store app only (they need the
// website's private clubs service). This build is offline and never shows them.
// SPDX-License-Identifier: GPL-3.0-or-later
package com.dataespresso.squarechess

import androidx.compose.runtime.Composable

@Suppress("UNUSED_PARAMETER")
@Composable fun ClubsScreen(sync: SyncManager, signedIn: Boolean, managed: Boolean, startAt: String?, onExit: () -> Unit, onSignIn: () -> Unit,
                            onStart: (ClubStart) -> Unit, onChallenge: (String, Long) -> Unit) {
}
