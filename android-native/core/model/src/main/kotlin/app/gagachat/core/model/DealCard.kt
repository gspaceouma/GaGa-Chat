package app.gagachat.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.math.BigDecimal
import java.time.LocalDate
import java.util.Currency

/**
 * Versioned structured commercial note carried by a normal conversation message.
 *
 * Monetary and quantity values are strings so JSON transport never rounds them
 * through binary floating-point. This model does not represent an invoice,
 * payment instruction, escrow balance, or legally binding contract.
 */
@Serializable
data class DealCardPayload(
    @SerialName("schema_version") val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    @SerialName("deal_id") val dealId: String,
    val revision: Int = 1,
    @SerialName("item_name") val itemName: String,
    val description: String? = null,
    val quantity: String,
    val unit: String? = null,
    @SerialName("unit_price") val unitPrice: String,
    val currency: String,
    @SerialName("delivery_date") val deliveryDate: String? = null,
    val notes: String? = null,
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }

    /** Exact decimal multiplication; callers format the returned value for display. */
    fun totalPrice(): BigDecimal = BigDecimal(quantity).multiply(BigDecimal(unitPrice))
}

/** Append-only participant action against one immutable Deal Card revision. */
@Serializable
data class DealCardActivityEvent(
    @SerialName("event_id") val eventId: String,
    @SerialName("deal_id") val dealId: String,
    val revision: Int,
    val type: DealCardEventType,
    @SerialName("actor_id") val actorId: String,
    @SerialName("created_at") val createdAt: Long? = null,
)

@Serializable
enum class DealCardEventType {
    @SerialName("revision_proposed") REVISION_PROPOSED,
    @SerialName("revision_confirmed") REVISION_CONFIRMED,
    @SerialName("revision_declined") REVISION_DECLINED,
}

/** Deterministic, locale-independent validation before a card enters the outbox. */
object DealCardValidator {
    private val uuid = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[1-8][0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}$")
    private val decimal = Regex("^(0|[1-9][0-9]{0,11})(\\.[0-9]{1,4})?$")
    private val currencyCode = Regex("^[A-Z]{3}$")

    fun validate(card: DealCardPayload): List<String> = buildList {
        if (card.schemaVersion != DealCardPayload.CURRENT_SCHEMA_VERSION) add("Unsupported Deal Card schema version.")
        if (!uuid.matches(card.dealId)) add("Deal ID must be a UUID.")
        if (card.revision < 1) add("Revision must be a positive integer.")
        if (card.itemName.trim().isEmpty() || card.itemName.codePointCount(0, card.itemName.length) > 120) {
            add("Item name must contain 1–120 characters.")
        }
        if (card.description.codePointsOver(1_000)) add("Description is too long.")
        if (card.notes.codePointsOver(1_000)) add("Notes are too long.")
        if (card.unit.codePointsOver(24)) add("Unit is too long.")
        if (!decimal.matches(card.quantity) || runCatching { BigDecimal(card.quantity) <= BigDecimal.ZERO }.getOrDefault(true)) {
            add("Quantity must be a positive decimal with at most four fractional digits.")
        }
        if (!decimal.matches(card.unitPrice)) add("Unit price must be a non-negative decimal with at most four fractional digits.")
        if (!currencyCode.matches(card.currency) || card.currency == "XXX" || runCatching { Currency.getInstance(card.currency) }.isFailure) {
            add("Currency must be a supported ISO 4217 code.")
        }
        if (card.deliveryDate != null && runCatching { LocalDate.parse(card.deliveryDate) }.isFailure) {
            add("Delivery date must use ISO-8601 YYYY-MM-DD format.")
        }
    }

    private fun String?.codePointsOver(max: Int): Boolean =
        this != null && codePointCount(0, length) > max
}
