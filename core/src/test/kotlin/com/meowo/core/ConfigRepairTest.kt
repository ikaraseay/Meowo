package com.meowo.core

import com.meowo.core.config.ConfigIssue
import com.meowo.core.config.ConfigResolver
import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.StringReader

/**
 * The repair of one broken configuration key.
 *
 * The old behaviour threw away a whole section because of one bad number, which is the opposite of
 * what the documentation promised: `spawn.warmup-seconds: 999` used to reset
 * `spawn.cooldown-seconds` too, and the operator was never told.
 */
class ConfigRepairTest {

    private fun resolver(shipped: String, operator: String): ConfigResolver =
        ConfigResolver(
            YamlConfiguration.loadConfiguration(StringReader(shipped)),
            YamlConfiguration.loadConfiguration(StringReader(operator)),
        )

    private val shipped = """
        spawn:
          warmup-seconds: 3
          cooldown-seconds: 30
          safety: true
    """.trimIndent()

    @Test fun `a broken key is restored on its own and the rest of the section survives`() {
        val resolver = resolver(
            shipped,
            """
            spawn:
              warmup-seconds: 999
              cooldown-seconds: 60
              safety: true
            """.trimIndent(),
        )

        val warmup = resolver.guard("spawn") {
            val value = resolver.int("spawn.warmup-seconds")
            require(value in 0..30) { "warmup must be 0..30" }
            value
        }
        val cooldown = resolver.guard("spawn") { resolver.int("spawn.cooldown-seconds") }

        assertEquals(3, warmup, "the broken key must come back as the shipped default")
        assertEquals(60, cooldown, "a key that was fine must keep the operator's value")
    }

    @Test fun `the operator is told which key was restored`() {
        val resolver = resolver(
            shipped,
            """
            spawn:
              warmup-seconds: 999
              cooldown-seconds: 60
            """.trimIndent(),
        )

        resolver.guard("spawn") {
            val warmup = resolver.int("spawn.warmup-seconds")
            require(warmup in 0..30) { "warmup must be 0..30" }
            warmup
        }

        assertTrue(
            resolver.issues.any { it.detail.contains("spawn.warmup-seconds") },
            "the repair must name the key it reset: ${resolver.issues}",
        )
    }

    @Test fun `a healthy section is left completely alone`() {
        val resolver = resolver(
            shipped,
            """
            spawn:
              warmup-seconds: 5
              cooldown-seconds: 60
              safety: false
            """.trimIndent(),
        )

        val warmup = resolver.guard("spawn") {
            val value = resolver.int("spawn.warmup-seconds")
            require(value in 0..30) { "warmup must be 0..30" }
            value
        }

        assertEquals(5, warmup, "a value inside the range is the operator's, not the shipped one")
        assertTrue(resolver.issues.none { it.kind == ConfigIssue.Kind.OUT_OF_RANGE })
    }

    @Test fun `one key that is enough is restored on its own`() {
        val resolver = resolver(
            shipped,
            """
            spawn:
              warmup-seconds: 20
              cooldown-seconds: 10
            """.trimIndent(),
        )

        val pair = resolver.guard("spawn") {
            val warmup = resolver.int("spawn.warmup-seconds")
            val cooldown = resolver.int("spawn.cooldown-seconds")
            require(warmup <= cooldown) { "warmup may not exceed the cooldown" }
            warmup to cooldown
        }

        assertEquals(3 to 10, pair, "restoring the warm-up alone is enough; the cooldown is the operator's")
    }

    @Test fun `two keys that are wrong together are both restored`() {
        val resolver = resolver(
            shipped,
            """
            spawn:
              warmup-seconds: 40
              cooldown-seconds: 80
            """.trimIndent(),
        )

        val pair = resolver.guard("spawn") {
            val warmup = resolver.int("spawn.warmup-seconds")
            val cooldown = resolver.int("spawn.cooldown-seconds")
            require(warmup <= cooldown) { "warmup may not exceed the cooldown" }
            require(cooldown <= 60) { "the cooldown may not exceed 60" }
            warmup to cooldown
        }

        assertEquals(3 to 30, pair, "neither broken key may survive")
    }
}
