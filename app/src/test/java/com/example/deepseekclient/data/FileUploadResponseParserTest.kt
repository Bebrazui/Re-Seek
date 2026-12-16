package com.example.deepseekclient.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FileUploadResponseParserTest {
    @Test
    fun parsesUploadAndFetchFilesResponses() {
        val uploadJson = """
            {
              "code": 0,
              "msg": "",
              "data": {
                "biz_code": 0,
                "biz_msg": "",
                "biz_data": {
                  "id": "file_abc123",
                  "status": "PENDING",
                  "file_name": "report.pdf",
                  "file_size": 102400,
                  "is_image": false
                }
              }
            }
        """.trimIndent()
        val uploaded = FileUploadResponseParser.parseUpload(uploadJson)
        assertEquals("file_abc123", uploaded.id)
        assertEquals("PENDING", uploaded.status)
        assertEquals("report.pdf", uploaded.fileName)
        assertEquals(102400L, uploaded.fileSize)

        val fetchJson = """
            {
              "code": 0,
              "data": {
                "biz_code": 0,
                "biz_data": {
                  "files": [
                    {
                      "id": "file_abc123",
                      "status": "SUCCESS",
                      "file_name": "report.pdf",
                      "file_size": 102400,
                      "token_usage": 1420,
                      "is_image": false
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        val fetched = FileUploadResponseParser.parseFetchFiles(fetchJson)
        assertEquals(1, fetched.size)
        assertEquals("SUCCESS", fetched[0].status)
        assertEquals(1420, fetched[0].tokenUsage)
        assertTrue(FileUploadResponseParser.terminalErrorMessage("CONTENT_FILTER") != null)
    }
}
