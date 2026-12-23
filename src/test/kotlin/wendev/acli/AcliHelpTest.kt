
package wendev.acli

import com.github.ajalt.clikt.testing.test
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class AcliHelpTest {

    @Test
    fun `root help displays description and available commands`() {
        val result = AcliCommand().test("--help")

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "Android Project Engineering CLI.")
        assertContains(result.stdout, "doctor")
    }

    @Test
    fun `short help option displays root help`() {
        val result = AcliCommand().test("-h")

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "Usage: acli")
    }

    @Test
    fun `doctor command displays its own help`() {
        val result = AcliCommand().test("doctor --help")

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "Diagnose project configuration, compatibility, and dependencies (read-only).")
    }

    @Test
    fun `version option displays project version`() {
        val result = AcliCommand().test("--version")

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "acli version ${AcliVersion.current}")
    }
}
