package app.gagachat.transport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64

class RegionalComplianceConfigTest {
    private fun config(allowCrossBorder: Boolean = true, permitted: Set<String> = setOf("BD", "SG"),
        expires: Long = 2_000, dataRegion: String? = "SG", storageRegion: String? = "SG") =
        RegionalComplianceConfig(1, "BD", dataRegion, "SG", permitted, allowCrossBorder,
            365, 90, "fcm", storageRegion, "gaga-regional-v1", "signed-payload", true,
            "ACTIVE", 1_000, expires)

    private fun signed(policy: RegionalComplianceConfig, key: java.security.PrivateKey): RegionalComplianceConfig {
        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(key); signer.update(policy.canonicalPayload())
        return policy.copy(policySignature = Base64.getEncoder().encodeToString(signer.sign()))
    }

    @Test fun serverBooleanAloneCannotValidatePolicy() {
        assertTrue(config().validate(1_500) is RegionalComplianceConfig.Validation.Invalid)
    }
    @Test fun locallyVerifiedPinnedKeyPasses() {
        val pair = KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()
        val policy = signed(config(), pair.private)
        val trust = RegionalPolicyTrustStore { id -> if (id == "gaga-regional-v1") pair.public else null }
        assertEquals(RegionalComplianceConfig.Validation.Valid, policy.validate(1_500, trust))
    }
    @Test fun unknownKeyIdIsRejected() {
        val pair = KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()
        val policy = signed(config(), pair.private)
        assertTrue(policy.validate(1_500, RegionalPolicyTrustStore { null }) is RegionalComplianceConfig.Validation.Invalid)
    }
    @Test fun tamperedPolicyIsRejected() {
        val pair = KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()
        val policy = signed(config(), pair.private).copy(messageRetentionDays = 30)
        assertTrue(policy.validate(1_500, RegionalPolicyTrustStore { pair.public }) is RegionalComplianceConfig.Validation.Invalid)
    }
    @Test fun expiredPolicyIsRejectedBeforeSignatureCheck() {
        assertEquals(RegionalComplianceConfig.Validation.Expired, config(expires = 1_400).validate(1_500))
    }
    @Test fun missingResidencyIsNotTreatedAsCompliant() {
        assertTrue(config(dataRegion = null).validate(1_500) is RegionalComplianceConfig.Validation.Incomplete)
    }
    @Test fun noCrossBorderPolicyRejectsForeignAllowList() {
        assertTrue(config(allowCrossBorder = false, permitted = setOf("SG", "BD"))
            .validate(1_500) is RegionalComplianceConfig.Validation.Invalid)
    }
}
