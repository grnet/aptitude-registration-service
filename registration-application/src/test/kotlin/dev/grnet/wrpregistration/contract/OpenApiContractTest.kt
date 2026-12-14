package dev.grnet.wrpregistration.contract

import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class OpenApiContractTest {
    private val mapper = JsonMapper.builder().build()

    @Test
    fun `reviewed OpenAPI document has the expected version`() {
        val document = loadDocument()

        assertEquals("3.1.0", document["openapi"]?.stringValue())
        assertEquals("0.6.1", document["info"]?.get("version")?.stringValue())
        assertEquals(
            "Entity Registration API",
            document["info"]?.get("title")?.stringValue(),
        )
    }

    @Test
    fun `contract contains the required public register paths`() {
        val paths = loadDocument()["paths"]

        assertNotNull(paths)
        assertNotNull(paths["/wrp"]?.get("get"))
        assertNotNull(paths["/wrp/{identifier}"]?.get("get"))
        assertNotNull(paths["/wrp/check-intended-use"]?.get("get"))
    }

    @Test
    fun `contract contains the unauthenticated registration endpoints`() {
        val paths = loadDocument()["paths"]

        assertNotNull(paths)
        assertNotNull(paths["/users"]?.get("post"))
        assertNotNull(paths["/codes/validate"]?.get("post"))
    }

    private fun loadDocument(): JsonNode {
        val resource =
            requireNotNull(
                javaClass.classLoader.getResourceAsStream("openapi.json"),
            ) {
                "OpenAPI contract resource openapi.json was not found in the proper location"
            }

        return resource.use(mapper::readTree)
    }
}
