import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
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
import r3.org.json.JSONArray
import r3.org.json.JSONObject
import r3.pack.BinaryPack
import r3.pack.DirPack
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
		val (code, body, _) = httpGetWithHeaders(urlStr)
		return Pair(code, body)
	}

	private fun httpGetWithHeaders(urlStr: String): Triple<Int, String, Map<String, List<String>>> {
		val connection = URI(urlStr).toURL().openConnection() as HttpURLConnection
		connection.instanceFollowRedirects = false
		val code = connection.responseCode
		val body = try {
			(if (code in 200..299) connection.inputStream else connection.errorStream)
				?.bufferedReader()?.use { it.readText() } ?: ""
		} catch (_: Exception) {
			""
		}
		return Triple(code, body, connection.headerFields)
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

	@Test
	fun testZipPackLooseServing(@TempDir tempDir: File) {
		val zipFile = File(tempDir, "loose_test.zip")
		ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
			zos.putNextEntry(ZipEntry("archive_root/sub/hello.txt"))
			zos.write("Hello from nested archive!".toByteArray())
			zos.closeEntry()

			zos.putNextEntry(ZipEntry("media/my_song_1_.mp3"))
			zos.write("Audio data".toByteArray())
			zos.closeEntry()
		}

		val pack = ZipPack(zipFile, stripCommonRoot = false)
		val server = WebServer("localhost", 0, File(tempDir, "tmp"))
		server.handlers.add(HandlerFactory.createLogRouter())
		server.handlers.add(HandlerFactory.createWelcomeHandler())
		server.handlers.add(HandlerFactory.createPackHandler(pack, loose = true))

		server.start(0, false)
		val port = server.myServerSocket.localPort
		try {
			// Case-insensitive match on full path
			val (c1, b1) = httpGet("http://localhost:$port/ARCHIVE_ROOT/SUB/HELLO.TXT")
			assertEquals(200, c1)
			assertEquals("Hello from nested archive!", b1)

			// Missing start path (URL missing archive_root/)
			val (c2, b2) = httpGet("http://localhost:$port/sub/hello.txt")
			assertEquals(200, c2)
			assertEquals("Hello from nested archive!", b2)

			// Simple filename match (just hello.txt)
			val (c3, b3) = httpGet("http://localhost:$port/hello.txt")
			assertEquals(200, c3)
			assertEquals("Hello from nested archive!", b3)

			// Extra start path (URL has extra prefix /site/v1/)
			val (c4, b4) = httpGet("http://localhost:$port/site/v1/archive_root/sub/hello.txt")
			assertEquals(200, c4)
			assertEquals("Hello from nested archive!", b4)

			// URL encoding escape conversion to underscore (%20 and %28 %29)
			val (c5, b5) = httpGet("http://localhost:$port/media/my%20song%281%29.mp3")
			assertEquals(200, c5)
			assertEquals("Audio data", b5)

			// Non-existent file still returns 404
			val (c6, _) = httpGet("http://localhost:$port/missing_file.txt")
			assertEquals(404, c6)
		} finally {
			server.stop()
			pack.close()
		}
	}

	@Test
	fun testDirectoryLooseServing(@TempDir tempDir: File) {
		val subDir = File(tempDir, "subfolder").apply { mkdirs() }
		File(subDir, "document_1.txt").apply { writeText("Loose directory document") }

		val server = WebServer("localhost", 0, File(tempDir, "tmp"))
		server.handlers.add(HandlerFactory.createLogRouter())
		server.handlers.add(HandlerFactory.createDirectoryRouter(tempDir, "/", loose = true))

		server.start(0, false)
		val port = server.myServerSocket.localPort
		try {
			// Case insensitive match
			val (c1, b1) = httpGet("http://localhost:$port/SUBFOLDER/DOCUMENT_1.TXT")
			assertEquals(200, c1)
			assertEquals("Loose directory document", b1)

			// Missing start path / simple filename match
			val (c2, b2) = httpGet("http://localhost:$port/document_1.txt")
			assertEquals(200, c2)
			assertEquals("Loose directory document", b2)

			// URL escape to underscore: document%201.txt -> document_1.txt
			val (c3, b3) = httpGet("http://localhost:$port/document%201.txt")
			assertEquals(200, c3)
			assertEquals("Loose directory document", b3)

			// Extra start path
			val (c4, b4) = httpGet("http://localhost:$port/extra/start/subfolder/document_1.txt")
			assertEquals(200, c4)
			assertEquals("Loose directory document", b4)

			// 404 for non-existent
			val (c5, _) = httpGet("http://localhost:$port/nonexistent.txt")
			assertEquals(404, c5)
		} finally {
			server.stop()
		}
	}

	@Test
	fun testPackViewerWithWebsitePack(@TempDir tempDir: File) {
		val zipFile = File(tempDir, "website_pack.zip")
		val siteHtml = "<html><body>My Website</body></html>"
		ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
			zos.putNextEntry(ZipEntry("index.html"))
			zos.write(siteHtml.toByteArray())
			zos.closeEntry()

			zos.putNextEntry(ZipEntry("styles.css"))
			zos.write("body { color: #fff; }".toByteArray())
			zos.closeEntry()

			zos.putNextEntry(ZipEntry("hello.txt"))
			zos.write("Hello from website pack!".toByteArray())
			zos.closeEntry()
		}

		val pack = ZipPack(zipFile)
		val server = WebServer("localhost", 0, File(tempDir, "tmp"))
		server.handlers.addAll(createPackViewerHandlers(pack, zipFile.name, loose = false))

		server.start(0, false)
		val port = server.myServerSocket.localPort
		try {
			val (rootCode, rootBody, rootHeaders) = httpGetWithHeaders("http://localhost:$port/")
			assertEquals(200, rootCode)
			assertTrue(rootBody.contains("graffiti-pack-viewer"))
			assertTrue(rootBody.contains("choiceView"))
			assertTrue(rootBody.contains("View as Website"))
			assertTrue(rootBody.contains("Directory View"))
			assertTrue(rootBody.contains("slideshowView"))
			assertNotNull(rootHeaders.entries.firstOrNull { it.key.equals("Content-Security-Policy", ignoreCase = true) })

			val (viewerCode, viewerBody, viewerHeaders) = httpGetWithHeaders("http://localhost:$port$PACK_VIEWER_PATH")
			assertEquals(200, viewerCode)
			assertTrue(viewerBody.contains("graffiti-pack-viewer"))
			assertNotNull(viewerHeaders.entries.firstOrNull { it.key.equals("Content-Security-Policy", ignoreCase = true) })

			val (infoCode, infoBody) = httpGet("http://localhost:$port$PACK_VIEWER_INFO_PATH")
			assertEquals(200, infoCode)
			assertEquals(zipFile.name, JSONObject(infoBody).getString("name"))

			val (listCode, listBody) = httpGet("http://localhost:$port/pack_list")
			assertEquals(200, listCode)
			val listPaths = (0 until JSONArray(listBody).length()).map {
				JSONArray(listBody).getJSONObject(it).getString("path")
			}.toSet()
			assertTrue(listPaths.containsAll(setOf("index.html", "styles.css", "hello.txt")))

			val (indexCode, indexBody) = httpGet("http://localhost:$port/index.html")
			assertEquals(200, indexCode)
			assertEquals(siteHtml, indexBody)

			val (fileCode, fileBody) = httpGet("http://localhost:$port/hello.txt")
			assertEquals(200, fileCode)
			assertEquals("Hello from website pack!", fileBody)
		} finally {
			server.stop()
			pack.close()
		}
	}

	@Test
	fun testPackViewerWithoutIndexFallsBackToViewer(@TempDir tempDir: File) {
		val packFile = File(tempDir, "media.pack")
		val items = listOf(
			BinaryContent("Photo data".toByteArray(), "photo.txt", "txt")
		)
		BinaryPack.create(items, FileSink(packFile))

		val pack = BinaryPack(FileSource(packFile))
		val server = WebServer("localhost", 0, File(tempDir, "tmp"))
		server.handlers.addAll(createPackViewerHandlers(pack, packFile.name, loose = false))

		server.start(0, false)
		val port = server.myServerSocket.localPort
		try {
			val (rootCode, rootBody) = httpGet("http://localhost:$port/")
			assertEquals(200, rootCode)
			assertTrue(rootBody.contains("graffiti-pack-viewer"))

			val (indexCode, indexBody) = httpGet("http://localhost:$port/index.html")
			assertEquals(200, indexCode)
			assertTrue(indexBody.contains("graffiti-pack-viewer"))

			val (infoCode, infoBody) = httpGet("http://localhost:$port$PACK_VIEWER_INFO_PATH")
			assertEquals(200, infoCode)
			assertEquals("media.pack", JSONObject(infoBody).getString("name"))

			val (listCode, listBody) = httpGet("http://localhost:$port/pack_list")
			assertEquals(200, listCode)
			assertTrue(listBody.contains("photo.txt"))

			val (fileCode, fileBody) = httpGet("http://localhost:$port/photo.txt")
			assertEquals(200, fileCode)
			assertEquals("Photo data", fileBody)

			val (missingCode, _) = httpGet("http://localhost:$port/missing.txt")
			assertEquals(404, missingCode)
		} finally {
			server.stop()
		}
	}

	@Test
	fun testDirectoryPackViewerServing(@TempDir tempDir: File) {
		val dirHtml = "<h1>Dir Website</h1>"
		File(tempDir, "index.html").writeText(dirHtml)
		File(tempDir, "hello.txt").writeText("Hello from dir!")
		val subDir = File(tempDir, "subfolder").apply { mkdirs() }
		File(subDir, "nested.txt").writeText("Nested dir content")

		val server = WebServer("localhost", 0, File(tempDir, "tmp"))
		server.handlers.addAll(createPackViewerHandlers(DirPack(tempDir), tempDir.name, loose = false))

		server.start(0, false)
		val port = server.myServerSocket.localPort
		try {
			val (rootCode, rootBody, rootHeaders) = httpGetWithHeaders("http://localhost:$port/")
			assertEquals(200, rootCode)
			assertTrue(rootBody.contains("graffiti-pack-viewer"))
			assertNotNull(rootHeaders.entries.firstOrNull { it.key.equals("Content-Security-Policy", ignoreCase = true) })

			val (viewerCode, viewerBody, viewerHeaders) = httpGetWithHeaders("http://localhost:$port$PACK_VIEWER_PATH")
			assertEquals(200, viewerCode)
			assertTrue(viewerBody.contains("graffiti-pack-viewer"))
			assertNotNull(viewerHeaders.entries.firstOrNull { it.key.equals("Content-Security-Policy", ignoreCase = true) })

			val (infoCode, infoBody) = httpGet("http://localhost:$port$PACK_VIEWER_INFO_PATH")
			assertEquals(200, infoCode)
			assertEquals(tempDir.name, JSONObject(infoBody).getString("name"))

			val (listCode, listBody) = httpGet("http://localhost:$port/pack_list")
			assertEquals(200, listCode)
			val listArray = JSONArray(listBody)
			val listPaths = (0 until listArray.length()).map { listArray.getJSONObject(it).getString("path") }.toSet()
			assertTrue(listPaths.containsAll(setOf("index.html", "hello.txt", "subfolder/nested.txt")))

			val (indexCode, indexBody) = httpGet("http://localhost:$port/index.html")
			assertEquals(200, indexCode)
			assertEquals(dirHtml, indexBody)

			val (helloCode, helloBody) = httpGet("http://localhost:$port/hello.txt")
			assertEquals(200, helloCode)
			assertEquals("Hello from dir!", helloBody)

			val (nestedCode, nestedBody) = httpGet("http://localhost:$port/subfolder/nested.txt")
			assertEquals(200, nestedCode)
			assertEquals("Nested dir content", nestedBody)

			val (missingCode, _) = httpGet("http://localhost:$port/missing.txt")
			assertEquals(404, missingCode)

			// Dynamically add a file while server is running
			File(tempDir, "added.txt").writeText("Dynamically added")
			val (listCode2, listBody2) = httpGet("http://localhost:$port/pack_list")
			assertEquals(200, listCode2)
			assertTrue(listBody2.contains("added.txt"))

			val (addedCode, addedBody) = httpGet("http://localhost:$port/added.txt")
			assertEquals(200, addedCode)
			assertEquals("Dynamically added", addedBody)
		} finally {
			server.stop()
		}
	}

	@Test
	fun testDirectoryPackViewerLooseServing(@TempDir tempDir: File) {
		val subDir = File(tempDir, "subfolder").apply { mkdirs() }
		File(subDir, "document_1.txt").writeText("Loose directory document")
		File(tempDir, "notes.html").writeText("<html><body>Notes</body></html>")

		val server = WebServer("localhost", 0, File(tempDir, "tmp"))
		server.handlers.addAll(createPackViewerHandlers(DirPack(tempDir), tempDir.name, loose = true))

		server.start(0, false)
		val port = server.myServerSocket.localPort
		try {
			val (rootCode, rootBody) = httpGet("http://localhost:$port/")
			assertEquals(200, rootCode)
			assertTrue(rootBody.contains("graffiti-pack-viewer"))

			val (c1, b1) = httpGet("http://localhost:$port/SUBFOLDER/DOCUMENT_1.TXT")
			assertEquals(200, c1)
			assertEquals("Loose directory document", b1)

			val (c2, b2) = httpGet("http://localhost:$port/document%201.txt")
			assertEquals(200, c2)
			assertEquals("Loose directory document", b2)

			val (c3, _) = httpGet("http://localhost:$port/missing.txt")
			assertEquals(404, c3)
		} finally {
			server.stop()
		}
	}
}
