package com.convocraft.app.data.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatBackupCryptoTest {

    private val text = "Hello, this is a chat backup. ".repeat(50).toByteArray()

    @Test
    fun roundTripsWithTheRightPassword() {
        val file = ChatBackupCrypto.encrypt(text, "correct horse".toCharArray(), iterations = 1_000)
        assertTrue(ChatBackupCrypto.isBackup(file))
        assertArrayEquals(text, ChatBackupCrypto.decrypt(file, "correct horse".toCharArray()))
    }

    @Test(expected = ChatBackupCrypto.WrongPasswordException::class)
    fun wrongPasswordFailsCleanly() {
        val file = ChatBackupCrypto.encrypt(text, "correct horse".toCharArray(), iterations = 1_000)
        ChatBackupCrypto.decrypt(file, "wrong horse".toCharArray())
    }

    @Test(expected = ChatBackupCrypto.WrongPasswordException::class)
    fun tamperedHeaderIsDetected() {
        val file = ChatBackupCrypto.encrypt(text, "pw123456".toCharArray(), iterations = 1_000)
        file[10] = (file[10].toInt() xor 1).toByte() // inside the salt
        ChatBackupCrypto.decrypt(file, "pw123456".toCharArray())
    }

    @Test(expected = ChatBackupCrypto.NotABackupException::class)
    fun otherFilesAreRejected() {
        ChatBackupCrypto.decrypt("just some text file contents here, nothing more".toByteArray(), "x".toCharArray())
    }

    @Test
    fun eachExportUsesFreshSaltAndIv() {
        val a = ChatBackupCrypto.encrypt(text, "pw123456".toCharArray(), iterations = 1_000)
        val b = ChatBackupCrypto.encrypt(text, "pw123456".toCharArray(), iterations = 1_000)
        assertFalse(a.contentEquals(b))
    }
}
