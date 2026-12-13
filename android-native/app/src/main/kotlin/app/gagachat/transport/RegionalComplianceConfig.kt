package app.gagachat.transport

import java.nio.charset.StandardCharsets
import java.security.PublicKey
import java.util.Base64

/** Resolves only application-pinned policy signing keys. Never load trust keys from the policy response. */
fun interface RegionalPolicyTrustStore {
    fun trustedKey(keyId: String): PublicKey?
}

/** Server-issued regional policy. The server's signature_verified flag is informational only. */
data class RegionalComplianceConfig(
    val policyVersion: Long, val userRegion: String?, val dataResidencyRegion: String?,
    val deploymentRegion: String?, val permittedTransferRegions: Set<String>,
    val crossBorderTransfersAllowed: Boolean, val messageRetentionDays: Int?,
    val mediaRetentionDays: Int?, val pushProvider: String?, val storageRegion: String?,
    val signingKeyId: String?, val policySignature: String?, val signatureVerified: Boolean,
    val status: String, val issuedAtEpochSeconds: Long, val expiresAtEpochSeconds: Long,
) {
    /** Fail closed: the database boolean alone is never cryptographic proof. */
    fun validate(nowEpochSeconds: Long): Validation {
        val fields = validatePolicyFields(nowEpochSeconds)
        return if (fields == Validation.Valid)
            Validation.Invalid("No pinned regional-policy signing key was supplied.") else fields
    }

    fun validate(nowEpochSeconds: Long, trustStore: RegionalPolicyTrustStore): Validation {
        val fields = validatePolicyFields(nowEpochSeconds)
        if (fields != Validation.Valid) return fields
        val keyId = signingKeyId?.takeIf(String::isNotBlank)
            ?: return Validation.Invalid("Regional policy signing key ID is missing.")
        val key = trustStore.trustedKey(keyId)
            ?: return Validation.Invalid("Regional policy signing key is not pinned in this app version.")
        val signature = policySignature?.takeIf(String::isNotBlank)
            ?: return Validation.Invalid("Regional policy signature is missing.")
        if (!RegionalPolicySignatureVerifier.verify(canonicalPayload(), signature, key))
            return Validation.Invalid("Regional policy signature verification failed.")
        return Validation.Valid
    }

    /** Canonical v1 signing bytes; issuer must sign these exact UTF-8 bytes. */
    fun canonicalPayload(): ByteArray {
        fun encoded(value: String?): String = value?.toByteArray(StandardCharsets.UTF_8)
            ?.let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) } ?: "-"
        val fields = listOf(
            "policy_version" to policyVersion.toString(), "user_region" to userRegion,
            "data_residency_region" to dataResidencyRegion, "deployment_region" to deploymentRegion,
            "permitted_transfer_regions" to permittedTransferRegions.sorted().joinToString(","),
            "cross_border_transfers_allowed" to crossBorderTransfersAllowed.toString(),
            "message_retention_days" to messageRetentionDays?.toString(),
            "media_retention_days" to mediaRetentionDays?.toString(), "push_provider" to pushProvider,
            "storage_region" to storageRegion, "signing_key_id" to signingKeyId,
            "status" to status, "issued_at" to issuedAtEpochSeconds.toString(),
            "expires_at" to expiresAtEpochSeconds.toString(),
        )
        return buildString {
            append("gaga-regional-policy-v1\n")
            fields.forEach { (name, value) -> append(name).append('=').append(encoded(value)).append('\n') }
        }.toByteArray(StandardCharsets.UTF_8)
    }

    private fun validatePolicyFields(nowEpochSeconds: Long): Validation {
        if (status != "ACTIVE") return Validation.Incomplete("No active regional policy is assigned to this account.")
        if (policyVersion <= 0) return Validation.Invalid("Policy version must be positive.")
        if (expiresAtEpochSeconds <= issuedAtEpochSeconds) return Validation.Invalid("Policy expiry must follow issue time.")
        if (nowEpochSeconds < issuedAtEpochSeconds) return Validation.Invalid("Policy is not valid yet.")
        if (nowEpochSeconds >= expiresAtEpochSeconds) return Validation.Expired
        if (messageRetentionDays != null && messageRetentionDays < 1) return Validation.Invalid("Message retention must be positive.")
        if (mediaRetentionDays != null && mediaRetentionDays < 1) return Validation.Invalid("Media retention must be positive.")
        if (userRegion.isNullOrBlank() || dataResidencyRegion.isNullOrBlank() || deploymentRegion.isNullOrBlank() || storageRegion.isNullOrBlank())
            return Validation.Incomplete("The server has not configured data and storage residency.")
        if (!crossBorderTransfersAllowed && userRegion != dataResidencyRegion)
            return Validation.Invalid("Data residency conflicts with the no-cross-border policy.")
        if (!crossBorderTransfersAllowed && permittedTransferRegions.any { it != dataResidencyRegion })
            return Validation.Invalid("Transfer allow-list conflicts with the no-cross-border policy.")
        if (deploymentRegion != dataResidencyRegion && (!crossBorderTransfersAllowed || deploymentRegion !in permittedTransferRegions))
            return Validation.Invalid("The active deployment region is not permitted by the residency policy.")
        if (storageRegion != deploymentRegion && (!crossBorderTransfersAllowed || storageRegion !in permittedTransferRegions))
            return Validation.Invalid("The storage region is not permitted by the residency policy.")
        return Validation.Valid
    }

    sealed interface Validation {
        data object Valid : Validation
        data object Expired : Validation
        data class Invalid(val reason: String) : Validation
        data class Incomplete(val reason: String) : Validation
    }
}
