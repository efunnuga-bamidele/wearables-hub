package dev.wearhub.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64
import java.util.UUID

class BridgeTest {
    private val id = UUID.fromString("00112233-4455-6677-8899-aabbccddeeff")
    private val keys = SessionKeys(id, ByteArray(32) { it.toByte() })
    private fun setup(text: String) =
        "wearhub-relay:" + Base64.getUrlEncoder().withoutPadding().encodeToString(text.toByteArray())

    @Test fun messagesRoundTripBothWays() {
        assertEquals("héllo", keys.openFromClaude(keys.sealFromClaude("héllo")))
        assertEquals("reply", keys.openFromPhone(keys.sealForClaude("reply")))
    }

    @Test fun changedOrReflectedMessagesAreRejected() {
        val body = keys.sealFromClaude("status")
        val changed = body.dropLast(5) + (if (body[body.length - 5] == 'A') 'B' else 'A') + body.takeLast(4)
        assertThrows(Exception::class.java) { keys.openFromClaude(changed) }
        assertThrows(Exception::class.java) { keys.openFromClaude(keys.sealForClaude("status")) }
        assertThrows(Exception::class.java) { SessionKeys.create().openFromClaude(body) }
    }

    @Test fun relayTokenDoesNotRevealTheSecret() {
        assertFalse(keys.code.contains(keys.token))
        assertTrue(keys.token.length >= 40)
    }

    /** The desk tool in tools/bridge.py must agree with these values. */
    @Test fun matchesTheDeskTool() {
        assertEquals("n7ICFSIxIrQcTUzctQ7HzPDKVdm5SqoNGHxKn-RR0GE", keys.token)
        assertEquals("{\"n\":1,\"cmd\":\"hello\"}", keys.openFromClaude("AAAAAAAAAAAAAAAAEY5lNxzkZPVNrVwj3RGklx1euJCmeeWAfuDgBLnlRICgFYwj9A"))
    }

    @Test fun oldMessagesCannotBeReplayed() {
        val g = ReplayGuard()
        assertTrue(g.accept(1)); assertTrue(g.accept(3))
        assertFalse(g.accept(3)); assertFalse(g.accept(2)); assertFalse(g.accept(0))
    }

    @Test fun onlySupabaseAddressesAreAccepted() {
        val key = "sb_publishable_abcdefghijklmnop"
        assertNotNull(Relay.parse(setup("https://abcdefghijklmnopqrst.supabase.co|$key")))
        assertNull(Relay.parse(setup("http://abcdefghijklmnopqrst.supabase.co|$key")))
        assertNull(Relay.parse(setup("https://abcdefghijklmnopqrst.supabase.co.evil.com|$key")))
        assertNull(Relay.parse(setup("https://evil.com/abcdefghijklmnopqrst.supabase.co|$key")))
        assertNull(Relay.parse("rubbish"))
    }

    @Test fun pathsCannotLeaveTheFolder() {
        assertEquals(listOf("a", "b.txt"), Rules.path("/a//b.txt"))
        assertEquals(emptyList<String>(), Rules.path(""))
        assertNull(Rules.path("../x")); assertNull(Rules.path("a/../../x")); assertNull(Rules.path("a\\b"))
    }

    @Test fun updatesOnlyComeFromThisAppsReleases() {
        val sha = "a".repeat(64)
        assertEquals(
            "https://github.com/efunnuga-bamidele/wearables-hub/releases/download/v1.2.0/wearables-hub.apk",
            Rules.updateUrl("wearables-hub", "v1.2.0", sha),
        )
        assertNull(Rules.updateUrl("wearables-hub", "../../evil", sha)); assertNull(Rules.updateUrl("wearables-hub", "v1.2.0", "abc"))
        assertNull(Rules.updateUrl("other", "v1.2.0", sha))
    }

    @Test fun commandsThatChangeThePhoneAskFirst() {
        assertEquals(setOf(Command.FILES_ADD, Command.APP_UPDATE), Command.entries.filter { it.asksFirst }.toSet())
        assertNull(Command.of("shell"))
    }
}
