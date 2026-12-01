package com.meowo.chat.infrastructure

import com.meowo.chat.domain.Mail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.sql.DriverManager
import java.util.UUID
import java.util.concurrent.TimeUnit

class MailNicknameTest {
    @Test fun `the mail schema keeps legacy rows and saves the sender nickname`(@TempDir folder: Path) {
        val path = folder.resolve("mail.db")
        val recipient = UUID.randomUUID()
        val sender = UUID.randomUUID()
        val legacy = Mail(UUID.randomUUID(), sender, "Sender", "Old mail", 1)
        DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
            connection.createStatement().use {
                it.execute(
                    "CREATE TABLE mail (id TEXT PRIMARY KEY, recipient TEXT, sender TEXT, sender_nm TEXT, " +
                        "body TEXT, sent_at INTEGER, is_read INTEGER, replied INTEGER)",
                )
            }
            connection.prepareStatement("INSERT INTO mail VALUES (?, ?, ?, ?, ?, 1, 0, 0)").use {
                it.setString(1, legacy.id.toString())
                it.setString(2, recipient.toString())
                it.setString(3, sender.toString())
                it.setString(4, legacy.fromName)
                it.setString(5, legacy.text)
                it.executeUpdate()
            }
        }
        val newMail = Mail(UUID.randomUUID(), sender, "Sender", "New mail", 2, nickname = "花开")
        MailStore(path).use { it.insert(newMail, recipient).get(5, TimeUnit.SECONDS) }
        MailStore(path).use {
            assertEquals(listOf(legacy, newMail), it.loadFor(recipient).get(5, TimeUnit.SECONDS))
        }
    }
}
