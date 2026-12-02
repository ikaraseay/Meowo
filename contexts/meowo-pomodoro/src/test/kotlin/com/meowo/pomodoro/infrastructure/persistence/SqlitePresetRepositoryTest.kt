package com.meowo.pomodoro.infrastructure.persistence

import com.meowo.pomodoro.domain.Preset
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.sql.DriverManager
import java.util.UUID
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

class SqlitePresetRepositoryTest {
    @TempDir lateinit var dir: Path

    private fun <T> java.util.concurrent.CompletableFuture<T>.await(): T = get(5, TimeUnit.SECONDS)

    private fun preset(id: String = UUID.randomUUID().toString(), name: String = "My preset") = Preset(
        id = id, name = name, icon = "CLOCK", enchanted = false,
        workSeconds = 1500, breakSeconds = 300, longBreakSeconds = 900, sessions = 2,
        builtin = false,
    )

    @Test fun `save insert and find round-trip`() {
        val owner = UUID.randomUUID()
        SqlitePresetRepository(dir.resolve("p.db")).use { repo ->
            val stored = repo.save(owner, "Tester", preset(), limit = 16).await()
            assertFalse(stored.builtin)
            val read = repo.find(owner, stored.id).await()
            assertEquals(stored, read)
        }
    }

    @Test fun `everyone returns each row's owner and owner name`() {
        val owner = UUID.randomUUID()
        val other = UUID.randomUUID()
        SqlitePresetRepository(dir.resolve("p.db")).use { repo ->
            repo.save(owner, "Tester", preset(), 16).await()
            repo.save(other, "Other", preset(), 16).await()

            val shared = repo.everyone().await()
            assertEquals(
                setOf("Tester" to owner, "Other" to other),
                shared.map { it.ownerName to it.owner }.toSet(),
            )
        }
    }

    @Test fun `a table written before owner names gets the column without losing rows`() {
        val path = dir.resolve("legacy.db")
        val owner = UUID.randomUUID()
        // The old schema: the same columns minus owner_name.
        DriverManager.getConnection("jdbc:sqlite:$path").use { legacy ->
            legacy.createStatement().use {
                it.execute(
                    """CREATE TABLE preset (
                        owner TEXT NOT NULL,
                        preset_id TEXT NOT NULL,
                        name TEXT NOT NULL,
                        icon TEXT NOT NULL,
                        enchanted INTEGER NOT NULL,
                        work_seconds INTEGER NOT NULL,
                        break_seconds INTEGER NOT NULL,
                        long_break_seconds INTEGER NOT NULL,
                        sessions INTEGER NOT NULL,
                        PRIMARY KEY(owner, preset_id)
                    )""",
                )
            }
            legacy.prepareStatement("INSERT INTO preset VALUES (?, ?, ?, ?, 0, 1500, 300, 900, 2)").use {
                it.setString(1, owner.toString())
                it.setString(2, "legacy-id")
                it.setString(3, "Legacy")
                it.setString(4, "CLOCK")
                it.executeUpdate()
            }
        }

        SqlitePresetRepository(path).use { repo ->
            // The old row survives, with an honest empty owner name.
            assertEquals(listOf(""), repo.everyone().await().map { it.ownerName })
            repo.save(owner, "Tester", preset(), 16).await()
            assertEquals("Tester", repo.everyone().await().first { it.preset.name != "Legacy" }.ownerName)
        }
    }

    @Test fun `save replaces existing preset with same id`() {
        val owner = UUID.randomUUID()
        SqlitePresetRepository(dir.resolve("p.db")).use { repo ->
            val first = repo.save(owner, "Tester", preset(), 16).await()
            val updated = repo.save(owner, "Tester", first.copy(name = "Renamed", workSeconds = 600), 16).await()
            assertEquals("Renamed", repo.find(owner, first.id).await()?.name)
            assertEquals(600, repo.find(owner, first.id).await()?.workSeconds)
            assertEquals(updated.id, first.id)
        }
    }

    @Test fun `delete returns true only when owner matches`() {
        val owner = UUID.randomUUID()
        val other = UUID.randomUUID()
        SqlitePresetRepository(dir.resolve("p.db")).use { repo ->
            val p = repo.save(owner, "Tester", preset(), 16).await()
            assertFalse(repo.delete(other, p.id).await())
            assertEquals(1, repo.all(owner).await().size)
            assertTrue(repo.delete(owner, p.id).await())
            assertEquals(0, repo.all(owner).await().size)
        }
    }

    @Test fun `limit is enforced per player and presets do not leak across owners`() {
        val owner = UUID.randomUUID()
        SqlitePresetRepository(dir.resolve("p.db")).use { repo ->
            repeat(3) { repo.save(owner, "Tester", preset(), 3).await() }
            assertTrue(repo.isFull(owner, 3).await())
            // The worker's refusal surfaces as the cause of the ExecutionException, matching the
            // economy repository tests.
            val rejected = assertThrows(ExecutionException::class.java) { repo.save(owner, "Tester", preset(), 3).await() }
            assertTrue(rejected.cause is IllegalStateException)
            // Another owner has their own quota.
            val other = UUID.randomUUID()
            assertFalse(repo.isFull(other, 3).await())
        }
    }

    @Test fun `editing a preset the player already has still works when they are at the limit`() {
        // The cap is on how many a player **has**, so renaming one of them must not be refused:
        // afterwards they still have exactly the same number. Counting every row made this fail
        // for a player who was full, and the player was told they had reached the limit.
        val owner = UUID.randomUUID()
        SqlitePresetRepository(dir.resolve("p.db")).use { repo ->
            val first = repo.save(owner, "Tester", preset(), 3).await()
            repo.save(owner, "Tester", preset(), 3).await()
            repo.save(owner, "Tester", preset(), 3).await()
            assertTrue(repo.isFull(owner, 3).await())

            val renamed = repo.save(owner, "Tester", first.copy(name = "Renamed"), 3).await()
            assertEquals("Renamed", repo.find(owner, first.id).await()?.name)
            assertEquals(3, repo.all(owner).await().size, "editing must not add a row")
            assertEquals(renamed.id, first.id)
        }
    }

    @Test fun `all returns empty for a new player`() {
        SqlitePresetRepository(dir.resolve("p.db")).use { repo ->
            assertEquals(emptyList<Preset>(), repo.all(UUID.randomUUID()).await())
        }
    }
}
