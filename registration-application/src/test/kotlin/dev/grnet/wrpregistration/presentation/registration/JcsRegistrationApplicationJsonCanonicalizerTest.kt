package dev.grnet.wrpregistration.presentation.registration

import org.junit.jupiter.api.Test
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import kotlin.test.assertEquals

class JcsRegistrationApplicationJsonCanonicalizerTest {
    private val jsonMapper = JsonMapper.builder().build()
    private val canonicalizer =
        JcsRegistrationApplicationJsonCanonicalizer()

    @Test
    fun `sorts object properties recursively`() {
        val value =
            json(
                """
                {
                  "1": {"f": {"f": "hi", "F": 5}, "\n": 56.0},
                  "10": {},
                  "": "empty",
                  "a": {},
                  "111": [{"e": "yes", "E": "no"}],
                  "A": {}
                }
                """.trimIndent(),
            )

        val result = canonicalizer.canonicalize(value)

        assertEquals(
            """{"":"empty","1":{"\n":56,"f":{"F":5,"f":"hi"}},"10":{},"111":[{"E":"no","e":"yes"}],"A":{},"a":{}}""",
            result,
        )
    }

    @Test
    fun `preserves array element order`() {
        val result =
            canonicalizer.canonicalize(
                json(
                    """
                    {
                      "items": [
                        {"z": 1, "a": 2},
                        {"b": 3, "a": 4}
                      ]
                    }
                    """.trimIndent(),
                ),
            )

        assertEquals(
            """{"items":[{"a":2,"z":1},{"a":4,"b":3}]}""",
            result,
        )
    }

    @Test
    fun `canonicalizes JSON numbers`() {
        val result =
            canonicalizer.canonicalize(
                json(
                    """
                    {
                      "numbers": [
                        333333333.33333329,
                        1E30,
                        4.50,
                        2e-3,
                        0.000000000000000000000000001
                      ]
                    }
                    """.trimIndent(),
                ),
            )

        assertEquals(
            """{"numbers":[333333333.3333333,1e+30,4.5,0.002,1e-27]}""",
            result,
        )
    }

    @Test
    fun `produces same output for different property order`() {
        val first =
            canonicalizer.canonicalize(
                json("""{"b":2,"a":1}"""),
            )
        val second =
            canonicalizer.canonicalize(
                json("""{"a":1,"b":2}"""),
            )

        assertEquals(first, second)
        assertEquals("""{"a":1,"b":2}""", first)
    }

    private fun json(value: String): JsonNode = jsonMapper.readTree(value)
}
