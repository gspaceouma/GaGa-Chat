package app.gagachat.feature.settings.backup

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupRestorePayloadInspectorTest {
    private fun payload(accountId: String = "user-1"): ByteArray {
        val bytes = ByteArrayOutputStream()
        val out = DataOutputStream(bytes)
        out.write("GAGAPAY1".toByteArray())
        fun frame(type: Int, json: String) {
            val data = json.toByteArray()
            out.writeByte(type); out.writeInt(data.size); out.write(data)
        }
        frame(1, """{"section":"profile","offset":0,"rows":[{"id":"user-1"}],"section_complete":true,"export_complete":false}""")
        frame(5, """{"account_id":"$accountId","page_count":1,"row_count":1,"media_object_count":0,"media_bytes":0,"completed_at_epoch_millis":1234}""")
        return bytes.toByteArray()
    }

    @Test fun previewsOnlyTheExpectedAccountAndCountsRows() {
        val result = BackupRestorePayloadInspector.inspect(ByteArrayInputStream(payload()), "user-1")
        assertEquals("user-1", result.accountId)
        assertEquals(1, result.pageCount)
        assertEquals(1L, result.rowCount)
        assertEquals(1L, result.sections["profile"])
    }

    @Test fun rejectsBackupForAnotherAccount() {
        assertThrows(IllegalArgumentException::class.java) {
            BackupRestorePayloadInspector.inspect(ByteArrayInputStream(payload("user-2")), "user-1")
        }
    }

    @Test fun rejectsUnknownSectionsAndMissingSummary() {
        val unknown = payload().copyOf()
        val text = String(unknown)
        val altered = text.replace("profile", "wallets").toByteArray()
        assertThrows(Exception::class.java) {
            BackupRestorePayloadInspector.inspect(ByteArrayInputStream(altered), "user-1")
        }
        val noSummary = ByteArrayOutputStream().also { out ->
            val frame = """{"section":"profile","offset":0,"rows":[],"section_complete":true,"export_complete":false}""".toByteArray()
            DataOutputStream(out).apply {
                write("GAGAPAY1".toByteArray()); writeByte(1); writeInt(frame.size); write(frame)
            }
        }.toByteArray()
        assertThrows(Exception::class.java) {
            BackupRestorePayloadInspector.inspect(ByteArrayInputStream(noSummary), "user-1")
        }
    }

    @Test fun rejectsTrailingFramesAfterSummary() {
        val valid = payload()
        val appended = valid + byteArrayOf(1, 0, 0, 0, 2, 123, 125)
        assertThrows(Exception::class.java) {
            BackupRestorePayloadInspector.inspect(ByteArrayInputStream(appended), "user-1")
        }
    }
}
