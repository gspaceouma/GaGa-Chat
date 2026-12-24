package app.gagachat.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Test

class DealCardValidatorTest {
    private fun validCard() = DealCardPayload(
        dealId = "123e4567-e89b-42d3-a456-426614174000",
        itemName = "Cotton fabric",
        quantity = "12.5000",
        unit = "meters",
        unitPrice = "3.2500",
        currency = "USD",
        deliveryDate = "2027-01-15",
    )

    @Test fun acceptsValidCardAndUsesExactDecimalArithmetic() {
        val card = validCard()
        assertTrue(DealCardValidator.validate(card).isEmpty())
        assertEquals("40.62500000", card.totalPrice().toPlainString())
    }

    @Test fun rejectsUnsupportedSchemaAndInvalidIdentifiers() {
        val errors = DealCardValidator.validate(validCard().copy(schemaVersion = 2, dealId = "not-a-uuid"))
        assertTrue(errors.any { it.contains("schema") })
        assertTrue(errors.any { it.contains("UUID") })
    }

    @Test fun rejectsZeroQuantityAndExponentNotation() {
        val zero = DealCardValidator.validate(validCard().copy(quantity = "0"))
        val exponent = DealCardValidator.validate(validCard().copy(unitPrice = "1e3"))
        assertTrue(zero.any { it.contains("Quantity") })
        assertTrue(exponent.any { it.contains("Unit price") })
    }

    @Test fun rejectsUnknownCurrencyAndMalformedDeliveryDate() {
        val errors = DealCardValidator.validate(validCard().copy(currency = "ZZZ", deliveryDate = "15/01/2027"))
        assertTrue(errors.any { it.contains("Currency") })
        assertTrue(errors.any { it.contains("Delivery date") })
    }

    @Test fun payloadRoundTripsWithoutChangingDecimalStrings() {
        val card = validCard().copy(quantity = "0.0001", unitPrice = "999999999999.9999")
        val json = Json.encodeToString(card)
        val decoded = Json.decodeFromString<DealCardPayload>(json)
        assertEquals(card, decoded)
        assertEquals("99999999.99999999", decoded.totalPrice().toPlainString())
    }

    @Test fun boundsTextFieldsByUnicodeCodePointCount() {
        val errors = DealCardValidator.validate(validCard().copy(itemName = "😀".repeat(121)))
        assertTrue(errors.any { it.contains("Item name") })
    }
}
