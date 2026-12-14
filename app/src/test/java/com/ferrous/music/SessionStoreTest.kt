package com.ferrous.music
import org.junit.Test
import org.junit.Assert.*

class SessionStoreTest {
    @Test fun encryptedBackupRejectsCorruption() {
        val bytes=BackupCipher.pack("sample-pass","Library")
        assertEquals("Library",BackupCipher.unpack("sample-pass",bytes))
        bytes[30]=(bytes[30].toInt() xor 1).toByte()
        assertTrue(runCatching { BackupCipher.unpack("sample-pass",bytes) }.isFailure)
    }
    @Test fun resumeRoundTrip() {
        val t=Track("x","a","b","c","","demo","local",100000)
        val snap=SessionStore.Snapshot(t,listOf(t.copy(id="y")),PlayMode.SEARCH,t,42220)
        assertEquals(snap,SessionStore.decode(snap.encode()))
        assertNull(SessionStore.decode("broken"))
        val list=List(3000){t.copy(id=it.toString())}
        val key=SessionStore.put(list)
        assertEquals(list,SessionStore.take(key))
        assertTrue(SessionStore.take(key).isEmpty())
    }
    @Test fun blendEndpoints() {
        val picks=listOf(2,0,1)
        assertEquals(listOf(0,1,2),AiRanking.blend(picks,0))
        assertEquals(picks,AiRanking.blend(picks,100))
    }
}
