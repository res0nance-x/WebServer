import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import r3.content.BinaryContent
import r3.encryption.EncryptedSink
import r3.encryption.EncryptedSource
import r3.hash.hash256
import r3.http.HandlerFactory
import r3.http.WebServer
import r3.math.EncryptedSequence
import r3.pack.BinaryPack
import r3.pack.Pack
import r3.pack.RAMPack
import r3.pack.ZipPack
import r3.pke.Password256
import r3.source.FileSink
import r3.source.FileSource
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class WebServerTest {

	private fun httpGet(urlStr: String): Pair<Int, String> {
		val connection = URI(urlStr).toURL().openConnection() as HttpURLConnection
		connection.instanceFollowRedirects = false
		val code = connection.responseCode
		val body = try {
			(if (code in 200..299) connection.inputStream else connection.errorStream)
				?.bufferedReader()?.use { it.readText() } ?: ""
		} catch (_: Exception) {
			""
		}
		return Pair(code, body)
	}

	@Test
	fun testZipPackServing() {
		val testDir = File("build/test-data").apply { mkdirs() }
		val zipFile = File(testDir, "test.zip")
		if (zipFile.exists()) zipFile.delete()
		ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
			zos.putNextEntry(ZipEntry("hello.txt"))
			zos.write("Hello from Zip!".toByteArray())
			zos.closeEntry()
		}

		val pack = ZipPack(zipFile)
		val server = WebServer("localhost", 0, File(testDir, "tmp"))
		server.handlers.add(HandlerFactory.createLogRouter())
		server.handlers.add(HandlerFactory.createWelcomeHandler())
		server.handlers.add(HandlerFactory.createPackHandler(pack))

		server.start(0, false)
		val port = server.myServerSocket.localPort
		try {
			val (code, body) = httpGet("http://localhost:$port/hello.txt")
			assertEquals(200, code)
			assertEquals("Hello from Zip!", body)

			val (listCode, listBody) = httpGet("http://localhost:$port/pack_list")
			assertEquals(200, listCode)
			assertTrue(listBody.contains("hello.txt"))
		} finally {
			server.stop()
		}
	}

	@Test
	fun testBinaryPackServing(@TempDir tempDir: File) {
		val packFile = File(tempDir, "test.pack")
		val items = listOf(
			BinaryContent("Hello from Pack!".toByteArray(), "msg.txt", "txt")
		)
		BinaryPack.create(items, FileSink(packFile))

		val pack = BinaryPack(FileSource(packFile))
		val server = WebServer("localhost", 0, File(tempDir, "tmp"))
		server.handlers.add(HandlerFactory.createLogRouter())
		server.handlers.add(HandlerFactory.createWelcomeHandler())
		server.handlers.add(HandlerFactory.createPackHandler(pack))

		server.start(0, false)
		val port = server.myServerSocket.localPort
		try {
			val (code, body) = httpGet("http://localhost:$port/msg.txt")
			assertEquals(200, code)
			assertEquals("Hello from Pack!", body)

			val (listCode, listBody) = httpGet("http://localhost:$port/pack_list")
			assertEquals(200, listCode)
			assertTrue(listBody.contains("msg.txt"))
		} finally {
			server.stop()
		}
	}

	@Test
	fun testEncryptedPackServing(@TempDir tempDir: File) {
		val epackFile = File(tempDir, "test.epack")
		val password = "mySecretPassword"
		val pass = Password256(password.toByteArray().hash256())
		val sequence = EncryptedSequence.createSequence(pass)
		val encryptedSink = EncryptedSink(sequence, FileSink(epackFile))

		val items = listOf(
			BinaryContent("Confidential data!".toByteArray(), "secret.txt", "txt")
		)
		BinaryPack.create(items, encryptedSink)

		// Decrypt and serve
		val decryptSeq = EncryptedSequence.createSequence(pass)
		val encryptedSource = EncryptedSource(decryptSeq, FileSource(epackFile))
		val pack = BinaryPack(encryptedSource)
		assertEquals(1, pack.count())

		val server = WebServer("localhost", 0, File(tempDir, "tmp"))
		server.handlers.add(HandlerFactory.createLogRouter())
		server.handlers.add(HandlerFactory.createWelcomeHandler())
		server.handlers.add(HandlerFactory.createPackHandler(pack))

		server.start(0, false)
		val port = server.myServerSocket.localPort
		try {
			val (code, body) = httpGet("http://localhost:$port/secret.txt")
			assertEquals(200, code)
			assertEquals("Confidential data!", body)
		} finally {
			server.stop()
		}
	}

	@Test
	fun testDirectoryServing(@TempDir tempDir: File) {
		val file1 = File(tempDir, "hello.txt").apply { writeText("Hello from directory!") }
		val subDir = File(tempDir, "subfolder").apply { mkdirs() }
		val nestedFile = File(subDir, "nested.txt").apply { writeText("Nested file content") }

		val server = WebServer("localhost", 0, File(tempDir, "tmp"))
		server.handlers.add(HandlerFactory.createLogRouter())
		server.handlers.add(HandlerFactory.createDirectoryRouter(tempDir, "/"))

		server.start(0, false)
		val port = server.myServerSocket.localPort
		try {
			// Root directory listing
			val (dirCode, dirBody) = httpGet("http://localhost:$port/")
			assertEquals(200, dirCode)
			assertTrue(dirBody.contains("hello.txt"))
			assertTrue(dirBody.contains("subfolder/"))

			// Raw file view
			val (fileCode, fileBody) = httpGet("http://localhost:$port/hello.txt")
			assertEquals(200, fileCode)
			assertEquals("Hello from directory!", fileBody)

			// Subdirectory listing
			val (subCode, subBody) = httpGet("http://localhost:$port/subfolder/")
			assertEquals(200, subCode)
			assertTrue(subBody.contains("nested.txt"))
			assertTrue(subBody.contains("../"))

			// Raw nested file view
			val (nestedCode, nestedBody) = httpGet("http://localhost:$port/subfolder/nested.txt")
			assertEquals(200, nestedCode)
			assertEquals("Nested file content", nestedBody)

			// Missing file returns 404
			val (missingCode, _) = httpGet("http://localhost:$port/missing.txt")
			assertEquals(404, missingCode)
		} finally {
			server.stop()
		}
	}
}
