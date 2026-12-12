package app.gagachat.transport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class RegionalEndpointResolverTest {
    private val catalog = object : EndpointCatalog {
        override fun entries() = listOf(
            RegionalEndpoints(
                regionCode = "AP-SOUTHEAST-2",
                api = "https://api.staging.example",
                realtime = "https://realtime.staging.example",
                media = "https://media.staging.example",
                allowedHosts = setOf(
                    "api.staging.example",
                    "realtime.staging.example",
                    "media.staging.example",
                ),
                dataResidencyCode = "AU",
            ),
        )
        override fun preferredRegion() = "AP-SOUTHEAST-2"
    }

    @Test fun resolvesOnlyTheRequestedPurposeFromSelectedRegion() {
        assertEquals(
            "https://api.staging.example",
            RegionalEndpointResolver(catalog).resolve(EndpointPurpose.API),
        )
    }

    @Test fun rejectsUnknownRegionInsteadOfCrossRegionFallback() {
        val noMatch = object : EndpointCatalog {
            override fun entries() = catalog.entries()
            override fun preferredRegion() = "EU-WEST"
        }
        assertThrows(IllegalStateException::class.java) {
            RegionalEndpointResolver(noMatch).resolve(EndpointPurpose.API)
        }
    }

    @Test fun rejectsUnallowlistedHost() {
        val invalid = object : EndpointCatalog {
            override fun entries() = listOf(catalog.entries().single().copy(api = "https://evil.example"))
            override fun preferredRegion() = "AP-SOUTHEAST-2"
        }
        assertThrows(IllegalArgumentException::class.java) {
            RegionalEndpointResolver(invalid).resolve(EndpointPurpose.API)
        }
    }

    @Test fun rejectsHttpAndQueryStrings() {
        val http = object : EndpointCatalog {
            override fun entries() = listOf(catalog.entries().single().copy(api = "http://api.staging.example"))
            override fun preferredRegion() = "AP-SOUTHEAST-2"
        }
        assertThrows(IllegalArgumentException::class.java) {
            RegionalEndpointResolver(http).resolve(EndpointPurpose.API)
        }
        val query = object : EndpointCatalog {
            override fun entries() = listOf(catalog.entries().single().copy(api = "https://api.staging.example?target=other"))
            override fun preferredRegion() = "AP-SOUTHEAST-2"
        }
        assertThrows(IllegalArgumentException::class.java) {
            RegionalEndpointResolver(query).resolve(EndpointPurpose.API)
        }
    }
}
