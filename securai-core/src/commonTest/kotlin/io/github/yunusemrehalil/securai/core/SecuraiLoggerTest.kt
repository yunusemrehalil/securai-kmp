package io.github.yunusemrehalil.securai.core

import kotlin.test.Test
import kotlin.test.assertEquals

class SecuraiLoggerTest {
    @Test
    fun noneDiscardsMessagesWithoutThrowing() {
        SecuraiLogger.None.log("ignored")
    }

    @Test
    fun customLoggerReceivesMessages() {
        val received = mutableListOf<String>()
        val logger = SecuraiLogger { received += it }

        logger.log("hello")

        assertEquals(listOf("hello"), received)
    }
}
