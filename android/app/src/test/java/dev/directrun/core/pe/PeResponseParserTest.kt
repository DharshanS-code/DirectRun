package dev.directrun.core.pe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PeResponseParserTest {
    @Test
    fun `parses a successful response`() {
        val raw = """
            {
              "ok": true,
              "fileSize": 4096,
              "format": "PE32+",
              "machine": 34404,
              "architecture": "x86-64",
              "subsystem": 2,
              "subsystemName": "Windows GUI",
              "imageBase": "0x140000000",
              "sectionCount": 2,
              "characteristics": 34,
              "sections": [
                {"name": ".text", "virtualAddress": 4096, "virtualSize": 512, "rawSize": 512}
              ],
              "imports": [
                {"dll": "KERNEL32.dll", "functions": ["ExitProcess", "GetLastError"], "truncated": false}
              ],
              "warnings": ["imports truncated at 4096 entries"]
            }
        """.trimIndent()

        val outcome = PeResponseParser.parse(raw)

        assertTrue(outcome is AnalysisOutcome.Success)
        val analysis = (outcome as AnalysisOutcome.Success).analysis
        assertEquals(4096L, analysis.fileSize)
        assertEquals("PE32+", analysis.format)
        assertEquals(PeMachine.AMD64, analysis.machine)
        assertEquals("x86-64", analysis.architecture)
        assertTrue(analysis.isGuiSubsystem)
        assertEquals(1, analysis.sections.size)
        assertEquals(".text", analysis.sections[0].name)
        assertEquals(1, analysis.importedDllCount)
        assertEquals(2, analysis.importedSymbolCount)
        assertEquals(1, analysis.warnings.size)
    }

    @Test
    fun `applies defaults for absent optional fields`() {
        val raw = """{"ok": true, "machine": 43620}"""

        val outcome = PeResponseParser.parse(raw)

        assertTrue(outcome is AnalysisOutcome.Success)
        val analysis = (outcome as AnalysisOutcome.Success).analysis
        assertEquals("Unknown", analysis.format)
        assertEquals("Unknown", analysis.architecture)
        assertTrue(analysis.sections.isEmpty())
        assertTrue(analysis.imports.isEmpty())
        assertEquals(0, analysis.importedSymbolCount)
    }

    @Test
    fun `returns failure with native error message`() {
        val outcome = PeResponseParser.parse("""{"ok": false, "error": "Not a PE file"}""")

        assertTrue(outcome is AnalysisOutcome.Failure)
        assertEquals("Not a PE file", (outcome as AnalysisOutcome.Failure).message)
    }

    @Test
    fun `returns failure for malformed JSON`() {
        val outcome = PeResponseParser.parse("not json at all")

        assertTrue(outcome is AnalysisOutcome.Failure)
    }

    @Test
    fun `blank native error falls back to a generic message`() {
        val outcome = PeResponseParser.parse("""{"ok": false, "error": "   "}""")

        assertTrue(outcome is AnalysisOutcome.Failure)
        assertEquals("Analysis failed.", (outcome as AnalysisOutcome.Failure).message)
    }
}
