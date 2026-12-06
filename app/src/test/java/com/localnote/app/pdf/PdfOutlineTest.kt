package com.localnote.app.pdf

import org.junit.Assert.assertEquals
import org.junit.Test

class PdfOutlineTest {
    @Test fun resolvesNestedOutlineDestinations() {
        val pdf = """
            %PDF-1.4
            1 0 obj << /Type /Catalog /Pages 2 0 R /Outlines 5 0 R >> endobj
            2 0 obj << /Type /Pages /Kids [3 0 R 4 0 R] /Count 2 >> endobj
            3 0 obj << /Type /Page /Parent 2 0 R >> endobj
            4 0 obj << /Type /Page /Parent 2 0 R >> endobj
            5 0 obj << /First 6 0 R >> endobj
            6 0 obj << /Title (Overview) /Dest [3 0 R /Fit] /First 7 0 R >> endobj
            7 0 obj << /Title <FEFF00540077006F> /A << /S /GoTo /D [4 0 R /Fit] >> >> endobj
        """.trimIndent()
        assertEquals(listOf(OutlineEntry("Overview", 0, 0), OutlineEntry("Two", 1, 1)), PdfOutline.read(pdf.toByteArray()))
    }

    @Test fun documentsWithoutAnOutlineReturnAnEmptyList() {
        assertEquals(emptyList<OutlineEntry>(), PdfOutline.read("%PDF-1.4".toByteArray()))
    }
}
