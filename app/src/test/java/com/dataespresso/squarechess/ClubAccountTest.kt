package com.dataespresso.squarechess

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Assert.*
import org.junit.Test

/** Accounts set up by a club: no mixing of a shared device's games into the account, and the club's unlock rule. */
class ClubAccountTest {
    // The open source build is offline (Edition.kt): these run in the Play Store build.
    @Before fun onlineEditionOnly() = assumeTrue(ONLINE)

    private val server = FakeSyncServer()
    private val account = AccountStore(MemoryPrefs())
    private val store = MemorySyncStore()
    private var unlockOn = true
    private fun manager() = SyncManager(account, store, SyncApi(server.url, 3_000), CoroutineScope(SupervisorJob() + Dispatchers.IO), debounceMs = 0).also {
        it.clearBases = { store.baseRecords.clear() }
        it.turnUnlockAllOff = { val was = unlockOn; unlockOn = false; was }
    }
    @After fun stop() = server.close()

    private fun redirectFor(url: String): String {
        val query = java.net.URI(url).rawQuery.split('&').associate { it.substringBefore('=') to java.net.URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        return "org.squarechess.app:/oauth?code=${server.issueCode(query.getValue("code_challenge"))}&state=${query.getValue("state")}"
    }
    private fun accountGame(id: String) = syncGame(id).toSyncData()

    @Test fun meDescribesClubAccountsAndTheirUnlockRule() {
        assertEquals(AccountInfo("ann", managed = true, clubUnlockOff = true),
            accountInfoFrom(JSONObject().put("username", "ann").put("managed", true).put("policy", JSONObject().put("unlockAll", false))))
        assertEquals(AccountInfo("bob"), accountInfoFrom(JSONObject().put("username", "bob")))
        assertFalse(accountInfoFrom(JSONObject().put("username", "c").put("policy", JSONObject())).clubUnlockOff)
    }

    @Test fun aClubAccountOnADeviceWithGamesAsksAndUploadsNothing() = runBlocking {
        server.managed = true
        server.put(SyncRecord.GAME, "theirs", 10, accountGame("theirs"))
        store.games["mine"] = syncGame("mine")
        store.level = 1300
        val m = manager()
        m.completeSignIn(redirectFor(m.startSignIn()), "Club tablet").join()
        assertTrue(m.state.value.confirmReplace)
        assertTrue(m.state.value.managed)
        assertFalse("Nothing from the device went up", "game:mine" in server.records)
        m.answerReplace(true).join()
        assertTrue(m.state.value.signedIn)
        assertFalse(m.state.value.confirmReplace)
        assertNull(store.games["mine"])
        assertNotNull(store.games["theirs"])
        assertNull("The device's training level is gone", store.level)
        assertFalse("game:mine" in server.records)
        assertFalse("kv:trainingLevel" in server.records)
    }

    @Test fun cancellingTheReplaceSignsOutAndKeepsTheDevicesGames() = runBlocking {
        server.managed = true
        store.games["mine"] = syncGame("mine")
        val m = manager()
        m.completeSignIn(redirectFor(m.startSignIn()), "d").join()
        m.answerReplace(false).join()
        assertFalse(m.state.value.signedIn)
        assertNull(account.token)
        assertNotNull(store.games["mine"])
        assertFalse("game:mine" in server.records)
    }

    @Test fun aClubAccountOnAnEmptyDeviceSignsInDirectly() = runBlocking {
        server.managed = true
        server.put(SyncRecord.GAME, "theirs", 10, accountGame("theirs"))
        val m = manager()
        m.completeSignIn(redirectFor(m.startSignIn()), "d").join()
        assertFalse(m.state.value.confirmReplace)
        assertTrue(m.state.value.signedIn && m.state.value.managed)
        assertNotNull(store.games["theirs"])
    }

    @Test fun signingOutCanRemoveTheAccountsData() = runBlocking {
        server.managed = true
        server.put(SyncRecord.GAME, "theirs", 10, accountGame("theirs"))
        val m = manager()
        m.completeSignIn(redirectFor(m.startSignIn()), "d").join()
        m.signOut(removeData = true).join()
        assertNull(account.token)
        assertTrue(store.games.isEmpty())
    }

    @Test fun ownAccountsStillSendTheirGames() = runBlocking {
        store.games["mine"] = syncGame("mine")
        val m = manager()
        m.completeSignIn(redirectFor(m.startSignIn()), "d").join()
        assertFalse(m.state.value.managed)
        assertTrue("game:mine" in server.records)
    }

    @Test fun theClubsUnlockRuleTurnsTheSwitchOffAndIsReadOnEachSync() = runBlocking {
        val m = manager()
        m.completeSignIn(redirectFor(m.startSignIn()), "d").join()
        assertFalse(m.clubUnlockOff)
        assertTrue(unlockOn)
        server.unlockOff = true
        m.syncNow().join()
        assertTrue(m.clubUnlockOff)
        assertFalse(unlockOn)
        server.unlockOff = false
        m.syncNow().join()
        assertFalse(m.clubUnlockOff)
    }
}
